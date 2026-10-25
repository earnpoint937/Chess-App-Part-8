package com.example.domain.engine

import com.example.domain.chess.ChessMove
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp

/**
 * Evaluation score normalized to White's perspective (+ favors White, - favors Black).
 *
 * Visual mapping convention for the Evaluation Bar:
 * - [Unavailable]: returns 0.5f (neutral 50/50 equilibrium split) and displays "—".
 * - [Centipawns]: maps centipawns to White's visual fill fraction in [0.05f, 0.95f] using a smooth
 *   logistic win-probability curve: `1 / (1 + exp(-0.004 * cp))`.
 *   +0.00 -> 0.50, +1.00 (100cp) -> ~0.60, +3.00 (300cp) -> ~0.77, +6.00 (600cp) -> ~0.92.
 * - [MateIn]: maps positive mate for White (> 0) to 1.0f and negative mate for Black (< 0) to 0.0f.
 */
const val ENGINE_MAX_DEPTH = 30
const val DEFAULT_DEPTH = 15
const val MIN_DEPTH = 6
const val DEFAULT_TIME_SECONDS = 1.0f
const val MIN_TIME_SECONDS = 0.5f
const val MAX_TIME_SECONDS = 5.0f
const val TIME_SECONDS_STEP = 0.5f

val TIME_OPTIONS: List<Float> = listOf(
  0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f, 4.5f, 5.0f
)
val TIME_STEP_OPTIONS: List<Float> = TIME_OPTIONS

/**
 * Formats chess evaluation for display:
 * 577 -> +5.77, -1900 -> -10, 1000 -> +10, mate 3 -> M3, mate -5 -> -M5.
 */
fun formatEvalForDisplay(cp: Int?, mate: Int?): String {
  if (mate != null) {
    return if (mate > 0) "M$mate" else "-M${abs(mate)}"
  }
  if (cp == null) return "..."
  val clamped = cp.coerceIn(-1000, 1000)
  if (abs(clamped) >= 1000) {
    return if (clamped > 0) "+10" else "-10"
  }
  val pawns = clamped / 100.0
  val sign = when {
    clamped > 0 -> "+"
    clamped < 0 -> "-"
    else -> ""
  }
  return String.format(Locale.US, "%s%.2f", sign, abs(pawns))
}

sealed interface EvaluationScore {
  data object Unavailable : EvaluationScore

  data class Centipawns(val whitePerspectiveCp: Int) : EvaluationScore

  data class MateIn(val whitePerspectiveMoves: Int) : EvaluationScore

  fun whiteFillFraction(): Float = when (this) {
    Unavailable -> 0.5f
    is Centipawns -> {
      val winProb = (1.0 / (1.0 + exp(-0.00368208 * whitePerspectiveCp.toDouble()))).toFloat()
      winProb.coerceIn(0.01f, 0.99f)
    }
    is MateIn -> if (whitePerspectiveMoves > 0) 1.0f else 0.0f
  }

  fun formattedDisplay(): String = when (this) {
    Unavailable -> formatEvalForDisplay(null, null)
    is Centipawns -> formatEvalForDisplay(whitePerspectiveCp, null)
    is MateIn -> formatEvalForDisplay(null, whitePerspectiveMoves)
  }
}

/**
 * Win / Draw / Loss probabilities (in per-mille, 0..1000) normalized to White's perspective.
 */
data class WdlStats(
  val whiteWinPerMille: Int,
  val drawPerMille: Int,
  val blackWinPerMille: Int,
) {
  fun formattedSummary(): String {
    val w = (whiteWinPerMille / 10.0)
    val d = (drawPerMille / 10.0)
    val b = (blackWinPerMille / 10.0)
    return String.format(Locale.US, "W %.1f%% • D %.1f%% • B %.1f%%", w, d, b)
  }
}

/**
 * UCI option metadata parsed from `option name ... type ...` lines during `uci` initialization.
 */
