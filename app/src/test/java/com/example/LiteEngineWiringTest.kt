package com.example

import com.example.domain.chess.ChessPosition
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EngineStatus
import com.example.domain.engine.EngineTypeOption
import com.example.domain.engine.LocalChessEngine
import com.example.domain.engine.UciProcess
import com.example.domain.engine.UciProcessLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class LiteEngineWiringTest {

  @Test
  fun `lite engine startup sends ONLY supported options, clamps Hash to max 16, never sends Threads or EvalFile`() = runBlocking {
    val receivedCommands = mutableListOf<String>()

    val fakeLiteProcess = FakeLiteUciProcess(
      commandsLog = receivedCommands,
      optionsToAdvertise = listOf(
        "option name Hash type spin default 16 min 1 max 128",
        "option name MultiPV type spin default 1 min 1 max 500",
        "option name UCI_ShowWDL type check default false",
        "option name Threads type spin default 1 min 1 max 1", // Lite engine might list it, but session must NEVER send it
      ),
    )

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native launcher should not be used when Lite engine selected") },
      ioDispatcher = Dispatchers.Unconfined,
      liteProcessLauncher = { fakeLiteProcess },
    )

    val position = ChessPosition.standardStartingPosition()
    val settings = EngineSearchSettings(
      targetDepth = 10,
      multiPv = 2,
    )

    val result = engine.analyzePosition(
      position = position,
      engineType = EngineTypeOption.STOCKFISH_LITE,
      settings = settings,
      useCache = false,
    )

    assertTrue("Search succeeded on Lite engine", result.isSuccess)
    val analysis = result.getOrThrow()
    assertEquals("Stockfish 19 Lite", analysis.engineName)
    assertFalse("Lite engine must never be flagged as fallback", analysis.isFallbackEngine)

    // Verify option rules:
    // 1. NEVER send Threads to Lite engine
    assertFalse(
      "Must NEVER send Threads option to Lite engine",
      receivedCommands.any { it.contains("name Threads", ignoreCase = true) }
    )

    // 2. NEVER send EvalFile to Lite engine
    assertFalse(
      "Must NEVER send EvalFile option to Lite engine",
      receivedCommands.any { it.contains("name EvalFile", ignoreCase = true) }
    )

    // 3. Hash must be sent and clamped to <= 16
    val hashCmd = receivedCommands.firstOrNull { it.contains("name Hash", ignoreCase = true) }
    assertNotNull("Hash option should be sent when advertised", hashCmd)
    val hashValue = hashCmd!!.substringAfter("value ").toInt()
    assertTrue("Hash must be clamped to <= 16 (was $hashValue)", hashValue <= 16)

    // 4. MultiPV sent within supported range
    val mpvCmd = receivedCommands.firstOrNull { it.contains("name MultiPV", ignoreCase = true) }
    assertNotNull("MultiPV option should be sent when advertised", mpvCmd)
    val mpvValue = mpvCmd!!.substringAfter("value ").toInt()
    assertEquals("MultiPV should match requested 2", 2, mpvValue)

    // 5. UCI_ShowWDL sent if listed
    assertTrue(
      "UCI_ShowWDL should be sent when advertised",
      receivedCommands.any { it.contains("name UCI_ShowWDL", ignoreCase = true) }
    )
  }

  @Test
  fun `lite engine failure does NOT fall back to native or limited engine and reports clear error`() = runBlocking {
    var reportedStatus: EngineStatus? = null

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native engine must NOT be called on Lite engine failure") },
      ioDispatcher = Dispatchers.Unconfined,
      liteProcessLauncher = {
        throw IOException("WASM compilation failed")
      },
    )

    engine.onStatusChanged = { reportedStatus = it }

    val position = ChessPosition.standardStartingPosition()
    val res = engine.analyzePosition(
      position = position,
      engineType = EngineTypeOption.STOCKFISH_LITE,
      useCache = false,
    )

    assertTrue("Analysis should fail when Lite engine cannot start", res.isFailure)
    val errMessage = res.exceptionOrNull()?.message.orEmpty()
    assertTrue(
      "Error must state Stockfish 19 Lite could not start with clear reason: $errMessage",
      errMessage.contains("Stockfish 19 Lite could not start")
    )

    assertTrue("Status must be Failed", reportedStatus is EngineStatus.Failed)
    val failedReason = (reportedStatus as EngineStatus.Failed).reason
    assertTrue("Failed status must contain reason", failedReason.contains("Stockfish 19 Lite could not start"))
  }

  @Test
  fun `onRenderProcessGone fatal failure marks engine failed and retry restarts successfully`() = runBlocking {
    var fatalErrorReceived: String? = null
    var reportedStatus: EngineStatus? = null
    var launchCount = 0

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native launcher not used") },
      ioDispatcher = Dispatchers.Unconfined,
      liteProcessLauncher = {
        launchCount++
        FakeLiteUciProcess(
          commandsLog = mutableListOf(),
          optionsToAdvertise = listOf("option name Hash type spin default 16 min 1 max 128"),
        )
      },
    )

    engine.onStatusChanged = { reportedStatus = it }

    // 1. Initial successful start
    val startRes = engine.analyzePosition(
      position = ChessPosition.standardStartingPosition(),
      engineType = EngineTypeOption.STOCKFISH_LITE,
      useCache = false,
    )
    assertTrue("Initial launch succeeded", startRes.isSuccess)
    assertEquals(1, launchCount)

    // 2. Simulate render process gone fatal crash
    engine.handleLiteProcessFatalError("WebView process stopped (crash or out of memory)")
    assertTrue("Status is Failed after renderer crash", reportedStatus is EngineStatus.Failed)
    assertTrue(
      "Failure message mentions renderer crash",
      (reportedStatus as EngineStatus.Failed).reason.contains("WebView process stopped")
    )

    // 3. Retry allows clean recovery and re-launches engine
    engine.retryEngine(EngineTypeOption.STOCKFISH_LITE)
    val retryRes = engine.analyzePosition(
      position = ChessPosition.standardStartingPosition(),
      engineType = EngineTypeOption.STOCKFISH_LITE,
      useCache = false,
    )
    assertTrue("Analysis succeeds after retry", retryRes.isSuccess)
    assertEquals("Should have re-launched after retry", 2, launchCount)
  }

  @Test
  fun `cache separation by engine key prevents native and lite results from mixing`() = runBlocking {
    val nativeCommands = mutableListOf<String>()
    val liteCommands = mutableListOf<String>()

    val fakeNative = FakeLiteUciProcess(
      commandsLog = nativeCommands,
      engineName = "Stockfish 19 Native",
      optionsToAdvertise = emptyList(),
    )
    val fakeLite = FakeLiteUciProcess(
      commandsLog = liteCommands,
      engineName = "Stockfish 19 Lite",
      optionsToAdvertise = emptyList(),
    )

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { fakeNative },
      ioDispatcher = Dispatchers.Unconfined,
      liteProcessLauncher = { fakeLite },
    )

    val pos = ChessPosition.standardStartingPosition()

    // 1. Search with Native Engine
    val nativeRes = engine.analyzePosition(
      position = pos,
      engineType = EngineTypeOption.STOCKFISH_UCI,
      useCache = true,
    ).getOrThrow()
    assertEquals("Stockfish 19 Native", nativeRes.engineName)

    // 2. Search same position with Lite Engine - must NOT return cached native result!
    val liteRes = engine.analyzePosition(
      position = pos,
      engineType = EngineTypeOption.STOCKFISH_LITE,
      useCache = true,
    ).getOrThrow()
    assertEquals("Stockfish 19 Lite", liteRes.engineName)
    assertNotEquals("Native and Lite results must have different engine names", nativeRes.engineName, liteRes.engineName)

    // 3. Inspect cached items
    val cachedNative = engine.getCachedAnalysis(pos.toFen(), EngineTypeOption.STOCKFISH_UCI)
    val cachedLite = engine.getCachedAnalysis(pos.toFen(), EngineTypeOption.STOCKFISH_LITE)
    assertNotNull("Native cache entry exists", cachedNative)
    assertNotNull("Lite cache entry exists", cachedLite)
    assertEquals("Stockfish 19 Native", cachedNative!!.engineName)
    assertEquals("Stockfish 19 Lite", cachedLite!!.engineName)
  }

  @Test
  fun `retry - automatically retries up to 3 times on initial launch failure and succeeds on subsequent try`() = runBlocking {
    var attemptCounter = 0
    val commandsLog = mutableListOf<String>()

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native launcher not used") },
      ioDispatcher = Dispatchers.Unconfined,
      liteProcessLauncher = {
        attemptCounter++
        if (attemptCounter < 3) {
          // Fail attempts 1 and 2
          throw IOException("Simulated temporary WASM compile failure attempt $attemptCounter")
        }
        FakeLiteUciProcess(commandsLog = commandsLog)
      },
    )

    val pos = ChessPosition.standardStartingPosition()
    val res = engine.analyzePosition(
      position = pos,
      engineType = EngineTypeOption.STOCKFISH_LITE,
      useCache = false,
    )

    assertTrue("Search should succeed after automatic retry", res.isSuccess)
    assertEquals("Expected exactly 3 launch attempts before success", 3, attemptCounter)
    assertEquals("Stockfish 19 Lite", res.getOrThrow().engineName)
  }

  @Test
  fun `no double start - concurrent starts are serialized by lock without duplicate process launches`() = runBlocking {
    var launchCount = 0
    val commandsLog = mutableListOf<String>()

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native launcher not used") },
      ioDispatcher = Dispatchers.Default,
      liteProcessLauncher = {
        launchCount++
        FakeLiteUciProcess(commandsLog = commandsLog)
      },
    )

    val pos = ChessPosition.standardStartingPosition()

    // Launch two parallel searches concurrently
    val job1 = async {
      engine.analyzePosition(pos, EngineTypeOption.STOCKFISH_LITE, useCache = false)
    }
    val job2 = async {
      engine.analyzePosition(pos, EngineTypeOption.STOCKFISH_LITE, useCache = false)
    }

    val res1 = job1.await()
    val res2 = job2.await()

    assertTrue("Job 1 succeeded", res1.isSuccess)
    assertTrue("Job 2 succeeded", res2.isSuccess)
    assertEquals("Only 1 process should be launched and warmed up, no double start", 1, launchCount)
  }

  @Test
  fun `cleanup on switch - switching from native to lite and back fully destroys previous processes`() = runBlocking {
    var nativeDestroyCount = 0
    var liteDestroyCount = 0

    fun createFakeNative() = object : FakeLiteUciProcess(mutableListOf(), "Stockfish 19 Native") {
      override fun destroy() {
        nativeDestroyCount++
        super.destroy()
      }
    }

    fun createFakeLite() = object : FakeLiteUciProcess(mutableListOf(), "Stockfish 19 Lite") {
      override fun destroy() {
        liteDestroyCount++
        super.destroy()
      }
    }

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { createFakeNative() },
      ioDispatcher = Dispatchers.Unconfined,
      liteProcessLauncher = { createFakeLite() },
    )

    val pos = ChessPosition.standardStartingPosition()

    // 1. Start with Native
    engine.analyzePosition(pos, EngineTypeOption.STOCKFISH_UCI, useCache = false).getOrThrow()
    assertEquals(0, nativeDestroyCount)
    assertEquals(0, liteDestroyCount)

    // 2. Switch to Lite: native process must be cleanly destroyed
    engine.analyzePosition(pos, EngineTypeOption.STOCKFISH_LITE, useCache = false).getOrThrow()
    assertTrue("Native process must be destroyed on switch to Lite", nativeDestroyCount >= 1)
    assertEquals(0, liteDestroyCount)

    // 3. Switch back to Native: lite process must be cleanly destroyed
    engine.analyzePosition(pos, EngineTypeOption.STOCKFISH_UCI, useCache = false).getOrThrow()
    assertTrue("Lite process must be destroyed on switch back to Native", liteDestroyCount >= 1)
  }

  @Test
  fun `timeout - startup timeout properly fails when engine hangs before uciok`() = runBlocking {
    var destroyCount = 0
    val hangingProcess = object : UciProcess {
      @Volatile
      private var alive = true
      override val isAlive: Boolean get() = alive

      override fun sendCommand(command: String) {
        // Ignore commands and never send uciok
      }

      override fun readLine(): String? {
        if (!alive) return null
        try {
          Thread.sleep(20)
        } catch (_: InterruptedException) {
          alive = false
          return null
        }
        return "info string waiting"
      }

      override fun destroy() {
        destroyCount++
        alive = false
      }
    }

    var reportedStatus: EngineStatus? = null

    // Use a short test timeout (100ms) to verify timeout handling quickly and deterministically
    val engine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native launcher not used") },
      ioDispatcher = Dispatchers.Default,
      liteProcessLauncher = { hangingProcess },
      liteHandshakeTimeoutMs = 100L,
    )
    engine.onStatusChanged = { reportedStatus = it }

    val pos = ChessPosition.standardStartingPosition()
    val res = engine.analyzePosition(pos, EngineTypeOption.STOCKFISH_LITE, useCache = false)

    assertTrue("Analysis must fail on timeout", res.isFailure)
    val err = res.exceptionOrNull()?.message.orEmpty()
    assertTrue("Error should mention Stockfish 19 Lite: $err", err.contains("Stockfish 19 Lite"))
    assertTrue("Status should be Failed: $reportedStatus", reportedStatus is EngineStatus.Failed)
    assertTrue("Hanging process should be destroyed", destroyCount >= 1)
  }
}

