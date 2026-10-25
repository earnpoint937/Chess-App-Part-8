package com.example.domain.engine

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.GameStatus
import com.example.domain.chess.PgnParser
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Abstraction over a running UCI OS process so that the session manager can be deterministically
 * unit-tested with a fake engine process as well as run against the real `libstockfish.so` binary.
 */
interface UciProcess {
  val isAlive: Boolean
  val exitCodeOrNull: Int?
    get() = null
  val recentOutputTail: String
    get() = ""
  @Throws(IOException::class)
  fun sendCommand(command: String)
  @Throws(IOException::class)
  fun readLine(): String?
  fun destroy()
}

fun interface UciProcessLauncher {
  @Throws(IOException::class)
  fun launch(): UciProcess
}

data class NativeBinaryProbe(
  val triedPath: String,
  val exists: Boolean,
  val sizeBytes: Long,
  val canExecute: Boolean,
  val cpuAbis: String,
  val androidVersion: String,
  val environmentDiagnostics: EnvironmentDiagnostics? = null,
)

/**
 * Launches the bundled Stockfish 19 native ELF binary from `applicationInfo.nativeLibraryDir`.
 *
 * Android 10+ (API 29+) W^X Compliance:
 * Binaries in writable app storage (`filesDir`) cannot be executed (`Permission denied` due to
 * SELinux `app_data_file` noexec rules). The engine MUST be packaged in `jniLibs/arm64-v8a/libstockfish.so`
 * and extracted by PackageManager into the read-only `nativeLibraryDir`.
 */
class NativeStockfishProcessLauncher(
  private val context: Context?,
  private val workingDir: File? = context?.let { StockfishBrainManager.getEngineDir(it) },
) : UciProcessLauncher {

  fun collectDiagnostics(): EnvironmentDiagnostics {
    val ctx = context
    val appInfo = ctx?.applicationInfo
    val nativeDirPath = appInfo?.nativeLibraryDir ?: "N/A"
    val nativeDir = File(nativeDirPath)
    val nativeDirExists = nativeDir.exists() && nativeDir.isDirectory
    val nativeFiles = if (nativeDirExists) {
      nativeDir.listFiles()?.map { f ->
        NativeLibraryFileInfo(
          name = f.name,
          sizeBytes = f.length(),
          canExecute = f.canExecute(),
        )
      } ?: emptyList()
    } else {
      emptyList()
    }

    val sourceDir = appInfo?.sourceDir ?: "N/A"
    val sourceDirSizeMb = if (sourceDir != "N/A") {
      val f = File(sourceDir)
      if (f.exists()) f.length().toDouble() / (1024.0 * 1024.0) else 0.0
    } else {
      0.0
    }

    val splitDirs = appInfo?.splitSourceDirs?.toList() ?: emptyList()
    val flags = appInfo?.flags ?: 0
    // ApplicationInfo.FLAG_EXTRACT_NATIVE_LIBS = 0x10000000 (1 << 28)
    val extractNativeLibsActive = (flags and (1 shl 28)) != 0

    val primaryCpuAbi = try {
      appInfo?.javaClass?.getField("primaryCpuAbi")?.get(appInfo)?.toString() ?: "N/A"
    } catch (_: Throwable) {
      "N/A"
    }
    val secondaryCpuAbi = try {
      appInfo?.javaClass?.getField("secondaryCpuAbi")?.get(appInfo)?.toString() ?: "N/A"
    } catch (_: Throwable) {
      "N/A"
    }

    val apkEntries = mutableListOf<ApkNativeEntryInfo>()
    val allApkPaths = listOfNotNull(sourceDir.takeIf { it != "N/A" }) + splitDirs
    for (apkPath in allApkPaths) {
      try {
        val apkFile = File(apkPath)
        if (apkFile.exists() && apkFile.isFile) {
          ZipFile(apkFile).use { zip ->
            val enumeration = zip.entries()
            while (enumeration.hasMoreElements()) {
              val entry = enumeration.nextElement()
              if (entry.name.startsWith("lib/")) {
                val method = if (entry.method == ZipEntry.STORED) "STORED" else "DEFLATED"
                apkEntries.add(
                  ApkNativeEntryInfo(
                    apkPath = apkFile.name,
                    entryName = entry.name,
                    uncompressedSizeBytes = entry.size,
                    compressedSizeBytes = entry.compressedSize,
                    compressionMethod = method,
                  )
                )
              }
            }
          }
        }
      } catch (_: Throwable) {}
    }

    val dataDirFile = File(appInfo?.dataDir ?: (ctx?.filesDir?.parent ?: "/data"))
    val freeBytes = runCatching { dataDirFile.freeSpace }.getOrDefault(0L)
    val totalBytes = runCatching { dataDirFile.totalSpace }.getOrDefault(0L)

    return EnvironmentDiagnostics(
      nativeLibraryDir = nativeDirPath,
      nativeLibraryDirExists = nativeDirExists,
      nativeLibraryFiles = nativeFiles,
      applicationSourceDir = sourceDir,
      applicationSourceDirSizeMb = sourceDirSizeMb,
      splitSourceDirs = splitDirs,
      appFlags = flags,
      extractNativeLibsActive = extractNativeLibsActive,
      primaryCpuAbi = primaryCpuAbi,
      secondaryCpuAbi = secondaryCpuAbi,
      apkLibEntries = apkEntries,
      supportedAbis = Build.SUPPORTED_ABIS?.toList() ?: emptyList(),
      supported32BitAbis = Build.SUPPORTED_32_BIT_ABIS?.toList() ?: emptyList(),
      supported64BitAbis = Build.SUPPORTED_64_BIT_ABIS?.toList() ?: emptyList(),
      androidVersionRelease = Build.VERSION.RELEASE ?: "unknown",
      androidSdkInt = Build.VERSION.SDK_INT,
      deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
      deviceHardware = Build.HARDWARE ?: "unknown",
      freeStorageBytes = freeBytes,
      totalStorageBytes = totalBytes,
    )
  }

  fun probeEnvironment(): NativeBinaryProbe {
    val supportedAbis = Build.SUPPORTED_ABIS?.takeIf { it.isNotEmpty() }?.joinToString(", ")
      ?: System.getProperty("os.arch", "unknown")
    val androidVer = "Android ${Build.VERSION.RELEASE ?: "JVM"} (API ${Build.VERSION.SDK_INT})"
    val nativeDirPath = context?.applicationInfo?.nativeLibraryDir
    val envDiagnostics = runCatching { collectDiagnostics() }.getOrNull()

    if (nativeDirPath.isNullOrBlank()) {
      return NativeBinaryProbe(
        triedPath = "<applicationInfo.nativeLibraryDir unavailable>/$STOCKFISH_BINARY_NAME",
        exists = false,
        sizeBytes = 0L,
        canExecute = false,
        cpuAbis = supportedAbis,
        androidVersion = androidVer,
        environmentDiagnostics = envDiagnostics,
      )
    }
    val binary = File(File(nativeDirPath), STOCKFISH_BINARY_NAME)
    val exists = binary.exists() && binary.isFile
    if (exists) {
      runCatching { binary.setExecutable(true, false) }
    }
    val size = if (exists) binary.length() else 0L
    val executable = exists && binary.canExecute()
    return NativeBinaryProbe(
      triedPath = binary.absolutePath,
      exists = exists,
      sizeBytes = size,
      canExecute = executable,
      cpuAbis = supportedAbis,
      androidVersion = androidVer,
      environmentDiagnostics = envDiagnostics,
    )
  }

  fun inspectNativeBinary(): Result<File> {
    val ctx = context
      ?: return Result.failure(IllegalStateException("Application context unavailable for native engine."))
    val nativeDirPath = ctx.applicationInfo?.nativeLibraryDir
    if (nativeDirPath.isNullOrBlank()) {
      return Result.failure(
        IllegalStateException("Stockfish 19 nativeLibraryDir is unavailable in this runtime environment.")
      )
    }
    val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    val nativeDir = File(nativeDirPath)
    val binary = File(nativeDir, STOCKFISH_BINARY_NAME)

    if (!binary.exists() || !binary.isFile) {
      val abiInfo = if (supportedAbis.isNotEmpty()) supportedAbis.joinToString() else "unknown ABI"
      val contents = if (nativeDir.exists()) {
        val files = nativeDir.listFiles()
        if (files.isNullOrEmpty()) "empty" else files.joinToString { "${it.name} (${it.length()}B)" }
      } else {
        "directory does not exist"
      }
      return Result.failure(
        IllegalStateException(
          "Stockfish 19 binary ($STOCKFISH_BINARY_NAME) not found in nativeLibraryDir (${nativeDir.absolutePath}) on $abiInfo. nativeLibraryDir contents: [$contents].",
        )
      )
    }

    runCatching { binary.setExecutable(true, false) }

    if (!binary.canExecute()) {
      return Result.failure(
        IllegalStateException(
          "Stockfish 19 binary (${binary.absolutePath}) does not have execute permission (length=${binary.length()}).",
        )
      )
    }

    return Result.success(binary)
  }

  override fun launch(): UciProcess {
    val binary = inspectNativeBinary().getOrThrow()
    val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    val runDir = workingDir ?: binary.parentFile
    if (!runDir.exists()) {
      runDir.mkdirs()
    }
    try {
      val process = ProcessBuilder(binary.absolutePath)
        .directory(runDir)
        .redirectErrorStream(true)
        .start()
      return RealOsUciProcess(process)
    } catch (e: IOException) {
      val abiNote = if (supportedAbis.none { it.contains("arm") }) {
        "Host CPU ABIs (${supportedAbis.joinToString()}) cannot run ARM ELF binary (${e.message})"
      } else {
        e.message ?: "ProcessBuilder failed"
      }
      throw IOException("Failed to start Stockfish 19 native binary at ${binary.absolutePath}: $abiNote", e)
    }
  }

  companion object {
    const val STOCKFISH_BINARY_NAME = "libstockfish.so"
  }
}

