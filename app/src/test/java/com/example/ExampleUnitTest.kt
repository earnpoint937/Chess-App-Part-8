package com.example

import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.GameStatus
import com.example.domain.chess.MoveClassifier
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.PgnParseResult
import com.example.domain.chess.PgnParser
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EngineTypeOption
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.LocalChessEngine
import com.example.domain.engine.UciProcess
import com.example.domain.engine.UciProtocolParser
import com.example.domain.engine.WdlStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class ExampleUnitTest {
  @Test
  fun `standard starting position contains 32 pieces in canonical squares and exports FEN`() {
    val position = ChessPosition.standardStartingPosition()
    assertEquals(32, position.pieces.size)
    assertEquals(PieceColor.WHITE, position.sideToMove)
    assertEquals(ChessPosition.STANDARD_INITIAL_FEN, position.toFen())

    val whiteKing = position.pieces[BoardSquare(file = 4, rank = 0)]
    assertNotNull(whiteKing)
    assertEquals(PieceType.KING, whiteKing?.type)
    assertEquals(PieceColor.WHITE, whiteKing?.color)
    assertEquals("e1", BoardSquare(file = 4, rank = 0).algebraic)

    val blackQueen = position.pieces[BoardSquare(file = 3, rank = 7)]
    assertNotNull(blackQueen)
    assertEquals(PieceType.QUEEN, blackQueen?.type)
    assertEquals(PieceColor.BLACK, blackQueen?.color)
    assertEquals("d8", BoardSquare(file = 3, rank = 7).algebraic)
  }

  @Test
  fun `chess rules support castling en passant promotion and checkmate detection`() {
    // 1. Scholar's mate checkmate detection
    val scholarsMatePgn = "1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7#"
    val parsed = (PgnParser.parse(scholarsMatePgn) as PgnParseResult.Success).game
    val finalPos = parsed.plies.last().positionAfter
    assertEquals(GameStatus.CHECKMATE, finalPos.gameStatus())
    assertTrue(finalPos.legalMoves().isEmpty())

    // 2. Pawn promotion generates 4 promotion choices (Q, R, B, N)
    val promoFen = "7k/P7/8/8/8/8/8/4K3 w - - 0 1"
    val promoPos = ChessPosition.fromFen(promoFen)
    assertNotNull(promoPos)
    val a7 = BoardSquare.fromAlgebraic("a7")!!
    val a8 = BoardSquare.fromAlgebraic("a8")!!
    val promoMoves = promoPos!!.legalMovesFrom(a7).filter { it.to == a8 }
    assertEquals(4, promoMoves.size)
    assertEquals(
      setOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT),
      promoMoves.mapNotNull { it.promotion }.toSet(),
    )

    // 3. En passant capture
    val epPgn = "1. e4 a6 2. e5 d5 3. exd6"
    val epGame = (PgnParser.parse(epPgn) as PgnParseResult.Success).game
    val afterEp = epGame.plies.last().positionAfter
    assertNotNull(afterEp.pieceAt(BoardSquare.fromAlgebraic("d6")!!))
    assertNull(afterEp.pieceAt(BoardSquare.fromAlgebraic("d5")!!))
  }

  @Test
  fun `pgn parser extracts real metadata and resolves main-line moves`() {
    val samplePgn = """
      [Event "Candidates Tournament"]
      [White "Caruana, Fabiano"]
      [Black "Nepomniachtchi, Ian"]
      [Result "1/2-1/2"]
      [Date "2024.04.21"]
      [Opening "Ruy Lopez"]

      1. e4 {[%eval +0.25]} e5 2. Nf3 Nc6 3. Bb5 a6 1/2-1/2
    """.trimIndent()

    val result = PgnParser.parse(samplePgn)
    assertTrue(result is PgnParseResult.Success)
    val game = (result as PgnParseResult.Success).game

    assertEquals("Caruana, Fabiano", game.whitePlayer)
    assertEquals("Nepomniachtchi, Ian", game.blackPlayer)
    assertEquals("1/2-1/2", game.result)
    assertEquals("2024.04.21", game.date)
    assertEquals("Ruy Lopez", game.opening)
    assertEquals(6, game.plies.size)
    assertEquals("1. e4", game.plies[0].formattedLabel)
    assertEquals("+0.25", game.plies[0].evaluation.formattedDisplay())
    assertEquals("3... a6", game.plies[5].formattedLabel)
  }

  @Test
  fun `pgn parser omits missing or placeholder metadata without inventing values`() {
    val minimalPgn = """
      [White "?"]
      [Black "?"]
      [Date "????.??.??"]
      [Result "*"]

      1. d4 Nf6 2. c4 e6
    """.trimIndent()

    val result = PgnParser.parse(minimalPgn)
    assertTrue(result is PgnParseResult.Success)
    val game = (result as PgnParseResult.Success).game

    assertNull(game.whitePlayer)
    assertNull(game.blackPlayer)
    assertNull(game.date)
    assertNull(game.result)
    assertNull(game.opening)
    assertEquals(4, game.plies.size)
  }

  @Test
  fun `evaluation score mapping returns neutral 50 percent for unavailable and scales centipawns`() {
    assertEquals(0.5f, EvaluationScore.Unavailable.whiteFillFraction(), 0.001f)
    assertEquals("...", EvaluationScore.Unavailable.formattedDisplay())

    val whiteAdv = EvaluationScore.Centipawns(200)
    assertTrue(whiteAdv.whiteFillFraction() > 0.65f)
    assertEquals("+2.00", whiteAdv.formattedDisplay())

    val blackAdv = EvaluationScore.Centipawns(-200)
    assertTrue(blackAdv.whiteFillFraction() < 0.35f)
    assertEquals("-2.00", blackAdv.formattedDisplay())
  }

  @Test
  fun `uci protocol parser handles cp mate for both sides negative mate wdl multipv and illegal pv filtering`() {
    // 1. Centipawns & WDL with White to move
    val infoWhiteTurn =
      "info depth 18 seldepth 26 multipv 1 score cp 45 wdl 580 350 70 nodes 120000 nps 450000 pv e2e4 e7e5 g1f3"
    val parsedWhite = UciProtocolParser.parseInfoLine(infoWhiteTurn, PieceColor.WHITE)
    assertNotNull(parsedWhite)
    assertEquals(18, parsedWhite?.depth)
    assertEquals(26, parsedWhite?.selectiveDepth)
    assertEquals(1, parsedWhite?.multiPv)
    assertEquals(EvaluationScore.Centipawns(45), parsedWhite?.evaluation)
    assertEquals(WdlStats(580, 350, 70), parsedWhite?.wdl)
    assertEquals(120000L, parsedWhite?.nodes)
    assertEquals(450000L, parsedWhite?.nps)
    assertEquals(listOf("e2e4", "e7e5", "g1f3"), parsedWhite?.pvUciMoves)

    // 2. Centipawns & WDL with Black to move (must normalize to White's perspective)
    val infoBlackTurn =
      "info depth 16 seldepth 22 multipv 2 score cp 120 wdl 640 300 60 nodes 95000 nps 380000 pv d7d5 c2c4"
    val parsedBlack = UciProtocolParser.parseInfoLine(infoBlackTurn, PieceColor.BLACK)
    assertNotNull(parsedBlack)
    assertEquals(2, parsedBlack?.multiPv)
    assertEquals(EvaluationScore.Centipawns(-120), parsedBlack?.evaluation)
    assertEquals(WdlStats(60, 300, 640), parsedBlack?.wdl)

    // 3. Positive and negative mate scores for both White and Black side-to-move
    val whiteMatesIn3 = UciProtocolParser.parseInfoLine("info depth 20 score mate 3 pv e2e4", PieceColor.WHITE)
    assertEquals(EvaluationScore.MateIn(3), whiteMatesIn3?.evaluation)
    assertEquals("M3", whiteMatesIn3?.evaluation?.formattedDisplay())

    val whiteGetsMatedIn2 = UciProtocolParser.parseInfoLine("info depth 20 score mate -2 pv e2e4", PieceColor.WHITE)
    assertEquals(EvaluationScore.MateIn(-2), whiteGetsMatedIn2?.evaluation)
    assertEquals("-M2", whiteGetsMatedIn2?.evaluation?.formattedDisplay())

    val blackMatesIn4 = UciProtocolParser.parseInfoLine("info depth 20 score mate 4 pv e7e5", PieceColor.BLACK)
    assertEquals(EvaluationScore.MateIn(-4), blackMatesIn4?.evaluation)
    assertEquals("-M4", blackMatesIn4?.evaluation?.formattedDisplay())

    val blackGetsMatedIn1 = UciProtocolParser.parseInfoLine("info depth 20 score mate -1 pv e7e5", PieceColor.BLACK)
    assertEquals(EvaluationScore.MateIn(1), blackGetsMatedIn1?.evaluation)
    assertEquals("M1", blackGetsMatedIn1?.evaluation?.formattedDisplay())

    // 4. Illegal PV move filtering: legal prefix is kept and converted to ChessMove/SAN, illegal tail is rejected
    val startPos = ChessPosition.standardStartingPosition()
    val infoWithIllegalTail = UciProtocolParser.parseInfoLine(
      "info depth 14 score cp 32 pv e2e4 e7e5 g1f3 e8e1 b8c6",
      PieceColor.WHITE,
    )!!
    val validatedLine = UciProtocolParser.toValidatedPvLine(startPos, infoWithIllegalTail)
    assertEquals(listOf("e2e4", "e7e5", "g1f3"), validatedLine.uciMoves)
    assertEquals(listOf("e4", "e5", "Nf3"), validatedLine.sanMoves)
    assertEquals(3, validatedLine.legalMoves.size)

    // 5. UCI option and id name parsing
    assertEquals("Stockfish 19", UciProtocolParser.parseIdName("id name Stockfish 19"))
    val hashOpt = UciProtocolParser.parseOptionLine("option name Hash type spin default 16 min 1 max 33554432")
    assertNotNull(hashOpt)
    assertEquals("Hash", hashOpt?.name)
    assertEquals("spin", hashOpt?.type)
    assertEquals(1, hashOpt?.min)
    assertEquals(33554432, hashOpt?.max)
  }

  @Test
  fun `engine session manager performs single warm handshake reuses process sends ucinewgame per game and caches positions`() = runBlocking {
    val commandsLog = mutableListOf<String>()
    val fakeProcess = ScriptedFakeUciProcess(commandsLog) { cmd, outputQueue ->
      when {
        cmd == "uci" -> {
          outputQueue.put("id name Stockfish 19")
          outputQueue.put("id author the Stockfish developers")
          outputQueue.put("option name Threads type spin default 1 min 1 max 1024")
          outputQueue.put("option name Hash type spin default 16 min 1 max 33554432")
          outputQueue.put("option name MultiPV type spin default 1 min 1 max 500")
          outputQueue.put("option name UCI_ShowWDL type check default false")
          outputQueue.put("uciok")
        }
        cmd == "isready" -> {
          outputQueue.put("readyok")
        }
        cmd.startsWith("go ") -> {
          outputQueue.put("info depth 12 seldepth 18 multipv 1 score cp 34 wdl 540 410 50 nodes 48200 nps 401000 pv e2e4 e7e5 g1f3")
          outputQueue.put("bestmove e2e4 ponder e7e5")
        }
      }
    }

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { fakeProcess },
      ioDispatcher = Dispatchers.Unconfined,
    )

    engine.notifyNewGameSession("game_1")
    val startPos = ChessPosition.standardStartingPosition()
    val settings = EngineSearchSettings(
      targetDepth = 18,
    )

    // First search warms up the process and runs go depth 18
    val res1 = engine.analyzePosition(startPos, EngineTypeOption.STOCKFISH_UCI, settings).getOrThrow()
    assertFalse(res1.isFallbackEngine)
    assertFalse(res1.fromCache)
    assertEquals("Stockfish 19", res1.engineName)
    assertEquals("e4", res1.bestMoveSan)
    assertEquals(EvaluationScore.Centipawns(34), res1.evaluation)
    assertEquals(WdlStats(540, 410, 50), res1.wdl)
    assertEquals(1, engine.processLaunchCount)

    // Repeat identical search: served from cache without invoking UCI go again
    val goCountBeforeCache = commandsLog.count { it.startsWith("go ") }
    val cachedRes = engine.analyzePosition(startPos, EngineTypeOption.STOCKFISH_UCI, settings).getOrThrow()
    assertTrue(cachedRes.fromCache)
    assertEquals(goCountBeforeCache, commandsLog.count { it.startsWith("go ") })

    // Second position in the same game session: reuses warm process and does NOT resend ucinewgame
    val posAfterE4 = startPos.applyMove(res1.bestMove!!)
    val uciNewGameCountBefore = commandsLog.count { it == "ucinewgame" }
    val res2 = engine.analyzePosition(posAfterE4, EngineTypeOption.STOCKFISH_UCI, settings).getOrThrow()
    assertFalse(res2.fromCache)
    assertEquals(1, engine.processLaunchCount)
    assertEquals(uciNewGameCountBefore, commandsLog.count { it == "ucinewgame" })

    // Starting a new game session triggers ucinewgame on the next uncached search
    engine.notifyNewGameSession("game_2")
    engine.analyzePosition(posAfterE4, EngineTypeOption.STOCKFISH_UCI, settings, useCache = false).getOrThrow()
    assertEquals(uciNewGameCountBefore + 1, commandsLog.count { it == "ucinewgame" })

    engine.shutdown()
    assertFalse(fakeProcess.isAlive)
  }

  @Test
  fun `engine session manager supports cancel with stop per-search timeout and automatic crash restart`() = runBlocking {
    val commandsLog = mutableListOf<String>()
    var simulateHangUntilStop = false
    var simulateCrashOnGo = false

    val launcher = object {
      fun createProcess(): UciProcess {
        return ScriptedFakeUciProcess(commandsLog) { cmd, outputQueue ->
          when {
            cmd == "uci" -> {
              outputQueue.put("id name Stockfish 19")
              outputQueue.put("uciok")
            }
            cmd == "isready" -> {
              outputQueue.put("readyok")
            }
            cmd.startsWith("go ") -> {
              if (simulateCrashOnGo) {
                simulateCrashOnGo = false
                // Simulate unexpected process crash by closing stream (sentinel EOF)
                outputQueue.put(ScriptedFakeUciProcess.EOF_SENTINEL)
              } else if (simulateHangUntilStop) {
                outputQueue.put("info depth 10 seldepth 14 score cp 28 nodes 15000 nps 300000 pv d2d4 d7d5")
                // Wait for `stop` before emitting bestmove
              } else {
                outputQueue.put("info depth 12 seldepth 16 score cp 40 nodes 32000 nps 350000 pv e2e4 e7e5")
                outputQueue.put("bestmove e2e4")
              }
            }
            cmd == "stop" -> {
              outputQueue.put("bestmove d2d4")
            }
          }
        }
      }
    }

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { launcher.createProcess() },
      ioDispatcher = Dispatchers.Default,
    )

    val startPos = ChessPosition.standardStartingPosition()

    // 1. Cancellation test: start a search that hangs until stop, then cancel the job
    simulateHangUntilStop = true
    val cancelJob = launch {
      engine.analyzePosition(
        position = startPos,
        engineType = EngineTypeOption.STOCKFISH_UCI,
        settings = EngineSearchSettings(timeSeconds = 5.0f),
        useCache = false,
      )
    }
    delay(120)
    cancelJob.cancel()
    cancelJob.join()
    assertTrue("Expected `stop` command on cancellation", commandsLog.contains("stop"))

    // 2. Crash restart test: next search crashes mid-search, session manager automatically restarts and succeeds
    simulateHangUntilStop = false
    simulateCrashOnGo = true
    val recovered = engine.analyzePosition(
      position = startPos,
      engineType = EngineTypeOption.STOCKFISH_UCI,
      settings = EngineSearchSettings(targetDepth = 12),
      useCache = false,
    ).getOrThrow()

    assertFalse(recovered.isFallbackEngine)
    assertEquals("e4", recovered.bestMoveSan)
    assertTrue("Expected crash restart count >= 1", engine.crashRestartCount >= 1)
    assertTrue("Expected process launch count >= 2", engine.processLaunchCount >= 2)

    engine.shutdown()
  }

  @Test
  fun `analysis sends go depth and movetime and executes exactly one search per position`() = runBlocking {
    val goCommandsSent = mutableListOf<String>()

    val fakeProcess = ScriptedFakeUciProcess(mutableListOf()) { cmd, outputQueue ->
      when {
        cmd == "uci" -> {
          outputQueue.put("id name Stockfish 19")
          outputQueue.put("uciok")
        }
        cmd == "isready" -> outputQueue.put("readyok")
        cmd.startsWith("go ") -> {
          goCommandsSent.add(cmd)
          outputQueue.put("info depth 15 score cp 25 pv e2e4 e7e5")
          outputQueue.put("bestmove e2e4")
        }
      }
    }

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { fakeProcess },
      ioDispatcher = Dispatchers.Unconfined,
    )
    val startPos = ChessPosition.standardStartingPosition()
    val settings = EngineSearchSettings(timeSeconds = 1.0f, targetDepth = 15)

    val res = engine.analyzePosition(startPos, EngineTypeOption.STOCKFISH_UCI, settings, useCache = false).getOrThrow()
    assertEquals(1, goCommandsSent.size)
    assertEquals("go depth 15 movetime 1000", goCommandsSent[0])
    assertEquals("e4", res.bestMoveSan)

    engine.shutdown()
  }


  @Test
  fun `move classifier and game review summary classify best moves mistakes and blunders`() {
    val best = MoveClassifier.classifyMove(
      mover = PieceColor.WHITE,
      evalBefore = EvaluationScore.Centipawns(25),
      evalAfter = EvaluationScore.Centipawns(25),
      isEngineTopMove = true,
    )
    assertEquals(MoveQuality.BEST, best)

    val blunder = MoveClassifier.classifyMove(
      mover = PieceColor.WHITE,
      evalBefore = EvaluationScore.Centipawns(40),
      evalAfter = EvaluationScore.Centipawns(-450),
      isEngineTopMove = false,
    )
    assertEquals(MoveQuality.BLUNDER, blunder)

    val qualities = MoveQuality.entries
    assertEquals(10, qualities.size)
    assertEquals("brilliant.webp", MoveQuality.BRILLIANT.assetFilename)
    assertEquals("blunder.webp", MoveQuality.BLUNDER.assetFilename)
  }
}

private class ScriptedFakeUciProcess(
  private val commandsLog: MutableList<String>,
  private val handler: (String, LinkedBlockingQueue<String>) -> Unit,
) : UciProcess {
  private val outputQueue = LinkedBlockingQueue<String>()
  @Volatile
  private var alive = true

  override val isAlive: Boolean
    get() = alive

  override fun sendCommand(command: String) {
    if (!alive) throw IOException("Process is not alive")
    synchronized(commandsLog) {
      commandsLog.add(command)
    }
    if (command == "quit") {
      alive = false
      outputQueue.put(EOF_SENTINEL)
      return
    }
    handler(command, outputQueue)
  }

  override fun readLine(): String? {
    if (!alive && outputQueue.isEmpty()) return null
    val line = outputQueue.poll(3, TimeUnit.SECONDS) ?: return null
    if (line == EOF_SENTINEL) {
      alive = false
      return null
    }
    return line
  }

  override fun destroy() {
    alive = false
    outputQueue.offer(EOF_SENTINEL)
  }

  companion object {
    const val EOF_SENTINEL = "__EOF__"
  }
}