private open class FakeLiteUciProcess(
  private val commandsLog: MutableList<String>,
  private val engineName: String = "Stockfish 19 Lite",
  private val optionsToAdvertise: List<String> = emptyList(),
) : UciProcess {
  private val outputQueue = LinkedBlockingQueue<String>()
  @Volatile
  private var alive = true

  override val isAlive: Boolean
    get() = alive

  override fun sendCommand(command: String) {
    if (!alive) throw IOException("Process not alive")
    synchronized(commandsLog) {
      commandsLog.add(command)
    }
    when {
      command == "uci" -> {
        outputQueue.put("id name $engineName")
        outputQueue.put("id author the developers")
        for (opt in optionsToAdvertise) {
          outputQueue.put(opt)
        }
        outputQueue.put("uciok")
      }
      command == "isready" -> {
        outputQueue.put("readyok")
      }
      command.startsWith("go") -> {
        outputQueue.put("info depth 10 seldepth 12 score cp 20 nodes 50000 nps 100000 pv e2e4")
        outputQueue.put("bestmove e2e4")
      }
      command == "stop" -> {
        outputQueue.put("bestmove e2e4")
      }
      command == "quit" -> {
        alive = false
        outputQueue.put("__EOF__")
      }
    }
  }

  override fun readLine(): String? {
    if (!alive && outputQueue.isEmpty()) return null
    val line = outputQueue.poll(2, TimeUnit.SECONDS) ?: return null
    if (line == "__EOF__") {
      alive = false
      return null
    }
    return line
  }

  override fun destroy() {
    alive = false
    outputQueue.offer("__EOF__")
  }
}