private class RealOsUciProcess(
  private val process: Process,
) : UciProcess {
  private val writer = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))
  private val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
  private val recentLines = ArrayDeque<String>(12)

  override val isAlive: Boolean
    get() = process.isAlive

  override val exitCodeOrNull: Int?
    get() = runCatching { if (!process.isAlive) process.exitValue() else null }.getOrNull()

  override val recentOutputTail: String
    get() = synchronized(recentLines) { recentLines.joinToString("\n") }

  override fun sendCommand(command: String) {
    EngineLog.log("NATIVE SEND: $command")
    writer.write(command)
    writer.newLine()
    writer.flush()
  }

  override fun readLine(): String? {
    val line = reader.readLine()
    if (line != null) {
      EngineLog.log("NATIVE RECV: $line")
      synchronized(recentLines) {
        if (recentLines.size >= 12) recentLines.removeFirst()
        recentLines.addLast(line)
      }
    }
    return line
  }


  override fun destroy() {
    runCatching {
      if (process.isAlive) {
        writer.write("quit")
        writer.newLine()
        writer.flush()
      }
    }
    runCatching { writer.close() }
    runCatching { reader.close() }
    runCatching { process.destroy() }
  }
}

private data class AnalysisCacheKey(
  val engineKey: String,
  val fen: String,
  val targetDepth: Int,
  val moveTimeMillis: Long,
  val multiPv: Int,
  val isFallbackEngine: Boolean,
)

/**
 * Long-lived Engine Session Manager for Stockfish 19 UCI (`libstockfish.so`) and
 * Stockfish 19 Lite WebAssembly (`stockfish-19-lite-single.wasm`) with serialized
 * search execution, `ucinewgame` tracking, automatic crash recovery, cancellation via `stop`,
 * position-level result caching, and labeled fallback support.
 */