data class UciOptionDescription(
  val name: String,
  val type: String,
  val defaultValue: String? = null,
  val min: Int? = null,
  val max: Int? = null,
)

/**
 * Principal variation line parsed from UCI `info` output and validated against legal chess moves.
 */
data class PvLine(
  val multiPvIndex: Int = 1,
  val depth: Int = 0,
  val selectiveDepth: Int? = null,
  val evaluation: EvaluationScore = EvaluationScore.Unavailable,
  val wdl: WdlStats? = null,
  val nodes: Long? = null,
  val nps: Long? = null,
  val uciMoves: List<String> = emptyList(),
  val legalMoves: List<ChessMove> = emptyList(),
  val sanMoves: List<String> = emptyList(),
)

enum class EngineTypeOption(
  val storageKey: String,
  val displayName: String,
  val description: String,
) {
  STOCKFISH_UCI(
    storageKey = "stockfish_uci",
    displayName = "Stockfish 19 (native, default)",
    description = "Bundled Stockfish 19 UCI engine (ARM64 / ARMv7 with official NNUE network)",
  ),
  STOCKFISH_LITE(
    storageKey = "stockfish_lite",
    displayName = "Stockfish 19 Lite (web engine)",
    description = "Stockfish.js single-threaded WebAssembly engine",
  ),
  BUILT_IN_LOCAL(
    storageKey = "built_in_local",
    displayName = "Limited fallback engine",
    description = "Limited engine, results are approximate",
  ),
  UNCONFIGURED(
    storageKey = "unconfigured",
    displayName = "No engine selected",
    description = "Manual board review only",
  );

  companion object {
    fun fromKey(key: String?): EngineTypeOption = when (key) {
      STOCKFISH_LITE.storageKey -> STOCKFISH_LITE
      BUILT_IN_LOCAL.storageKey -> STOCKFISH_UCI
      STOCKFISH_UCI.storageKey -> STOCKFISH_UCI
      UNCONFIGURED.storageKey -> STOCKFISH_UCI
      else -> STOCKFISH_UCI
    }
  }
}

enum class AnalysisLimitMode(val storageKey: String, val displayName: String) {
  TIME("time", "Time"),
  DEPTH("depth", "Depth");

  companion object {
    fun fromKey(key: String?): AnalysisLimitMode =
      entries.firstOrNull { it.storageKey == key } ?: TIME
  }
}

/**
 * Engine search settings sending `go depth D movetime T`.
 * The search stops at whichever comes first: depth D reached, or time T used.
 */
data class EngineSearchSettings(
  val timeSeconds: Float = DEFAULT_TIME_SECONDS,
  val targetDepth: Int = DEFAULT_DEPTH,
  val multiPv: Int = 1,
) {
  val depth: Int get() = targetDepth
  val isTimeControlEnabled: Boolean get() = true
  val isDepthControlEnabled: Boolean get() = true
  val areManualControlsEnabled: Boolean get() = true

  val moveTimeMillis: Long
    get() = (timeSeconds * 1000f).toLong().coerceIn(500L, 10000L)

  val uciGoCommand: String
    get() = "go depth $targetDepth movetime $moveTimeMillis"

  val displaySummary: String
    get() = "Depth $targetDepth • ${String.format(Locale.US, "%.1fs", timeSeconds)}"
}

enum class SearchLimitsPreset(
  val storageKey: String,
  val displayName: String,
  val targetDepth: Int,
  val moveTimeMillis: Long,
  val builtInSearchPly: Int,
) {
  FAST(
    storageKey = "fast_12_500",
    displayName = "Fast • Depth 12 (0.5s)",
    targetDepth = 12,
    moveTimeMillis = 500L,
    builtInSearchPly = 2,
  ),
  BALANCED(
    storageKey = "balanced_18_1500",
    displayName = "Balanced • Depth 18 (1.5s)",
    targetDepth = 18,
    moveTimeMillis = 1500L,
    builtInSearchPly = 3,
  ),
  THOROUGH(
    storageKey = "thorough_22_3000",
    displayName = "Thorough • Depth 22 (3.0s)",
    targetDepth = 22,
    moveTimeMillis = 3000L,
    builtInSearchPly = 4,
  );

  companion object {
    fun fromKey(key: String?): SearchLimitsPreset = when (key) {
      FAST.storageKey -> FAST
      BALANCED.storageKey -> BALANCED
      THOROUGH.storageKey -> THOROUGH
      else -> BALANCED
    }
  }
}

data class EngineAnalysisResult(
  val evaluation: EvaluationScore,
  val bestMove: ChessMove?,
  val bestMoveSan: String?,
  val principalVariationUci: List<String> = emptyList(),
  val principalVariationMoves: List<ChessMove> = emptyList(),
  val principalVariationSan: List<String> = emptyList(),
  val multiPvLines: List<PvLine> = emptyList(),
  val depthReached: Int = 0,
  val selectiveDepthReached: Int? = null,
  val nodesSearched: Long? = null,
  val nodesPerSecond: Long? = null,
  val wdl: WdlStats? = null,
  val engineName: String = "Stockfish 19",
  val isFallbackEngine: Boolean = false,
  val fallbackReason: String? = null,
  val fromCache: Boolean = false,
) {
  companion object {
    const val LIMITED_FALLBACK_WARNING = "Limited engine, results approximate"
  }
}

data class NativeLibraryFileInfo(
  val name: String,
  val sizeBytes: Long,
  val canExecute: Boolean,
)

data class ApkNativeEntryInfo(
  val apkPath: String,
  val entryName: String,
  val uncompressedSizeBytes: Long,
  val compressedSizeBytes: Long,
  val compressionMethod: String,
)

data class EnvironmentDiagnostics(
  val nativeLibraryDir: String,
  val nativeLibraryDirExists: Boolean,
  val nativeLibraryFiles: List<NativeLibraryFileInfo> = emptyList(),
  val applicationSourceDir: String,
  val applicationSourceDirSizeMb: Double,
  val splitSourceDirs: List<String> = emptyList(),
  val appFlags: Int,
  val extractNativeLibsActive: Boolean,
  val primaryCpuAbi: String,
  val secondaryCpuAbi: String,
  val apkLibEntries: List<ApkNativeEntryInfo> = emptyList(),
  val supportedAbis: List<String> = emptyList(),
  val supported32BitAbis: List<String> = emptyList(),
  val supported64BitAbis: List<String> = emptyList(),
  val androidVersionRelease: String = "",
  val androidSdkInt: Int = 0,
  val deviceModel: String = "",
  val deviceHardware: String = "",
  val freeStorageBytes: Long = 0L,
  val totalStorageBytes: Long = 0L,
)