class LocalChessEngine(
  private val context: Context? = null,
  private val processLauncher: UciProcessLauncher = NativeStockfishProcessLauncher(context),
  private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
  private val liteProcessLauncher: UciProcessLauncher? = null,
  private val liteHandshakeTimeoutMs: Long = 20_000L,
) {
  constructor(
    context: Context?,
    processLauncher: UciProcessLauncher,
    liteProcessLauncher: UciProcessLauncher?,
  ) : this(context, processLauncher, Dispatchers.IO, liteProcessLauncher, 20_000L)

  private val sessionMutex = Mutex()
  private val cacheLock = Any()
  private val analysisCache = object : LinkedHashMap<AnalysisCacheKey, EngineAnalysisResult>(128, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<AnalysisCacheKey, EngineAnalysisResult>?): Boolean {
      return size > MAX_CACHE_ENTRIES
    }
  }

  private var activeProcess: UciProcess? = null
  private var activeEngineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI
  private var detectedEngineName: String = "Stockfish 19"
  private var detectedEngineAuthor: String? = null
  private var supportedOptions: Map<String, UciOptionDescription> = emptyMap()
  private var configuredThreads: Int = DEFAULT_THREADS
  private var configuredHashMb: Int = DEFAULT_HASH_MB
  private var currentMultiPv: Int = 1
  private var activeGameSessionId: String? = null
  private var lastNativeFailureReason: String? = null
  private var lastNativeExceptionInfo: String? = null
  private var lastLiteFailureReason: String? = null
  private var lastProcessExitCode: Int? = null
  private var lastProcessStderrOutput: String? = null
  val startupSetOptionsSent = mutableListOf<String>()

  @Volatile
  var processLaunchCount: Int = 0
    private set

  @Volatile
  var crashRestartCount: Int = 0
    private set

  @Volatile
  private var rendererCrashRestartAttempted: Boolean = false

  fun handleLiteProcessFatalError(reason: String) {
    val err = if (reason.startsWith("Stockfish 19 Lite")) reason else "Stockfish 19 Lite could not start: $reason"
    lastLiteFailureReason = err
    destroyActiveProcessLocked()
    onStatusChanged?.invoke(EngineStatus.Failed(err))
    EngineLog.log("Stockfish 19 Lite fatal error handled: $reason")
  }

  fun retryEngine(engineType: EngineTypeOption = activeEngineType) {
    if (engineType == EngineTypeOption.STOCKFISH_LITE) {
      lastLiteFailureReason = null
      rendererCrashRestartAttempted = false
    } else {
      lastNativeFailureReason = null
    }
    destroyActiveProcessLocked()
    onStatusChanged?.invoke(resolveStatusForOption(engineType))
  }

  suspend fun warmupLiteEngine(): Result<Unit> = withContext(ioDispatcher) {
    sessionMutex.withLock {
      val res = ensureWarmSessionLocked(desiredMultiPv = 1, requestedEngineType = EngineTypeOption.STOCKFISH_LITE)
      if (res.isSuccess) Result.success(Unit) else Result.failure(res.exceptionOrNull() ?: IOException("Failed to warm up Stockfish 19 Lite"))
    }
  }

  fun computeSensibleThreads(): Int {
    val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    // Never use all cores: use half of available cores, clamped to 1..4 for mobile thermal stability
    return (cores / 2).coerceIn(1, 4)
  }

  fun computeSensibleHashMb(): Int {
    val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L)).toInt()
    return when {
      maxHeapMb >= 256 -> 64
      maxHeapMb >= 128 -> 32
      else -> 16
    }
  }

  fun getDetectedEngineName(): String = detectedEngineName

  fun getReportedOptions(): Map<String, UciOptionDescription> = supportedOptions

  fun clearCache() {
    synchronized(cacheLock) {
      analysisCache.clear()
    }
  }

  fun getCachedAnalysis(fen: String, engineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI): EngineAnalysisResult? {
    synchronized(cacheLock) {
      return analysisCache.entries.firstOrNull { (k, _) -> k.fen == fen && k.engineKey == engineType.storageKey }?.value
    }
  }

  /**
   * Resolves current engine status without blocking the UI thread.
   */
  fun resolveStatusForOption(
    option: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
  ): EngineStatus {
    if (option == EngineTypeOption.BUILT_IN_LOCAL) {
      return EngineStatus.Failed("Limited fallback engine has been removed")
    }

    if (option == EngineTypeOption.STOCKFISH_LITE) {
      val liteFail = lastLiteFailureReason
      if (liteFail != null) {
        return EngineStatus.Failed(liteFail)
      }
      val currentProc = activeProcess
      if (currentProc != null && currentProc.isAlive && activeEngineType == EngineTypeOption.STOCKFISH_LITE) {
        return EngineStatus.Ready(
          engineName = detectedEngineName,
          statusLabel = "$detectedEngineName ready",
          isFallback = false,
          threads = 1,
          hashMb = 0,
        )
      }
      return EngineStatus.Ready(
        engineName = if (activeEngineType == EngineTypeOption.STOCKFISH_LITE) detectedEngineName else "Stockfish 19 Lite",
        statusLabel = "${if (activeEngineType == EngineTypeOption.STOCKFISH_LITE) detectedEngineName else "Stockfish 19 Lite"} ready",
        isFallback = false,
        threads = 1,
        hashMb = 0,
      )
    }

    val currentProc = activeProcess
    if (currentProc != null && currentProc.isAlive && activeEngineType == EngineTypeOption.STOCKFISH_UCI) {
      return EngineStatus.Ready(
        engineName = detectedEngineName,
        statusLabel = "$detectedEngineName ready",
        isFallback = false,
        threads = configuredThreads,
        hashMb = configuredHashMb,
      )
    }

    val nativeFailure = lastNativeFailureReason
    if (nativeFailure != null) {
      return EngineStatus.Ready(
        engineName = "Limited fallback engine",
        statusLabel = "Limited fallback engine • ${EngineAnalysisResult.LIMITED_FALLBACK_WARNING}",
        isFallback = true,
        fallbackReason = nativeFailure,
        threads = 1,
        hashMb = 0,
      )
    }

    if (processLauncher is NativeStockfishProcessLauncher) {
      val check = processLauncher.inspectNativeBinary()
      if (check.isFailure) {
        val reason = check.exceptionOrNull()?.message ?: "Stockfish 19 native binary unavailable"
        return EngineStatus.Ready(
          engineName = "Limited fallback engine",
          statusLabel = "Limited fallback engine • ${EngineAnalysisResult.LIMITED_FALLBACK_WARNING}",
          isFallback = true,
          fallbackReason = reason,
          threads = 1,
          hashMb = 0,
        )
      }
      val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
      if (supportedAbis.isNotEmpty() && supportedAbis.none { it.contains("arm") }) {
        val abiReason = "Stockfish 19 requires an ARM device (arm64-v8a or armeabi-v7a, running on ${supportedAbis.joinToString()})"
        return EngineStatus.Ready(
          engineName = "Limited fallback engine",
          statusLabel = "Limited fallback engine • ${EngineAnalysisResult.LIMITED_FALLBACK_WARNING}",
          isFallback = true,
          fallbackReason = abiReason,
          threads = 1,
          hashMb = 0,
        )
      }
    }

    return EngineStatus.Ready(
      engineName = if (activeEngineType == EngineTypeOption.STOCKFISH_UCI) detectedEngineName else "Stockfish 19",
      statusLabel = "${if (activeEngineType == EngineTypeOption.STOCKFISH_UCI) detectedEngineName else "Stockfish 19"} ready",
      isFallback = false,
      threads = configuredThreads,
      hashMb = configuredHashMb,
    )
  }

  fun isNativeStockfishAvailable(): Boolean {
    val launcher = processLauncher as? NativeStockfishProcessLauncher ?: return false
    val check = launcher.inspectNativeBinary()
    if (check.isFailure) return false
    val supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty()
    if (supportedAbis.isNotEmpty() && supportedAbis.none { it.contains("arm") }) {
      return false
    }
    return true
  }

  /**
   * Notifies the session manager that the user opened a new game so `ucinewgame` is sent once
   * before the next search.
   */
  fun notifyNewGameSession(gameSessionId: String) {
    activeGameSessionId = gameSessionId
    synchronized(cacheLock) {
      // Keep cache across positions, or allow game-specific ucinewgame reset
    }
  }

  private var lastSentGameSessionId: String? = null

  /**
   * Cleanly shuts down the persistent Stockfish process (e.g., when backgrounded or closed)
   * so no native processes are leaked.
   */
  suspend fun shutdown() {
    sessionMutex.withLock {
      destroyActiveProcessLocked()
    }
  }

  fun shutdownNow() {
    destroyActiveProcessLocked()
  }

  private fun destroyActiveProcessLocked() {
    val proc = activeProcess
    activeProcess = null
    lastSentGameSessionId = null
    if (proc != null) {
      runCatching { proc.destroy() }
    }
  }

  var onStatusChanged: ((EngineStatus) -> Unit)? = null

  /**
   * Ensures a single warm Stockfish UCI process is running and initialized (`uci` -> `uciok`,
   * options configured, `isready` -> `readyok`). Automatically restarts if the previous process crashed.
   */
  private suspend fun ensureWarmSessionLocked(
    desiredMultiPv: Int,
    requestedEngineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
  ): Result<UciProcess> {
    val existing = activeProcess
    if (existing != null) {
      if (activeEngineType == requestedEngineType && existing.isAlive) {
        val ok = runCatching {
          val multiPvToSet = desiredMultiPv.coerceIn(1, 3)
          if (
            multiPvToSet != currentMultiPv &&
            (supportedOptions.containsKey("MultiPV") || supportedOptions.isEmpty() || multiPvToSet > 1)
          ) {
            val mpvOpt = supportedOptions["MultiPV"]
            val clamped = if (mpvOpt != null) {
              multiPvToSet.coerceIn(mpvOpt.min ?: 1, mpvOpt.max ?: 500)
            } else {
              multiPvToSet
            }
            existing.sendCommand(UciProtocolParser.buildSetOptionCommand("MultiPV", clamped))
            currentMultiPv = clamped
          }
          if (activeGameSessionId != lastSentGameSessionId) {
            existing.sendCommand("ucinewgame")
            lastSentGameSessionId = activeGameSessionId
          }
          existing.sendCommand("isready")
          val timeout = if (requestedEngineType == EngineTypeOption.STOCKFISH_LITE) 10000L else HANDSHAKE_TIMEOUT_MS
          waitForToken(existing, "readyok", timeoutMs = timeout)
        }.getOrDefault(false)

        if (ok) {
          return Result.success(existing)
        }
      }
      destroyActiveProcessLocked()
      crashRestartCount++
    }

    activeEngineType = requestedEngineType
    startupSetOptionsSent.clear()

    if (requestedEngineType == EngineTypeOption.STOCKFISH_LITE) {
      val maxAttempts = 3
      var successfulProc: UciProcess? = null
      var lastError: Throwable? = null

      for (attempt in 1..maxAttempts) {
        val attemptStartTime = System.currentTimeMillis()
        EngineLog.log("Starting Stockfish 19 Lite (attempt $attempt of $maxAttempts)...")
        destroyActiveProcessLocked()

        val attemptRes = runCatching {
          val launcher = liteProcessLauncher ?: WebStockfishProcessLauncher(
            context = context,
            onFatalError = { reason -> handleLiteProcessFatalError(reason) },
          )
          val proc = launcher.launch()
          processLaunchCount++
          activeProcess = proc

          // 20 second overall startup timeout for page load, WASM ready, and uciok handshake
          withTimeout(liteHandshakeTimeoutMs) {
            val webProc = proc as? WebStockfishProcess
            if (webProc != null) {
              val pageLoaded = withContext(ioDispatcher) { webProc.awaitPageLoaded(10_000L) }
              if (!pageLoaded) {
                EngineLog.log("Stockfish 19 Lite warning: page load await exceeded 10s, checking engine ready...")
              }
              val engineReady = withContext(ioDispatcher) { webProc.awaitEngineReady(15_000L) }
              if (!engineReady) {
                EngineLog.log("Stockfish 19 Lite warning: engine ready await exceeded 15s, dispatching uci...")
              }
            }

            proc.sendCommand("uci")
            val optionsMap = linkedMapOf<String, UciOptionDescription>()
            var nameFromUci = "Stockfish 19 Lite"
            var authorFromUci: String? = null
            var uciOk = false

            while (!uciOk) {
              coroutineContext.ensureActive()
              val line = proc.readLine() ?: throw IOException("Stockfish 19 Lite process terminated before uciok.")
              val trimmed = line.trim()
              UciProtocolParser.parseIdName(trimmed)?.let { nameFromUci = it }
              UciProtocolParser.parseIdAuthor(trimmed)?.let { authorFromUci = it }
              UciProtocolParser.parseOptionLine(trimmed)?.let { opt ->
                optionsMap[opt.name] = opt
              }
              if (trimmed == "uciok") {
                uciOk = true
              }
            }

            detectedEngineName = nameFromUci
            detectedEngineAuthor = authorFromUci
            supportedOptions = optionsMap

            // Lite option rules: never send Threads (or force 1), Hash clamped to max 16 MB
            if (optionsMap.containsKey("Hash")) {
              val hashOpt = optionsMap["Hash"]!!
              val maxAllowed = minOf(16, hashOpt.max ?: 16)
              val minAllowed = hashOpt.min ?: 1
              val h = 16.coerceIn(minAllowed, maxAllowed)
              val cmd = UciProtocolParser.buildSetOptionCommand("Hash", h)
              proc.sendCommand(cmd)
              startupSetOptionsSent.add(cmd)
            }

            if (optionsMap.containsKey("UCI_ShowWDL")) {
              val cmd = UciProtocolParser.buildSetOptionCommand("UCI_ShowWDL", true)
              proc.sendCommand(cmd)
              startupSetOptionsSent.add(cmd)
            }

            val multiPvOpt = optionsMap["MultiPV"]
            if (multiPvOpt != null) {
              val minPv = multiPvOpt.min ?: 1
              val maxPv = multiPvOpt.max ?: 500
              val clampedPv = desiredMultiPv.coerceIn(minPv, maxPv)
              val cmd = UciProtocolParser.buildSetOptionCommand("MultiPV", clampedPv)
              proc.sendCommand(cmd)
              startupSetOptionsSent.add(cmd)
              currentMultiPv = clampedPv
            }

            proc.sendCommand("ucinewgame")
            lastSentGameSessionId = activeGameSessionId

            proc.sendCommand("isready")
            val ready = waitForToken(proc, "readyok", timeoutMs = 10_000L)
            if (!ready) {
              throw IOException("Stockfish 19 Lite did not respond with readyok (10s limit).")
            }
          }

          val elapsed = System.currentTimeMillis() - attemptStartTime
          EngineLog.log("Stockfish 19 Lite started successfully in ${elapsed}ms on attempt $attempt of $maxAttempts.")
          proc
        }

        if (attemptRes.isSuccess) {
          successfulProc = attemptRes.getOrThrow()
          lastLiteFailureReason = null
          onStatusChanged?.invoke(
            EngineStatus.Ready(
              engineName = detectedEngineName,
              statusLabel = "$detectedEngineName ready",
              isFallback = false,
              threads = 1,
              hashMb = 16.coerceAtMost(configuredHashMb),
            )
          )
          return Result.success(successfulProc)
        } else {
          val err = attemptRes.exceptionOrNull()!!
          lastError = err
          val elapsed = System.currentTimeMillis() - attemptStartTime
          val errReason = err.message ?: "Unknown error"
          val recentConsoleAndErrors = EngineLog.getLastLines(4).joinToString(" | ")
          EngineLog.log("Stockfish 19 Lite start attempt $attempt of $maxAttempts failed in ${elapsed}ms: $errReason (recent logs: $recentConsoleAndErrors)")
          destroyActiveProcessLocked()
          if (attempt < maxAttempts) {
            delay(500L) // Short pause between automatic retries
          }
        }
      }

      val failedProc = activeProcess
      lastProcessExitCode = failedProc?.exitCodeOrNull
      lastProcessStderrOutput = failedProc?.recentOutputTail?.takeIf { it.isNotBlank() }
      destroyActiveProcessLocked()
      val reason = lastError?.message ?: "Failed after $maxAttempts attempts"
      lastLiteFailureReason = "Stockfish 19 Lite could not start: $reason"
      EngineLog.log("Stockfish 19 Lite initialization exhausted all $maxAttempts attempts: $lastLiteFailureReason")
      onStatusChanged?.invoke(EngineStatus.Failed(lastLiteFailureReason!!))
      return Result.failure(IOException(lastLiteFailureReason!!, lastError))
    }

    return runCatching {
      // PART 3(a): Make sure filesDir/engine/nn-1a298aa575a0.nnue exists with exactly 98511183 bytes
      var brainFile: File? = null
      val ctx = context
      if (ctx != null) {
        val engineDir = StockfishBrainManager.getEngineDir(ctx)
        val targetBrain = StockfishBrainManager.getBrainFile(engineDir)
        if (!targetBrain.exists() || targetBrain.length() != StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES) {
          onStatusChanged?.invoke(EngineStatus.Preparing("Preparing engine (first run only)"))
        }
        brainFile = StockfishBrainManager.ensureBrainFile(
          engineDir = engineDir,
          openAssetStream = { ctx.assets.open(StockfishBrainManager.BRAIN_FILE_NAME) },
        )
      }

      val proc = processLauncher.launch()
      processLaunchCount++
      activeProcess = proc

      proc.sendCommand("uci")
      val optionsMap = linkedMapOf<String, UciOptionDescription>()
      var nameFromUci = "Stockfish 19"
      var authorFromUci: String? = null
      var uciOk = false

      val handshakeCompleted = withTimeoutOrNull(HANDSHAKE_TIMEOUT_MS) {
        while (!uciOk) {
          coroutineContext.ensureActive()
          val line = proc.readLine() ?: throw IOException("Engine process terminated before uciok.")
          val trimmed = line.trim()
          UciProtocolParser.parseIdName(trimmed)?.let { nameFromUci = it }
          UciProtocolParser.parseIdAuthor(trimmed)?.let { authorFromUci = it }
          UciProtocolParser.parseOptionLine(trimmed)?.let { opt ->
            optionsMap[opt.name] = opt
          }
          if (trimmed == "uciok") {
            uciOk = true
          }
        }
        true
      } ?: false

      if (!handshakeCompleted || !uciOk) {
        destroyActiveProcessLocked()
        throw IOException("Engine process timed out waiting for uciok.")
      }

      detectedEngineName = nameFromUci
      detectedEngineAuthor = authorFromUci
      supportedOptions = optionsMap

      // PART 3(b): Before the first isready send: setoption name EvalFile value <full absolute path of the file>
      val evalPath = brainFile?.absolutePath ?: run {
        ctx?.let { StockfishBrainManager.getBrainFile(StockfishBrainManager.getEngineDir(it)).absolutePath }
      }
      if (evalPath != null) {
        val evalCmd = "setoption name EvalFile value $evalPath"
        proc.sendCommand(evalCmd)
        startupSetOptionsSent.add(evalCmd)
      }

      // Configure real engine options based on reported capabilities
      val threadsOpt = optionsMap["Threads"]
      val threadsToSet = if (threadsOpt?.min != null && threadsOpt.max != null) {
        configuredThreads.coerceIn(threadsOpt.min, threadsOpt.max)
      } else {
        configuredThreads
      }
      configuredThreads = threadsToSet
      if (threadsOpt != null || optionsMap.isEmpty()) {
        val cmd = UciProtocolParser.buildSetOptionCommand("Threads", threadsToSet)
        proc.sendCommand(cmd)
        startupSetOptionsSent.add(cmd)
      }

      val hashOpt = optionsMap["Hash"]
      val hashToSet = if (hashOpt?.min != null && hashOpt.max != null) {
        configuredHashMb.coerceIn(hashOpt.min, hashOpt.max)
      } else {
        configuredHashMb
      }
      configuredHashMb = hashToSet
      if (hashOpt != null || optionsMap.isEmpty()) {
        val cmd = UciProtocolParser.buildSetOptionCommand("Hash", hashToSet)
        proc.sendCommand(cmd)
        startupSetOptionsSent.add(cmd)
      }

      if (optionsMap.containsKey("UCI_ShowWDL")) {
        val cmd = UciProtocolParser.buildSetOptionCommand("UCI_ShowWDL", true)
        proc.sendCommand(cmd)
        startupSetOptionsSent.add(cmd)
      }

      val multiPvToSet = desiredMultiPv.coerceIn(1, 3)
      if (optionsMap.containsKey("MultiPV") || multiPvToSet > 1) {
        val cmd = UciProtocolParser.buildSetOptionCommand("MultiPV", multiPvToSet)
        proc.sendCommand(cmd)
        startupSetOptionsSent.add(cmd)
      }
      currentMultiPv = multiPvToSet

      proc.sendCommand("ucinewgame")
      lastSentGameSessionId = activeGameSessionId

      proc.sendCommand("isready")
      val ready = waitForToken(proc, "readyok", timeoutMs = HANDSHAKE_TIMEOUT_MS)
      if (!ready) {
        destroyActiveProcessLocked()
        throw IOException("Engine process did not respond with readyok.")
      }

      // PART 3(c): Treat the engine as ready only if it reports NNUE enabled / evaluates normally
      val outputTail = proc.recentOutputTail
      if (outputTail.contains("EvalFile error", ignoreCase = true) || outputTail.contains("failed to load", ignoreCase = true)) {
        destroyActiveProcessLocked()
        throw IOException("Stockfish 19 reported error loading NNUE network file ($evalPath): $outputTail")
      }

      lastNativeFailureReason = null
      lastNativeExceptionInfo = null
      lastProcessExitCode = null
      lastProcessStderrOutput = proc.recentOutputTail.takeIf { it.isNotBlank() }
      onStatusChanged?.invoke(
        EngineStatus.Ready(
          engineName = detectedEngineName,
          statusLabel = "$detectedEngineName ready",
          isFallback = false,
          threads = configuredThreads,
          hashMb = configuredHashMb,
        )
      )
      proc
    }.onFailure { err ->
      val failedProc = activeProcess
      lastProcessExitCode = failedProc?.exitCodeOrNull
      lastProcessStderrOutput = failedProc?.recentOutputTail?.takeIf { it.isNotBlank() }
      destroyActiveProcessLocked()
      val causeInfo = err.cause?.let { " | Cause: ${it.javaClass.name}: ${it.message}" }.orEmpty()
      lastNativeExceptionInfo = "${err.javaClass.name}: ${err.message}$causeInfo"
      lastNativeFailureReason = err.message ?: "Native Stockfish 19 process failed to start"
      onStatusChanged?.invoke(
        EngineStatus.Ready(
          engineName = "Limited fallback engine",
          statusLabel = "Limited fallback engine • ${EngineAnalysisResult.LIMITED_FALLBACK_WARNING}",
          isFallback = true,
          fallbackReason = lastNativeFailureReason,
          threads = 1,
          hashMb = 0,
        )
      )
    }
  }

  private suspend fun waitForToken(
    proc: UciProcess,
    expectedToken: String,
    timeoutMs: Long,
  ): Boolean {
    return withTimeoutOrNull(timeoutMs) {
      while (true) {
        coroutineContext.ensureActive()
        val line = proc.readLine() ?: return@withTimeoutOrNull false
        if (line.trim() == expectedToken) {
          return@withTimeoutOrNull true
        }
      }
      false
    } ?: false
  }

  /**
   * Executes a single UCI search command (`go ...`) on the warm [proc], collecting `info` lines
   * across all MultiPV streams and waiting for `bestmove`.
   *
   * - If the coroutine is cancelled (e.g. user taps Stop), sends `stop` in a `NonCancellable` block
   *   and drains until `bestmove` so the session remains synchronized.
   * - If the search times out, sends `stop` and drains `bestmove`, returning the best `info` collected.
   */
  private suspend fun executeSingleUciSearchLocked(
    proc: UciProcess,
    position: ChessPosition,
    goCommand: String,
    timeoutMs: Long,
  ): EngineAnalysisResult {
    val fen = position.toFen()
    proc.sendCommand(UciProtocolParser.buildPositionCommand(fen))
    proc.sendCommand(goCommand)

    val latestByMultiPv = sortedMapOf<Int, ParsedUciInfo>()
    var bestMoveUci: String? = null
    var processCrashed = false

    try {
      val finishedInTime = withTimeoutOrNull(timeoutMs) {
        while (bestMoveUci == null) {
          coroutineContext.ensureActive()
          val line = proc.readLine()
          if (line == null) {
            processCrashed = true
            break
          }
          val info = UciProtocolParser.parseInfoLine(line, position.sideToMove)
          if (info != null) {
            latestByMultiPv[info.multiPv] = info
          } else {
            val bm = UciProtocolParser.parseBestMoveLine(line)
            if (bm != null) {
              bestMoveUci = bm
            } else if (line.trim().startsWith("bestmove")) {
              // e.g. `bestmove (none)` in checkmate/stalemate positions
              break
            }
          }
        }
        true
      } ?: false

      if (processCrashed) {
        destroyActiveProcessLocked()
        crashRestartCount++
        throw IOException("Engine process terminated unexpectedly during search.")
      }

      if (!finishedInTime && bestMoveUci == null) {
        // Per-search timeout reached: send `stop` and drain until `bestmove` to keep session warm
        runCatching { proc.sendCommand("stop") }
        val drained = drainBestMoveAfterStop(proc, position.sideToMove, latestByMultiPv)
        if (drained != null) {
          bestMoveUci = drained
        }
      }
    } catch (cancel: CancellationException) {
      // User or caller cancelled search: send `stop` and drain `bestmove` so process stays clean
      withContext(NonCancellable) {
        runCatching {
          if (proc.isAlive) {
            proc.sendCommand("stop")
            drainBestMoveAfterStop(proc, position.sideToMove, latestByMultiPv)
          }
        }
      }
      throw cancel
    }

    val validatedPvLines = latestByMultiPv.values.map { info ->
      UciProtocolParser.toValidatedPvLine(position, info)
    }
    val primaryLine = validatedPvLines.firstOrNull { it.multiPvIndex == 1 }
      ?: validatedPvLines.firstOrNull()

    val resolvedBestMove = bestMoveUci?.let { UciProtocolParser.resolveUciMove(position, it) }
      ?: primaryLine?.legalMoves?.firstOrNull()
    val resolvedBestSan = resolvedBestMove?.let { PgnParser.formatMoveToSan(position, it) }

    val terminalEvaluation = if (position.legalMoves().isEmpty()) {
      when (position.gameStatus()) {
        GameStatus.CHECKMATE -> EvaluationScore.MateIn(if (position.sideToMove == PieceColor.WHITE) -1 else 1)
        else -> EvaluationScore.Centipawns(0)
      }
    } else {
      primaryLine?.evaluation ?: EvaluationScore.Centipawns(0)
    }

    return EngineAnalysisResult(
      evaluation = terminalEvaluation,
      bestMove = resolvedBestMove,
      bestMoveSan = resolvedBestSan,
      principalVariationUci = primaryLine?.uciMoves ?: listOfNotNull(resolvedBestMove?.toUciString()),
      principalVariationMoves = primaryLine?.legalMoves ?: listOfNotNull(resolvedBestMove),
      principalVariationSan = primaryLine?.sanMoves ?: listOfNotNull(resolvedBestSan),
      multiPvLines = validatedPvLines,
      depthReached = primaryLine?.depth ?: 0,
      selectiveDepthReached = primaryLine?.selectiveDepth,
      nodesSearched = primaryLine?.nodes,
      nodesPerSecond = primaryLine?.nps,
      wdl = primaryLine?.wdl,
      engineName = detectedEngineName,
      isFallbackEngine = false,
      fallbackReason = null,
      fromCache = false,
    )
  }

  private suspend fun drainBestMoveAfterStop(
    proc: UciProcess,
    sideToMove: PieceColor,
    latestByMultiPv: MutableMap<Int, ParsedUciInfo>,
  ): String? {
    var bestMove: String? = null
    val drainedOk = withTimeoutOrNull(STOP_DRAIN_TIMEOUT_MS) {
      while (true) {
        val line = proc.readLine() ?: return@withTimeoutOrNull false
        val info = UciProtocolParser.parseInfoLine(line, sideToMove)
        if (info != null) {
          latestByMultiPv[info.multiPv] = info
        } else {
          val bm = UciProtocolParser.parseBestMoveLine(line)
          if (bm != null) {
            bestMove = bm
            return@withTimeoutOrNull true
          }
          if (line.trim().startsWith("bestmove")) {
            return@withTimeoutOrNull true
          }
        }
      }
      false
    } ?: false

    if (!drainedOk) {
      destroyActiveProcessLocked()
      crashRestartCount++
    }
    return bestMove
  }

  /**
   * Analyzes [position] using the requested engine (native Stockfish 19, Stockfish 19 Lite, or
   * fallback engine). Results are cached by (engineKey, FEN, depth, time, multiPv) so identical
   * positions searched with different settings or engines never mix.
   */
  suspend fun analyzePosition(
    position: ChessPosition,
    engineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
    settings: EngineSearchSettings = EngineSearchSettings(),
    useCache: Boolean = true,
  ): Result<EngineAnalysisResult> = withContext(ioDispatcher) {
    if (engineType == EngineTypeOption.UNCONFIGURED) {
      return@withContext Result.failure(IllegalStateException("No chess engine configured."))
    }

    if (engineType == EngineTypeOption.STOCKFISH_LITE) {
      val liteCacheKey = AnalysisCacheKey(
        engineKey = EngineTypeOption.STOCKFISH_LITE.storageKey,
        fen = position.toFen(),
        targetDepth = settings.targetDepth,
        moveTimeMillis = settings.moveTimeMillis,
        multiPv = settings.multiPv,
        isFallbackEngine = false,
      )
      if (useCache) {
        synchronized(cacheLock) {
          analysisCache[liteCacheKey]?.let { cached ->
            return@withContext Result.success(cached.copy(fromCache = true))
          }
        }
      }

      val liteAttempt = sessionMutex.withLock {
        if (useCache) {
          synchronized(cacheLock) {
            analysisCache[liteCacheKey]?.let { cached ->
              return@withLock Result.success(cached.copy(fromCache = true))
            }
          }
        }

        val sessionRes = ensureWarmSessionLocked(settings.multiPv, EngineTypeOption.STOCKFISH_LITE)
        if (sessionRes.isFailure) {
          Result.failure(sessionRes.exceptionOrNull() ?: IOException("Stockfish 19 Lite session unavailable"))
        } else {
          val proc = sessionRes.getOrThrow()
          val searchAttempt = runCatching {
            executeUciSearchWithSettingsLocked(proc, position, settings)
          }
          if (searchAttempt.isFailure && searchAttempt.exceptionOrNull() !is CancellationException) {
            val retrySession = ensureWarmSessionLocked(settings.multiPv, EngineTypeOption.STOCKFISH_LITE)
            if (retrySession.isSuccess) {
              runCatching {
                executeUciSearchWithSettingsLocked(retrySession.getOrThrow(), position, settings)
              }
            } else {
              searchAttempt
            }
          } else {
            searchAttempt
          }
        }
      }

      if (liteAttempt.isSuccess) {
        val result = liteAttempt.getOrThrow()
        if (useCache) {
          synchronized(cacheLock) {
            analysisCache[liteCacheKey] = result
          }
        }
        return@withContext Result.success(result)
      }

      val err = liteAttempt.exceptionOrNull()
      if (err is CancellationException) {
        throw err
      }
      val errReason = err?.message ?: "Stockfish 19 Lite analysis failed"
      lastLiteFailureReason = "Stockfish 19 Lite could not start: $errReason"
      onStatusChanged?.invoke(EngineStatus.Failed(lastLiteFailureReason!!))
      return@withContext Result.failure(IOException(lastLiteFailureReason!!, err))
    }

    val nativeCacheKey = AnalysisCacheKey(
      engineKey = EngineTypeOption.STOCKFISH_UCI.storageKey,
      fen = position.toFen(),
      targetDepth = settings.targetDepth,
      moveTimeMillis = settings.moveTimeMillis,
      multiPv = settings.multiPv,
      isFallbackEngine = false,
    )
    if (useCache) {
      synchronized(cacheLock) {
        analysisCache[nativeCacheKey]?.let { cached ->
          return@withContext Result.success(cached.copy(fromCache = true))
        }
      }
    }

    val nativeAttempt = sessionMutex.withLock {
      if (useCache) {
        synchronized(cacheLock) {
          analysisCache[nativeCacheKey]?.let { cached ->
            return@withLock Result.success(cached.copy(fromCache = true))
          }
        }
      }

      val sessionRes = ensureWarmSessionLocked(settings.multiPv, EngineTypeOption.STOCKFISH_UCI)
      if (sessionRes.isFailure) {
        Result.failure(sessionRes.exceptionOrNull() ?: IOException("Stockfish session unavailable"))
      } else {
        val proc = sessionRes.getOrThrow()
        val searchAttempt = runCatching {
          executeUciSearchWithSettingsLocked(proc, position, settings)
        }
        if (searchAttempt.isFailure && searchAttempt.exceptionOrNull() !is CancellationException) {
          val retrySession = ensureWarmSessionLocked(settings.multiPv, EngineTypeOption.STOCKFISH_UCI)
          if (retrySession.isSuccess) {
            runCatching {
              executeUciSearchWithSettingsLocked(retrySession.getOrThrow(), position, settings)
            }
          } else {
            searchAttempt
          }
        } else {
          searchAttempt
        }
      }
    }

    if (nativeAttempt.isSuccess) {
      val result = nativeAttempt.getOrThrow()
      if (useCache) {
        synchronized(cacheLock) {
          analysisCache[nativeCacheKey] = result
        }
      }
      return@withContext Result.success(result)
    }

    val err = nativeAttempt.exceptionOrNull()
    if (err is CancellationException) {
      throw err
    }
    val errReason = err?.message ?: lastNativeFailureReason ?: "Stockfish analysis failed"
    lastNativeFailureReason = errReason
    onStatusChanged?.invoke(EngineStatus.Failed(errReason))
    return@withContext Result.failure(IOException(errReason, err))
  }

  private suspend fun executeUciSearchWithSettingsLocked(
    proc: UciProcess,
    position: ChessPosition,
    settings: EngineSearchSettings,
  ): EngineAnalysisResult {
    val timeoutMs = settings.moveTimeMillis + 2500L
    return executeSingleUciSearchLocked(
      proc = proc,
      position = position,
      goCommand = UciProtocolParser.buildGoCommand(settings),
      timeoutMs = timeoutMs,
    )
  }

  suspend fun analyzePosition(
    position: ChessPosition,
    engineType: EngineTypeOption,
    limits: SearchLimitsPreset,
  ): Result<EngineAnalysisResult> {
    val settings = when (limits) {
      SearchLimitsPreset.FAST -> EngineSearchSettings(timeSeconds = 0.5f, targetDepth = 12)
      SearchLimitsPreset.BALANCED -> EngineSearchSettings(timeSeconds = 1.5f, targetDepth = 18)
      SearchLimitsPreset.THOROUGH -> EngineSearchSettings(timeSeconds = 3.0f, targetDepth = 22)
    }
    return analyzePosition(position, engineType, settings)
  }

  /**
   * Runs the Settings "Engine self-test": starts the selected engine session, runs `go depth 12` on the
   * standard starting position without using cached results, and returns the real output metrics.
   */
  suspend fun runSelfTest(
    selectedEngineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
  ): EngineSelfTestResult = withContext(ioDispatcher) {
    val startPosition = ChessPosition.standardStartingPosition()
    val testSettings = EngineSearchSettings(
      targetDepth = 12,
      timeSeconds = 2.0f,
      multiPv = 1,
    )

    val ctx = context
    val actManager = ctx?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    actManager?.getMemoryInfo(memInfo)
    val totalRamMb = (memInfo.totalMem / (1024L * 1024L))
    val availRamMb = (memInfo.availMem / (1024L * 1024L))
    val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L))

    val webViewPackageInfo = ctx?.let { c ->
      runCatching {
        WebViewCompat.getCurrentWebViewPackage(c)
      }.getOrNull() ?: run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        } else null
      }
    }
    val webViewPkgStr = if (webViewPackageInfo != null) {
      "${webViewPackageInfo.packageName} v${webViewPackageInfo.versionName ?: "unknown"}"
    } else {
      "Android System WebView"
    }

    val exits = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && actManager != null && ctx != null) {
      runCatching {
        val hist = actManager.getHistoricalProcessExitReasons(ctx.packageName, 0, 5)
        for (exit in hist) {
          val reasonStr = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH -> "CRASH"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
            ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_OTHER -> "OTHER"
            else -> "REASON_${exit.reason}"
          }
          val pss = exit.pss / (1024 * 1024)
          val rss = exit.rss / (1024 * 1024)
          val desc = exit.description ?: "none"
          exits.add("[$reasonStr] status=${exit.status}, importance=${exit.importance}, pss=${pss}MB, rss=${rss}MB, desc='$desc'")
        }
      }
    }

    if (selectedEngineType == EngineTypeOption.STOCKFISH_LITE) {
      try {
        val resultAttempt = analyzePosition(
          position = startPosition,
          engineType = EngineTypeOption.STOCKFISH_LITE,
          settings = testSettings,
          useCache = false,
        )
        val result = resultAttempt.getOrThrow()
        return@withContext EngineSelfTestResult(
          success = true,
          isNativeStockfish = false,
          isLiteEngine = true,
          engineName = result.engineName,
          bestMoveUci = result.bestMove?.toUciString(),
          bestMoveSan = result.bestMoveSan,
          evaluation = result.evaluation,
          depthReached = result.depthReached,
          selectiveDepthReached = result.selectiveDepthReached,
          nodesSearched = result.nodesSearched,
          nodesPerSecond = result.nodesPerSecond,
          wdl = result.wdl,
          configuredThreads = 1,
          configuredHashMb = 0,
          reportedOptionsCount = supportedOptions.size,
          statusSummary = "${result.engineName} ready",
          fallbackReason = null,
          cpuAbis = Build.SUPPORTED_ABIS?.joinToString(", ") ?: "unknown",
          androidVersion = "Android ${Build.VERSION.RELEASE ?: "JVM"} (API ${Build.VERSION.SDK_INT})",
          startupSetOptionsSent = startupSetOptionsSent.toList(),
          webViewPackageAndVersion = webViewPkgStr,
          totalRamMb = totalRamMb,
          availableRamMb = availRamMb,
          appMaxHeapMb = maxHeapMb,
          recentApplicationExitInfos = exits,
        )
      } catch (e: Throwable) {
        val failReason = e.message ?: "Stockfish 19 Lite could not start"
        return@withContext EngineSelfTestResult(
          success = false,
          isNativeStockfish = false,
          isLiteEngine = true,
          engineName = "Stockfish 19 Lite",
          bestMoveUci = null,
          bestMoveSan = null,
          evaluation = EvaluationScore.Unavailable,
          depthReached = 0,
          nodesSearched = 0L,
          nodesPerSecond = 0L,
          statusSummary = "Stockfish 19 Lite could not start: $failReason",
          fallbackReason = failReason,
          exceptionInfo = e.stackTraceToString(),
          cpuAbis = Build.SUPPORTED_ABIS?.joinToString(", ") ?: "unknown",
          androidVersion = "Android ${Build.VERSION.RELEASE ?: "JVM"} (API ${Build.VERSION.SDK_INT})",
          startupSetOptionsSent = startupSetOptionsSent.toList(),
          webViewPackageAndVersion = webViewPkgStr,
          totalRamMb = totalRamMb,
          availableRamMb = availRamMb,
          appMaxHeapMb = maxHeapMb,
          recentApplicationExitInfos = exits,
        )
      }
    }

    val probe = if (processLauncher is NativeStockfishProcessLauncher) {
      processLauncher.probeEnvironment()
    } else {
      val abis = Build.SUPPORTED_ABIS?.takeIf { it.isNotEmpty() }?.joinToString(", ")
        ?: System.getProperty("os.arch", "unknown")
      NativeBinaryProbe(
        triedPath = "Custom/Fake UciProcessLauncher",
        exists = true,
        sizeBytes = 0L,
        canExecute = true,
        cpuAbis = abis,
        androidVersion = "Android ${Build.VERSION.RELEASE ?: "JVM"} (API ${Build.VERSION.SDK_INT})",
      )
    }

    val result = analyzePosition(
      position = startPosition,
      engineType = EngineTypeOption.STOCKFISH_UCI,
      settings = testSettings,
      useCache = false,
    ).getOrNull()

    val engineDir = ctx?.let { StockfishBrainManager.getEngineDir(it) }
    val brainFile = engineDir?.let { StockfishBrainManager.getBrainFile(it) }
    val nativeLibDir = ctx?.applicationInfo?.nativeLibraryDir ?: "N/A"
    val binaryUsed = probe.triedPath
    val brainPath = brainFile?.absolutePath ?: "files/engine/${StockfishBrainManager.BRAIN_FILE_NAME}"
    val brainSize = if (brainFile?.exists() == true) brainFile.length() else 0L

    if (result != null && !result.isFallbackEngine) {
      val isNnueActive = brainSize == StockfishBrainManager.EXPECTED_BRAIN_SIZE_BYTES
      EngineSelfTestResult(
        success = true,
        isNativeStockfish = true,
        isLiteEngine = false,
        engineName = detectedEngineName,
        bestMoveUci = result.bestMove?.toUciString(),
        bestMoveSan = result.bestMoveSan,
        evaluation = result.evaluation,
        depthReached = result.depthReached,
        selectiveDepthReached = result.selectiveDepthReached,
        nodesSearched = result.nodesSearched,
        nodesPerSecond = result.nodesPerSecond,
        wdl = result.wdl,
        configuredThreads = configuredThreads,
        configuredHashMb = configuredHashMb,
        reportedOptionsCount = supportedOptions.size,
        statusSummary = "$detectedEngineName ready",
        fallbackReason = null,
        triedBinaryPath = probe.triedPath,
        binaryExists = probe.exists,
        binarySizeBytes = probe.sizeBytes,
        binaryCanExecute = probe.canExecute,
        cpuAbis = probe.cpuAbis,
        androidVersion = probe.androidVersion,
        exceptionInfo = null,
        processExitCode = activeProcess?.exitCodeOrNull,
        stderrOutput = lastProcessStderrOutput,
        environmentDiagnostics = probe.environmentDiagnostics,
        nativeLibraryDirPath = nativeLibDir,
        libStockfishUsed = binaryUsed,
        brainFilePath = brainPath,
        brainFileSizeBytes = brainSize,
        isNnueEnabled = isNnueActive,
        nnueStatusText = if (isNnueActive) "Enabled (${StockfishBrainManager.BRAIN_FILE_NAME})" else "Disabled/Corrupted",
        startupSetOptionsSent = startupSetOptionsSent.toList(),
        webViewPackageAndVersion = webViewPkgStr,
        totalRamMb = totalRamMb,
        availableRamMb = availRamMb,
        appMaxHeapMb = maxHeapMb,
        recentApplicationExitInfos = exits,
      )
    } else {
      val reason = result?.fallbackReason
        ?: lastNativeFailureReason
        ?: "Stockfish 19 native binary could not execute on this device ABI."
      EngineSelfTestResult(
        success = false,
        isNativeStockfish = false,
        isLiteEngine = false,
        engineName = result?.engineName ?: "Limited fallback engine",
        bestMoveUci = result?.bestMove?.toUciString(),
        bestMoveSan = result?.bestMoveSan,
        evaluation = result?.evaluation ?: EvaluationScore.Unavailable,
        depthReached = result?.depthReached ?: 0,
        selectiveDepthReached = result?.selectiveDepthReached,
        nodesSearched = result?.nodesSearched,
        nodesPerSecond = result?.nodesPerSecond,
        wdl = result?.wdl,
        configuredThreads = 1,
        configuredHashMb = 0,
        reportedOptionsCount = 0,
        statusSummary = "${EngineAnalysisResult.LIMITED_FALLBACK_WARNING} ($reason)",
        fallbackReason = reason,
        triedBinaryPath = probe.triedPath,
        binaryExists = probe.exists,
        binarySizeBytes = probe.sizeBytes,
        binaryCanExecute = probe.canExecute,
        cpuAbis = probe.cpuAbis,
        androidVersion = probe.androidVersion,
        exceptionInfo = lastNativeExceptionInfo ?: reason,
        processExitCode = lastProcessExitCode,
        stderrOutput = lastProcessStderrOutput,
        environmentDiagnostics = probe.environmentDiagnostics,
        nativeLibraryDirPath = nativeLibDir,
        libStockfishUsed = binaryUsed,
        brainFilePath = brainPath,
        brainFileSizeBytes = brainSize,
        isNnueEnabled = false,
        nnueStatusText = "Disabled/Unavailable",
        startupSetOptionsSent = startupSetOptionsSent.toList(),
        webViewPackageAndVersion = webViewPkgStr,
        totalRamMb = totalRamMb,
        availableRamMb = availRamMb,
        appMaxHeapMb = maxHeapMb,
        recentApplicationExitInfos = exits,
      )
    }
  }

  fun isEngineAlive(): Boolean = activeProcess?.isAlive == true

  fun collectDiagnosticReport(selectedEngineType: EngineTypeOption): String {
    val ctx = context
    val actManager = ctx?.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    actManager?.getMemoryInfo(memInfo)
    val totalRamMb = (memInfo.totalMem / (1024L * 1024L))
    val availRamMb = (memInfo.availMem / (1024L * 1024L))
    val maxHeapMb = (Runtime.getRuntime().maxMemory() / (1024L * 1024L))

    val webViewPkgInfo = ctx?.let { c ->
      runCatching {
        WebViewCompat.getCurrentWebViewPackage(c)
      }.getOrNull() ?: run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
          runCatching { WebView.getCurrentWebViewPackage() }.getOrNull()
        } else null
      }
    }
    val webViewStr = if (webViewPkgInfo != null) {
      "${webViewPkgInfo.packageName} v${webViewPkgInfo.versionName ?: "unknown"}"
    } else {
      "Android System WebView"
    }

    val alive = isEngineAlive()

    val latestExitReason = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && actManager != null && ctx != null) {
      runCatching {
        val hist = actManager.getHistoricalProcessExitReasons(ctx.packageName, 0, 1)
        hist.firstOrNull()?.let { exit ->
          val reasonStr = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH -> "CRASH"
            ApplicationExitInfo.REASON_ANR -> "ANR"
            ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
            ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_OTHER -> "OTHER"
            else -> "REASON_${exit.reason}"
          }
          "[$reasonStr] status=${exit.status}, importance=${exit.importance}, pss=${exit.pss / (1024 * 1024)}MB, rss=${exit.rss / (1024 * 1024)}MB, desc='${exit.description ?: "none"}'"
        }
      }.getOrNull() ?: "None recorded"
    } else {
      "N/A (requires Android 11+)"
    }

    val last20Io = EngineLog.getLastLines(20)

    return buildString {
      appendLine("=== Chess Analysis Diagnostic Info ===")
      appendLine("Android Version: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
      appendLine("WebView Package & Version: $webViewStr")
      appendLine("Device Model: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
      appendLine("Total RAM: ${totalRamMb} MB | Available RAM: ${availRamMb} MB")
      appendLine("App Max Heap: ${maxHeapMb} MB")
      appendLine("Selected Engine: ${selectedEngineType.displayName} (${selectedEngineType.storageKey})")
      appendLine("Engine Currently Alive: $alive (detectedName=$detectedEngineName)")
      appendLine("Startup setoption lines sent (${startupSetOptionsSent.size}):")
      if (startupSetOptionsSent.isEmpty()) {
        appendLine("  <none>")
      } else {
        for (opt in startupSetOptionsSent) {
          appendLine("  - $opt")
        }
      }
      appendLine("Latest ApplicationExitInfo: $latestExitReason")
      appendLine()
      appendLine("Last ${last20Io.size} Lines of Engine I/O:")
      if (last20Io.isEmpty()) {
        appendLine("  <no engine events recorded>")
      } else {
        for (line in last20Io) {
          appendLine("  $line")
        }
      }
    }
  }

  companion object {

    const val DEFAULT_THREADS = 2
    const val DEFAULT_HASH_MB = 64
    private const val HANDSHAKE_TIMEOUT_MS = 4000L
    private const val STOP_DRAIN_TIMEOUT_MS = 1500L
    private const val MAX_CACHE_ENTRIES = 512
  }
}