data class EngineSelfTestResult(
  val success: Boolean,
  val isNativeStockfish: Boolean,
  val engineName: String,
  val bestMoveUci: String?,
  val bestMoveSan: String?,
  val evaluation: EvaluationScore,
  val depthReached: Int,
  val selectiveDepthReached: Int? = null,
  val nodesSearched: Long? = null,
  val nodesPerSecond: Long? = null,
  val wdl: WdlStats? = null,
  val configuredThreads: Int = 1,
  val configuredHashMb: Int = 64,
  val reportedOptionsCount: Int = 0,
  val statusSummary: String,
  val fallbackReason: String? = null,
  val triedBinaryPath: String = "",
  val binaryExists: Boolean = false,
  val binarySizeBytes: Long = 0L,
  val binaryCanExecute: Boolean = false,
  val cpuAbis: String = "",
  val androidVersion: String = "",
  val exceptionInfo: String? = null,
  val processExitCode: Int? = null,
  val stderrOutput: String? = null,
  val environmentDiagnostics: EnvironmentDiagnostics? = null,
  val nativeLibraryDirPath: String = "",
  val libStockfishUsed: String = "",
  val brainFilePath: String = "",
  val brainFileSizeBytes: Long = 0L,
  val isNnueEnabled: Boolean = true,
  val nnueStatusText: String = "Enabled",
  val isLiteEngine: Boolean = false,
  val webViewPackageAndVersion: String = "N/A",
  val totalRamMb: Long = 0L,
  val availableRamMb: Long = 0L,
  val appMaxHeapMb: Long = 0L,
  val startupSetOptionsSent: List<String> = emptyList(),
  val recentApplicationExitInfos: List<String> = emptyList(),
) {
  fun buildDiagnosticReport(): String = buildString {
    appendLine("=== Engine Self-Test Diagnostic Info ===")
    appendLine("Status: $statusSummary")
    appendLine("Engine Name / Version: $engineName (type=${if (isNativeStockfish) "native" else if (isLiteEngine) "web_lite" else "fallback"})")
    if (isNativeStockfish) {
      appendLine("NNUE Enabled: ${if (isNnueEnabled) "Enabled ($nnueStatusText)" else "Disabled"}")
      appendLine("nativeLibraryDir Path: ${nativeLibraryDirPath.ifBlank { "N/A" }}")
      appendLine("libstockfish.so Used: ${libStockfishUsed.ifBlank { "N/A" }}")
      appendLine("Brain File Path: ${brainFilePath.ifBlank { "N/A" }}")
      appendLine("Brain File Size: $brainFileSizeBytes bytes")
    } else if (isLiteEngine) {
      appendLine("Web Engine: Stockfish 19 Lite (WASM, single-threaded)")
      appendLine("WebView Package & Version: $webViewPackageAndVersion")
    }
    appendLine("Device CPU ABIs (Build.SUPPORTED_ABIS): ${cpuAbis.ifBlank { "unknown" }}")
    appendLine("Search Command: go depth 12 (startpos)")
    appendLine("Best Move (depth 12): ${bestMoveUci ?: "—"}${bestMoveSan?.let { " ($it)" } ?: ""}")
    appendLine("Score (White): ${evaluation.formattedDisplay()}")
    if (wdl != null) {
      appendLine("WDL (White): ${wdl.formattedSummary()}")
    }
    appendLine("Depth: $depthReached${selectiveDepthReached?.let { "/$it" } ?: ""} ply")
    appendLine("Nodes: ${nodesSearched ?: "—"} | NPS: ${nodesPerSecond ?: 0} nps")
    if (isNativeStockfish) {
      appendLine("Tried Binary Path: ${triedBinaryPath.ifBlank { "N/A" }}")
      appendLine("Binary Exists: $binaryExists (size=$binarySizeBytes bytes)")
      appendLine("Binary Executable (canExecute): $binaryCanExecute")
    }
    appendLine("Android Version: ${androidVersion.ifBlank { "unknown" }}")
    appendLine("WebView Package: ${webViewPackageAndVersion.ifBlank { "N/A" }}")
    appendLine("Total RAM: ${totalRamMb} MB | Available RAM: ${availableRamMb} MB")
    appendLine("App Max Heap: ${appMaxHeapMb} MB")
    appendLine("Startup setoption lines sent (${startupSetOptionsSent.size}):")
    if (startupSetOptionsSent.isEmpty()) {
      appendLine("  <none>")
    } else {
      for (opt in startupSetOptionsSent) {
        appendLine("  - $opt")
      }
    }
    appendLine("Exception: ${exceptionInfo ?: "None"}")
    appendLine("Exit Code: ${processExitCode?.toString() ?: "N/A (running or not started)"}")
    appendLine("Stderr / Output: ${stderrOutput?.ifBlank { "None" } ?: "None"}")

    if (recentApplicationExitInfos.isNotEmpty()) {
      appendLine()
      appendLine("--- Recent ApplicationExitInfo Entries (${recentApplicationExitInfos.size}) ---")
      for (info in recentApplicationExitInfos) {
        appendLine("  $info")
      }
    }

    val d = environmentDiagnostics
    if (d != null) {
      appendLine()
      appendLine("--- Native Library Directory Info ---")
      appendLine("nativeLibraryDir: ${d.nativeLibraryDir} (exists=${d.nativeLibraryDirExists})")
      if (d.nativeLibraryFiles.isEmpty()) {
        appendLine("nativeLibraryDir contents: <EMPTY>")
      } else {
        appendLine("nativeLibraryDir contents (${d.nativeLibraryFiles.size} files):")
        for (f in d.nativeLibraryFiles) {
          appendLine("  - ${f.name} (size=${f.sizeBytes} B, executable=${f.canExecute})")
        }
      }

      appendLine()
      appendLine("--- Application & Packaging Info ---")
      appendLine("sourceDir: ${d.applicationSourceDir} (${String.format(java.util.Locale.US, "%.1f", d.applicationSourceDirSizeMb)} MB)")
      appendLine("splitSourceDirs: ${if (d.splitSourceDirs.isEmpty()) "<none>" else d.splitSourceDirs.joinToString()}")
      appendLine("ApplicationInfo flags: 0x${Integer.toHexString(d.appFlags)} (FLAG_EXTRACT_NATIVE_LIBS active=${d.extractNativeLibsActive})")
      appendLine("primaryCpuAbi: ${d.primaryCpuAbi} | secondaryCpuAbi: ${d.secondaryCpuAbi}")

      appendLine()
      appendLine("--- Installed APK lib/ Entries (${d.apkLibEntries.size} found) ---")
      if (d.apkLibEntries.isEmpty()) {
        appendLine("  <NO lib/ entries found in installed APK!>")
      } else {
        for (entry in d.apkLibEntries) {
          appendLine("  - [${entry.apkPath}] ${entry.entryName} (uncompressed=${entry.uncompressedSizeBytes} B, compressed=${entry.compressedSizeBytes} B, method=${entry.compressionMethod})")
        }
      }

      appendLine()
      appendLine("--- System & Hardware Environment ---")
      appendLine("Build.SUPPORTED_ABIS: ${d.supportedAbis.joinToString()}")
      appendLine("Build.SUPPORTED_64_BIT_ABIS: ${d.supported64BitAbis.joinToString().ifBlank { "<none>" }}")
      appendLine("Build.SUPPORTED_32_BIT_ABIS: ${d.supported32BitAbis.joinToString().ifBlank { "<none>" }}")
      appendLine("Device: ${d.deviceModel} (hardware=${d.deviceHardware})")
      appendLine("OS: Android ${d.androidVersionRelease} (API ${d.androidSdkInt})")
      val freeMb = d.freeStorageBytes / (1024L * 1024L)
      val totalMb = d.totalStorageBytes / (1024L * 1024L)
      appendLine("Storage: free=${freeMb} MB / total=${totalMb} MB")
    }

    appendLine()
    appendLine("--- Game Review Diagnostics ---")
    appendLine(GameReviewEngine.lastReviewLogLine ?: "Review Log: total=0, forced_skipped=0, total_seconds=0.00s, avg_seconds_per_pos=0.000s, threads=0")
  }.trimEnd()
}

sealed interface EngineStatus {
  data object Unconfigured : EngineStatus

  data class Preparing(
    val message: String = StockfishBrainManager.PREPARING_MESSAGE,
  ) : EngineStatus

  data class Ready(
    val engineName: String,
    val statusLabel: String = "$engineName ready",
    val isFallback: Boolean = false,
    val fallbackReason: String? = null,
    val threads: Int = 1,
    val hashMb: Int = 64,
  ) : EngineStatus

  data class Searching(
    val engineName: String,
    val currentDepth: Int,
    val isFallback: Boolean = false,
  ) : EngineStatus

  data class Failed(val reason: String) : EngineStatus
}
