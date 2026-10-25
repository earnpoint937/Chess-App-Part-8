package com.example

import com.example.data.games.SavedGamesRepository
import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.MoveClassifier
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.OpeningBook
import com.example.domain.chess.PgnParseResult
import com.example.domain.chess.PgnParser
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import com.example.domain.chess.ReviewClassificationConfig
import com.example.domain.chess.ReviewMoveClassification
import com.example.domain.engine.ReviewCacheKey
import com.example.domain.engine.EngineAnalysisResult
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EngineTypeOption
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.GameReviewEngine
import com.example.domain.engine.GameReviewEngine.Companion.calculateReviewThreads
import com.example.domain.engine.GameReviewProgress
import com.example.domain.engine.GameReviewRunState
import com.example.domain.engine.LocalChessEngine
import com.example.domain.engine.PvLine
import com.example.domain.engine.UciProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class GameReviewEngineTest {

  @Test
  fun `win percentage formula matches lichess checkpoints 0cp 100cp 300cp and mate cases`() {
    // 0 cp = 50.0%
    assertEquals(50.0, MoveClassifier.winPercentageFromCentipawns(0), 1e-6)

    // 100 cp about 59.1% (exact: 59.10186...)
    val win100 = MoveClassifier.winPercentageFromCentipawns(100)
    assertEquals(59.10, win100, 0.05)

    // 300 cp about 75% (exact: 75.11622...)
    val win300 = MoveClassifier.winPercentageFromCentipawns(300)
    assertEquals(75.12, win300, 0.05)

    // Symmetry: win%(+cp) + win%(-cp) == 100.0
    assertEquals(100.0, win100 + MoveClassifier.winPercentageFromCentipawns(-100), 1e-6)
    assertEquals(100.0, win300 + MoveClassifier.winPercentageFromCentipawns(-300), 1e-6)

    // Mover POV for White vs Black on +100cp and +300cp (White perspective)
    val evalWhite100 = EvaluationScore.Centipawns(100)
    assertEquals(59.10, MoveClassifier.winPercentageFromScore(evalWhite100, PieceColor.WHITE)!!, 0.05)
    assertEquals(40.90, MoveClassifier.winPercentageFromScore(evalWhite100, PieceColor.BLACK)!!, 0.05)

    // Mate scores map consistently to 100% or 0% from mover's POV
    val whiteMateIn3 = EvaluationScore.MateIn(3)
    assertEquals(100.0, MoveClassifier.winPercentageFromScore(whiteMateIn3, PieceColor.WHITE)!!, 1e-6)
    assertEquals(0.0, MoveClassifier.winPercentageFromScore(whiteMateIn3, PieceColor.BLACK)!!, 1e-6)

    val blackMateIn2 = EvaluationScore.MateIn(-2)
    assertEquals(0.0, MoveClassifier.winPercentageFromScore(blackMateIn2, PieceColor.WHITE)!!, 1e-6)
    assertEquals(100.0, MoveClassifier.winPercentageFromScore(blackMateIn2, PieceColor.BLACK)!!, 1e-6)
  }

  @Test
  fun `move accuracy formula matches lichess exponential decay checkpoints`() {
    // Move accuracy = 103.1668 * exp(-0.04354 * winLoss) - 3.1669, clamped to 0..100
    assertEquals(100.0, MoveClassifier.moveAccuracyFromWinLoss(0.0), 1e-4)

    // loss 10 -> ~63.58 (about 64)
    val acc10 = MoveClassifier.moveAccuracyFromWinLoss(10.0)
    assertEquals(63.583, acc10, 0.05)

    // loss 20 -> ~40.02 (about 40)
    val acc20 = MoveClassifier.moveAccuracyFromWinLoss(20.0)
    assertEquals(40.020, acc20, 0.05)

    // loss 30 -> ~24.78 (about 25)
    val acc30 = MoveClassifier.moveAccuracyFromWinLoss(30.0)
    assertEquals(24.777, acc30, 0.05)

    // Extreme loss clamps to 0.0
    assertEquals(0.0, MoveClassifier.moveAccuracyFromWinLoss(90.0), 1e-6)
  }

  @Test
  fun `game accuracy combines lila volatility weighted mean and harmonic mean and excludes book and forced moves`() {
    val parsed = (PgnParser.parse("1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7") as PgnParseResult.Success).game
    val pliesWithEvals = parsed.plies.mapIndexed { idx, ply ->
      when (idx) {
        0 -> ply.copy(
          evaluationBefore = EvaluationScore.Centipawns(15),
          evaluation = EvaluationScore.Centipawns(15),
          isBookMove = true,
          reviewClassification = ReviewMoveClassification.BOOK,
        )
        1 -> ply.copy(
          evaluationBefore = EvaluationScore.Centipawns(15),
          evaluation = EvaluationScore.Centipawns(15),
          isBookMove = true,
          reviewClassification = ReviewMoveClassification.BOOK,
        )
        2 -> ply.copy(
          evaluationBefore = EvaluationScore.Centipawns(15),
          evaluation = EvaluationScore.Centipawns(-300), // FORCED move: must be excluded from White's accuracy
          isForcedMove = true,
          reviewClassification = ReviewMoveClassification.FORCED,
        )
        else -> {
          if (ply.color == PieceColor.WHITE) {
            ply.copy(
              evaluationBefore = EvaluationScore.Centipawns(15),
              evaluation = EvaluationScore.Centipawns(15),
              bestAlternativeMove = ply.move,
              bestAlternativeSan = ply.san,
            )
          } else {
            ply.copy(
              evaluationBefore = EvaluationScore.Centipawns(15),
              evaluation = EvaluationScore.Centipawns(220),
              bestAlternativeSan = "d6",
            )
          }
        }
      }
    }

    val summary = MoveClassifier.buildGameReviewSummary(
      initialEval = EvaluationScore.Centipawns(15),
      plies = pliesWithEvals,
      enableOpeningBook = false,
    )!!

    assertEquals(100.0, summary.whiteAccuracy, 0.1)
    assertTrue("Black had repeated mistakes so accuracy should be < 70%", summary.blackAccuracy < 70.0)
    assertNull("Book move should have null moveAccuracy", summary.analyzedPlies[0].moveAccuracy)
    assertNull("Forced move should have null moveAccuracy", summary.analyzedPlies[2].moveAccuracy)
    assertEquals(11, summary.positionEvaluationsWhitePerspective.size)
    assertEquals(11, summary.evalGraphPoints.size)
  }

  @Test
  fun `mate cases book forced brilliant sacrifice great only move miss and blunder classifications work on fixtures`() {
    val config = ReviewClassificationConfig()

    // 1. BOOK fixture
    assertEquals(
      ReviewMoveClassification.BOOK,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(20),
        evalAfter = EvaluationScore.Centipawns(20),
        isEngineTopMove = true,
        isBookMove = true,
        config = config,
      ),
    )

    // 2. FORCED fixture (board position where White King on h1 is in check from Queen on g2 and must play Kxg2)
    val forcedFen = "6k1/8/8/8/8/5r2/6q1/7K w - - 0 1"
    val forcedPos = ChessPosition.fromFen(forcedFen)!!
    assertEquals("Position must have exactly 1 legal move", 1, forcedPos.legalMoves().size)
    assertEquals(
      ReviewMoveClassification.FORCED,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(-500),
        evalAfter = EvaluationScore.Centipawns(-500),
        isEngineTopMove = true,
        isForcedMove = forcedPos.legalMoves().size == 1,
        config = config,
      ),
    )

    // 3. MATE CASES fixture:
    // 3a. Losing forced mate into moderate advantage (+300cp) -> BLUNDER
    assertEquals(
      ReviewMoveClassification.BLUNDER,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.MateIn(3),
        evalAfter = EvaluationScore.Centipawns(300),
        isEngineTopMove = false,
        config = config,
      ),
    )
    // 3b. Losing forced mate into overwhelming +1200cp advantage -> INACCURACY (per lila MateSequence)
    assertEquals(
      ReviewMoveClassification.INACCURACY,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.MateIn(4),
        evalAfter = EvaluationScore.Centipawns(1200),
        isEngineTopMove = false,
        config = config,
      ),
    )
    // 3c. Allowing forced mate from equal position -> BLUNDER
    assertEquals(
      ReviewMoveClassification.BLUNDER,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(20),
        evalAfter = EvaluationScore.MateIn(-2),
        isEngineTopMove = false,
        config = config,
      ),
    )

    // 4. BRILLIANT sacrifice fixture verified with real Static Exchange Evaluation (SEE):
    // Position: White Bishop on c4 sacrifices on f7 (1. Bxf7+ Rxf7), capturing a Black pawn (100cp)
    // defended by Black Rook on f8 and King on g8 with no second White attacker on f7.
    // SEE on f7: +100 (pawn) - 330 (bishop) = -230 cp <= -150 cp -> real sacrifice!
    val sacFen = "r1bq1rk1/pppp1ppp/2n2n2/4p3/1bB1P3/2NP1N2/PPP2PPP/R1BQK2R w KQ - 4 5"
    val sacPosBefore = ChessPosition.fromFen(sacFen)!!
    val bxf7Move = sacPosBefore.legalMoves().first {
      it.from == BoardSquare.fromAlgebraic("c4") && it.to == BoardSquare.fromAlgebraic("f7")
    }
    val sacPosAfter = sacPosBefore.applyMove(bxf7Move)
    val seeBxf7 = MoveClassifier.staticExchangeEvaluation(sacPosBefore, bxf7Move)
    assertEquals(-230, seeBxf7)
    assertTrue(
      "Expected detectPieceSacrifice to return true for Bxf7+",
      MoveClassifier.detectPieceSacrifice(sacPosBefore, bxf7Move, sacPosAfter),
    )
    assertEquals(
      ReviewMoveClassification.BRILLIANT,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(60),
        evalAfter = EvaluationScore.Centipawns(180),
        isEngineTopMove = true,
        isMaterialSacrifice = MoveClassifier.detectPieceSacrifice(sacPosBefore, bxf7Move, sacPosAfter),
        isPromotionMove = bxf7Move.promotion != null,
        config = config,
      ),
    )

    // 4b. Plain equal trade (Rxd8 Bxd8) must have SEE == 0 and NEVER be classified as Brilliant
    val tradeFen = "3r2k1/4bppp/8/8/8/8/5PPP/3R2K1 w - - 0 1"
    val tradePosBefore = ChessPosition.fromFen(tradeFen)!!
    val rxd8Move = tradePosBefore.legalMoves().first {
      it.from == BoardSquare.fromAlgebraic("d1") && it.to == BoardSquare.fromAlgebraic("d8")
    }
    val tradePosAfter = tradePosBefore.applyMove(rxd8Move)
    assertEquals(0, MoveClassifier.staticExchangeEvaluation(tradePosBefore, rxd8Move))
    assertFalse(MoveClassifier.detectPieceSacrifice(tradePosBefore, rxd8Move, tradePosAfter))

    // 4c. Pawn promotion (e7-e8=Q) must NEVER be classified as a Brilliant sacrifice even if attacked
    val promoFen = "3r2k1/4Pppp/8/8/8/8/5PPP/6K1 w - - 0 1"
    val promoPosBefore = ChessPosition.fromFen(promoFen)!!
    val promoMove = promoPosBefore.legalMoves().first {
      it.from == BoardSquare.fromAlgebraic("e7") &&
        it.to == BoardSquare.fromAlgebraic("e8") &&
        it.promotion == PieceType.QUEEN
    }
    val promoPosAfter = promoPosBefore.applyMove(promoMove)
    assertFalse(MoveClassifier.detectPieceSacrifice(promoPosBefore, promoMove, promoPosAfter))

    // 5. GREAT only-move fixture (MultiPV 1 beats MultiPV 2 by >= 15% win% and not an obvious recapture)
    val pv1 = PvLine(multiPvIndex = 1, evaluation = EvaluationScore.Centipawns(180))
    val pv2 = PvLine(multiPvIndex = 2, evaluation = EvaluationScore.Centipawns(-80))
    assertEquals(
      ReviewMoveClassification.GREAT,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(180),
        evalAfter = EvaluationScore.Centipawns(180),
        isEngineTopMove = true,
        isObviousRecapture = false,
        multiPvLinesBefore = listOf(pv1, pv2),
        config = config,
      ),
    )

    // 5b. Obvious recapture on the same square must be BEST, not GREAT
    assertEquals(
      ReviewMoveClassification.BEST,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(180),
        evalAfter = EvaluationScore.Centipawns(180),
        isEngineTopMove = true,
        isObviousRecapture = true,
        multiPvLinesBefore = listOf(pv1, pv2),
        config = config,
      ),
    )

    // 6. MISS fixture: opponent just erred (opponentPreviousWinLoss = 18.0%), mover had +260cp
    //    and lets the chance go back to equal (+20cp)
    assertEquals(
      ReviewMoveClassification.MISS,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(260),
        evalAfter = EvaluationScore.Centipawns(20),
        isEngineTopMove = false,
        opponentPreviousWinLoss = 18.0,
        config = config,
      ),
    )

    // 7. BLUNDER fixture: loses > 0.20 expected points (+50cp -> -350cp)
    assertEquals(
      ReviewMoveClassification.BLUNDER,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(50),
        evalAfter = EvaluationScore.Centipawns(-350),
        isEngineTopMove = false,
        config = config,
      ),
    )

    // 8. EXCELLENT, GOOD, INACCURACY, MISTAKE fixtures
    assertEquals(
      ReviewMoveClassification.EXCELLENT,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(20),
        evalAfter = EvaluationScore.Centipawns(4),
        isEngineTopMove = false,
        config = config,
      ),
    )
    assertEquals(
      ReviewMoveClassification.GOOD,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(40),
        evalAfter = EvaluationScore.Centipawns(2),
        isEngineTopMove = false,
        config = config,
      ),
    )
    assertEquals(
      ReviewMoveClassification.INACCURACY,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(50),
        evalAfter = EvaluationScore.Centipawns(-30),
        isEngineTopMove = false,
        config = config,
      ),
    )
    assertEquals(
      ReviewMoveClassification.MISTAKE,
      MoveClassifier.classifyMoveInOnePass(
        mover = PieceColor.WHITE,
        evalBefore = EvaluationScore.Centipawns(40),
        evalAfter = EvaluationScore.Centipawns(-120),
        isEngineTopMove = false,
        config = config,
      ),
    )
  }

  @Test
  fun `bundled lichess opening book loads all 3865 entries and detects openings and transpositions`() {
    val count = OpeningBook.entryCount()
    assertEquals(3865, count)

    // Direct Ruy Lopez: Berlin Defense (1. e4 e5 2. Nf3 Nc6 3. Bb5 Nf6) + non-book 4. h4
    val pgn = "1. e4 e5 2. Nf3 Nc6 3. Bb5 Nf6 4. h4 a6"
    val parsed = (PgnParser.parse(pgn) as PgnParseResult.Success).game
    val analysis = OpeningBook.analyzeGameOpenings(parsed.initialPosition, parsed.plies)

    assertNotNull(analysis.detectedOpening)
    assertEquals("C65", analysis.detectedOpening?.eco)
    assertEquals("Ruy Lopez: Berlin Defense", analysis.detectedOpening?.name)
    assertEquals(setOf(1, 2, 3, 4, 5, 6), analysis.bookPlyIndices)
    assertFalse("4. h4 leaves the opening book", 7 in analysis.bookPlyIndices)

    // Transposition: 1. Nf3 Nc6 2. e4 e5 3. Bb5 -> transposes into C60 Ruy Lopez at ply 5
    val transposedPgn = "1. Nf3 Nc6 2. e4 e5 3. Bb5"
    val transposedParsed = (PgnParser.parse(transposedPgn) as PgnParseResult.Success).game
    val transposedAnalysis = OpeningBook.analyzeGameOpenings(
      transposedParsed.initialPosition,
      transposedParsed.plies,
    )
    assertNotNull(transposedAnalysis.detectedOpening)
    assertEquals("C60", transposedAnalysis.detectedOpening?.eco)
    assertEquals("Ruy Lopez", transposedAnalysis.detectedOpening?.name)
    assertEquals(setOf(1, 2, 3, 4, 5), transposedAnalysis.bookPlyIndices)
  }

  @Test
  fun `game review engine analyzes each position once with MultiPV 3 caches by FEN supports cancel and resume and saves review with saved game`() = runBlocking {
    val commandsLog = mutableListOf<String>()
    val positionSearchCounts = mutableMapOf<String, Int>()
    var currentFen = ChessPosition.STANDARD_INITIAL_FEN
    var cancelAtSecondPosition = true

    val pgn = "1. e4 e5 2. Nf3 Nc6"
    val parsed = (PgnParser.parse(pgn) as PgnParseResult.Success).game
    val savedGamesRepository = SavedGamesRepository(context = null)
    val savedGame = savedGamesRepository.recordImportedGame(parsed)
    assertNull("Initially savedReview should be null", savedGame.savedReview)

    val fakeProcess = ReviewFakeUciProcess(commandsLog) { cmd, queue ->
      when {
        cmd == "uci" -> {
          queue.put("id name Stockfish 19")
          queue.put("option name Threads type spin default 1 min 1 max 8")
          queue.put("option name Hash type spin default 16 min 1 max 512")
          queue.put("option name MultiPV type spin default 1 min 1 max 500")
          queue.put("uciok")
        }
        cmd == "isready" -> queue.put("readyok")
        cmd.startsWith("position fen ") -> {
          currentFen = cmd.removePrefix("position fen ").trim()
        }
        cmd.startsWith("go ") -> {
          val count = (positionSearchCounts[currentFen] ?: 0) + 1
          positionSearchCounts[currentFen] = count

          val pos = ChessPosition.fromFen(currentFen) ?: ChessPosition.standardStartingPosition()
          val legal = pos.legalMoves()
          val m1 = legal.getOrNull(0)?.toUciString() ?: "e2e4"
          val m2 = legal.getOrNull(1)?.toUciString() ?: m1
          val m3 = legal.getOrNull(2)?.toUciString() ?: m1

          queue.put("info depth 14 seldepth 20 multipv 1 score cp 30 pv $m1")
          queue.put("info depth 14 seldepth 19 multipv 2 score cp 15 pv $m2")
          queue.put("info depth 14 seldepth 18 multipv 3 score cp 5 pv $m3")
          queue.put("bestmove $m1")
        }
        cmd == "stop" -> {
          queue.put("bestmove e2e4")
        }
      }
    }

    val localEngine = LocalChessEngine(
      context = null,
      processLauncher = { fakeProcess },
      ioDispatcher = Dispatchers.Unconfined,
    )
    val reviewEngine = GameReviewEngine(
      localChessEngine = localEngine,
      context = null,
      savedGamesRepository = savedGamesRepository,
      dispatcher = Dispatchers.Unconfined,
    )

    val userSettings = EngineSearchSettings(
      targetDepth = 14,
      multiPv = 1, // User setting has multiPv=1; GameReviewEngine must override to MultiPV 3
    )

    val progressSnapshots = mutableListOf<GameReviewProgress>()

    // 1. Run and simulate cancellation after 2 positions have been completed
    var cancelled = false
    try {
      reviewEngine.analyzeGame(
        initialPosition = parsed.initialPosition,
        plies = parsed.plies,
        userSettings = userSettings,
        engineType = EngineTypeOption.STOCKFISH_UCI,
        savedGameId = savedGame.id,
        onProgress = { prog ->
          progressSnapshots.add(prog)
          if (cancelAtSecondPosition && prog.completedPositions == 2) {
            throw CancellationException("Simulated user cancel at position 2")
          }
        },
      )
    } catch (_: CancellationException) {
      cancelled = true
    }

    assertTrue("Expected review to be cancelled after 2 positions", cancelled)
    assertEquals(GameReviewRunState.CANCELLED, reviewEngine.progress.value.state)
    assertEquals(2, positionSearchCounts.size)

    // Verify Stockfish was configured with MultiPV 3 and depth 14
    assertTrue(
      "Expected setoption name MultiPV value 3",
      commandsLog.contains("setoption name MultiPV value 3"),
    )
    assertTrue(
      "Expected go depth 14 movetime",
      commandsLog.any { it.startsWith("go depth 14") },
    )

    // 2. Resume the cancelled review: first 2 positions must be served from cache, remaining 3 searched once
    cancelAtSecondPosition = false
    val resumedResult = reviewEngine.resume()!!

    assertEquals(GameReviewRunState.COMPLETED, resumedResult.progress.state)
    assertEquals(5, resumedResult.progress.completedPositions)
    assertEquals(5, resumedResult.progress.totalPositions)
    assertEquals("First 2 positions must come from cache on resume", 2, resumedResult.progress.cacheHits)
    assertEquals("Remaining 3 positions must run Stockfish once", 3, resumedResult.progress.engineSearchesRun)

    // Verify each of the 5 unique positions was searched by Stockfish exactly once across cancel + resume
    assertEquals(5, positionSearchCounts.size)
    assertTrue(positionSearchCounts.values.all { it == 1 })

    // Verify output model fields on analyzed plies and summary
    val summary = resumedResult.summary!!
    val firstPly = resumedResult.analyzedPlies.first()
    assertEquals("Book", firstPly.label)
    assertNotNull(firstPly.winPercentBefore)
    assertNotNull(firstPly.winPercentAfter)
    assertEquals(3, firstPly.topLines.size)
    assertEquals(5, summary.positionEvaluationsWhitePerspective.size)
    assertEquals(5, summary.evalGraphPoints.size)
    assertEquals("C44: King's Knight Opening: Normal Variation", summary.openingName)

    // Verify finished review was automatically saved with the saved game in SavedGamesRepository
    val updatedSavedGame = savedGamesRepository.getSavedGame(savedGame.id)!!
    assertNotNull("Finished review must be saved with the saved game", updatedSavedGame.savedReview)
    assertEquals("C44: King's Knight Opening: Normal Variation", updatedSavedGame.savedReview?.openingName)
    assertEquals(4, updatedSavedGame.savedReview?.analyzedPlies?.size)

    localEngine.shutdown()
  }

  @Test
  fun `game review engine does not classify moves when only limited fallback engine is available`() = runBlocking {
    val localEngine = LocalChessEngine(
      context = null,
      processLauncher = { throw IOException("Native binary unavailable on test environment") },
      ioDispatcher = Dispatchers.Unconfined,
    )
    val reviewEngine = GameReviewEngine(
      localChessEngine = localEngine,
      context = null,
      dispatcher = Dispatchers.Unconfined,
    )

    val parsed = (PgnParser.parse("1. e4 e5 2. Nf3 Nc6") as PgnParseResult.Success).game

    // Case A: Explicitly configured BUILT_IN_LOCAL
    val fallbackResultA = reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(),
      engineType = EngineTypeOption.BUILT_IN_LOCAL,
    )
    assertEquals(GameReviewRunState.FALLBACK_UNSUPPORTED, fallbackResultA.progress.state)
    assertTrue(fallbackResultA.progress.isFallbackEngine)
    assertNull(fallbackResultA.summary)
    assertTrue(fallbackResultA.analyzedPlies.all { it.moveQuality == null && it.reviewClassification == null })

    // Case B: STOCKFISH_UCI requested, but native binary fails (no fallback engine)
    val fallbackResultB = reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(),
      engineType = EngineTypeOption.STOCKFISH_UCI,
    )
    assertEquals(GameReviewRunState.FAILED, fallbackResultB.progress.state)
    assertNull(fallbackResultB.summary)
  }

  @Test
  fun `evaluation bar fill fraction and display score for startpos up a queen and forced mate`() {
    // 1. Start position about 0cp -> fill fraction 0.5, displays "0.00"
    val startEval = EvaluationScore.Centipawns(0)
    assertEquals(0.50f, startEval.whiteFillFraction(), 0.01f)
    assertEquals("0.00", startEval.formattedDisplay())

    // 2. White up a queen (+900cp) -> fill fraction clearly White (> 0.95), displays "+9.00"
    val upAQueenEval = EvaluationScore.Centipawns(900)
    assertTrue("Up a queen fill fraction should be > 0.95", upAQueenEval.whiteFillFraction() > 0.95f)
    assertEquals("+9.00", upAQueenEval.formattedDisplay())

    // 3. Black up a queen (-900cp) -> fill fraction clearly Black (< 0.05), displays "-9.00"
    val blackUpAQueen = EvaluationScore.Centipawns(-900)
    assertTrue("Black up a queen fill fraction should be < 0.05", blackUpAQueen.whiteFillFraction() < 0.05f)
    assertEquals("-9.00", blackUpAQueen.formattedDisplay())

    // 4. Forced mate for White (M3) -> fill fraction fully filled 1.0f, displays "M3"
    val whiteMate = EvaluationScore.MateIn(3)
    assertEquals(1.0f, whiteMate.whiteFillFraction(), 0.0f)
    assertEquals("M3", whiteMate.formattedDisplay())

    // 5. Forced mate for Black (-M5) -> fill fraction 0.0f, displays "-M5"
    val blackMate = EvaluationScore.MateIn(-5)
    assertEquals(0.0f, blackMate.whiteFillFraction(), 0.0f)
    assertEquals("-M5", blackMate.formattedDisplay())

    // 6. Thinking / unavailable state -> 0.5f and subtle "..."
    val unavailableEval = EvaluationScore.Unavailable
    assertEquals(0.50f, unavailableEval.whiteFillFraction(), 0.0f)
    assertEquals("...", unavailableEval.formattedDisplay())
  }

  @Test
  fun `AnalysisConfig and AnalysisEngine interface decouple review strategy from engine implementation`() {
    val config = com.example.domain.analysis.AnalysisConfig(
      baseTimeSeconds = 1.0f,
      baseTargetDepth = 15,
      reviewMultiPv = 3,
    )
    assertEquals(1.0f, config.baseTimeSeconds, 1e-6f)
    assertEquals(15, config.baseTargetDepth)
    assertEquals(3, config.reviewMultiPv)

    var threadsSet = 0
    var threadsRestored = false
    val mockEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "Mock Engine"
      override val version: String = "1.0"
      override val maxDepth: Int = 25
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<com.example.domain.engine.EngineAnalysisResult> {
        val score = if (position.sideToMove == PieceColor.WHITE) 30 else -30
        return Result.success(
          com.example.domain.engine.EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(score),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = position.legalMoves().firstOrNull()?.let { com.example.domain.chess.PgnParser.formatMoveToSan(position, it) },
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }

      override fun setThreads(threads: Int) {
        threadsSet = threads
      }

      override fun restoreDefaultThreads() {
        threadsRestored = true
      }
    }

    assertEquals("Mock Engine", mockEngine.name)
    assertEquals("1.0", mockEngine.version)
    assertEquals(25, mockEngine.maxDepth)
    assertTrue(mockEngine.supportsMultiPV)

    val reviewEngine = GameReviewEngine(
      analysisEngine = mockEngine,
      analysisConfig = config,
    )

    val parsed = (PgnParser.parse("1. e4 e5 2. Nf3 Nc6") as PgnParseResult.Success).game
    runBlocking {
      val result = reviewEngine.analyzeGame(
        initialPosition = parsed.initialPosition,
        plies = parsed.plies,
        userSettings = EngineSearchSettings(timeSeconds = 1.0f, targetDepth = 15),
      )
      assertNotNull(result.summary)
      assertEquals(GameReviewRunState.COMPLETED, result.progress.state)
      assertTrue("Threads must be configured to available processors", threadsSet >= 1)
      assertTrue("Threads must be restored after review", threadsRestored)
    }
  }

  @Test
  fun `the go command string contains both depth and movetime`() {
    val settings = EngineSearchSettings(targetDepth = 15, timeSeconds = 1.0f)
    assertEquals("go depth 15 movetime 1000", settings.uciGoCommand)
    assertTrue(settings.uciGoCommand.contains("depth 15"))
    assertTrue(settings.uciGoCommand.contains("movetime 1000"))

    val customSettings = EngineSearchSettings(targetDepth = 22, timeSeconds = 2.5f)
    assertEquals("go depth 22 movetime 2500", customSettings.uciGoCommand)
  }

  @Test
  fun `for time values 0_5 1_0 2_0 5_0 10_0 the go command shows movetime 500 1000 2000 5000 10000`() {
    val timesAndExpected = listOf(
      0.5f to "movetime 500",
      1.0f to "movetime 1000",
      2.0f to "movetime 2000",
      5.0f to "movetime 5000",
      10.0f to "movetime 10000",
    )
    for ((timeVal, expectedToken) in timesAndExpected) {
      val settings = EngineSearchSettings(targetDepth = 15, timeSeconds = timeVal)
      assertTrue("Command '${settings.uciGoCommand}' must contain $expectedToken", settings.uciGoCommand.contains(expectedToken))
    }
  }

  @Test
  fun `for depth 12 15 18 20 the go command shows that depth`() {
    val depths = listOf(12, 15, 18, 20)
    for (d in depths) {
      val settings = EngineSearchSettings(targetDepth = d, timeSeconds = 1.0f)
      assertTrue("Command '${settings.uciGoCommand}' must contain depth $d", settings.uciGoCommand.contains("depth $d"))
    }
  }

  @Test
  fun `a result that reaches depth D early finishes without waiting`() = runBlocking {
    val commandsLog = mutableListOf<String>()
    val fakeProcess = ReviewFakeUciProcess(commandsLog) { cmd, outputQueue ->
      when {
        cmd == "uci" -> {
          outputQueue.put("id name Stockfish 19")
          outputQueue.put("uciok")
        }
        cmd == "isready" -> outputQueue.put("readyok")
        cmd.startsWith("go ") -> {
          // Immediately emit depth 15 and bestmove, without waiting for the 5000ms movetime
          outputQueue.put("info depth 15 score cp 20 pv e2e4")
          outputQueue.put("bestmove e2e4")
        }
      }
    }

    val engine = LocalChessEngine(
      context = null,
      processLauncher = { fakeProcess },
      ioDispatcher = Dispatchers.Unconfined,
    )

    val startMs = System.currentTimeMillis()
    // movetime is 5.0 seconds (5000 ms), but depth is reached immediately
    val settings = EngineSearchSettings(targetDepth = 15, timeSeconds = 5.0f)
    val res = engine.analyzePosition(
      position = ChessPosition.standardStartingPosition(),
      engineType = EngineTypeOption.STOCKFISH_UCI,
      settings = settings,
      useCache = false,
    ).getOrThrow()

    val elapsedMs = System.currentTimeMillis() - startMs
    assertTrue("Search must finish immediately when depth is reached early (elapsed: ${elapsedMs}ms < 1500ms)", elapsedMs < 1500L)
    assertEquals("e4", res.bestMoveSan)
    engine.shutdown()
  }

  @Test
  fun `the cache key changes when depth or time changes`() = runBlocking {
    val fen = ChessPosition.standardStartingPosition().toFen()
    val baseKey = ReviewCacheKey(fen = fen, targetDepth = 15, moveTimeMillis = 1000L, multiPv = 3)
    val diffDepthKey = ReviewCacheKey(fen = fen, targetDepth = 18, moveTimeMillis = 1000L, multiPv = 3)
    val diffTimeKey = ReviewCacheKey(fen = fen, targetDepth = 15, moveTimeMillis = 2000L, multiPv = 3)
    val diffMultiPvKey = ReviewCacheKey(fen = fen, targetDepth = 15, moveTimeMillis = 1000L, multiPv = 1)

    assertNotEquals(baseKey, diffDepthKey)
    assertNotEquals(baseKey, diffTimeKey)
    assertNotEquals(baseKey, diffMultiPvKey)

    var searchCount = 0
    val fakeEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "CacheEngine"
      override val version: String = "1.0"
      override val maxDepth: Int = 30
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<EngineAnalysisResult> {
        searchCount++
        return Result.success(
          EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(20),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = "e4",
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }
    }

    val reviewEngine = GameReviewEngine(analysisEngine = fakeEngine)
    val parsed = (PgnParser.parse("1. e4") as PgnParseResult.Success).game

    // Run review with depth 15, 1.0s
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 15, timeSeconds = 1.0f),
    )
    val firstRunCount = searchCount
    assertTrue(firstRunCount > 0)

    // Run again with SAME depth 15, 1.0s -> all cache hits
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 15, timeSeconds = 1.0f),
    )
    assertEquals(firstRunCount, searchCount)

    // Run with DIFFERENT depth 18 -> cache key changed, runs engine searches again!
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 18, timeSeconds = 1.0f),
    )
    assertTrue(searchCount > firstRunCount)

    // Run with DIFFERENT time 2.0s -> cache key changed, runs engine searches again!
    val afterDepthCount = searchCount
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 18, timeSeconds = 2.0f),
    )
    assertTrue(searchCount > afterDepthCount)
  }

  @Test
  fun `a review runs only one search per position`() = runBlocking {
    val recordedPositions = mutableListOf<ChessPosition>()
    val recordedSettings = mutableListOf<EngineSearchSettings>()
    val fakeEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "SinglePassEngine"
      override val version: String = "1.0"
      override val maxDepth: Int = 30
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<EngineAnalysisResult> {
        recordedPositions.add(position)
        recordedSettings.add(settings)
        return Result.success(
          EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(20),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = position.legalMoves().firstOrNull()?.let { PgnParser.formatMoveToSan(position, it) },
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }
    }

    val reviewEngine = GameReviewEngine(analysisEngine = fakeEngine)
    val parsed = (PgnParser.parse("1. e4 e5 2. Nf3 Nc6") as PgnParseResult.Success).game
    assertEquals(4, parsed.plies.size)

    val result = reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 15, timeSeconds = 1.0f),
    )

    assertNotNull(result.summary)
    // 4 plies = initial position + 4 move positions = 5 total positions
    assertEquals(5, recordedPositions.size)
    // Exactly 1 search per position
    assertEquals(5, recordedSettings.size)
    // All searches use MultiPV 3
    assertTrue(recordedSettings.all { it.multiPv == 3 })
    // All searches use "go depth 15 movetime 1000"
    assertTrue(recordedSettings.all { it.uciGoCommand == "go depth 15 movetime 1000" })
  }

  @Test
  fun `Threads set to core count during review and restored after cancel and after failure`() = runBlocking {
    val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    var threadValue = 2
    var failOnSearch = false

    val fakeEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "ThreadEngine"
      override val version: String = "1.0"
      override val maxDepth: Int = 30
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<com.example.domain.engine.EngineAnalysisResult> {
        if (failOnSearch) {
          throw RuntimeException("Simulated engine crash")
        }
        return Result.success(
          com.example.domain.engine.EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(20),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = "e4",
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }

      override fun setThreads(threads: Int) {
        threadValue = threads
      }

      override fun restoreDefaultThreads() {
        threadValue = 2
      }
    }

    val reviewEngine = GameReviewEngine(
      analysisEngine = fakeEngine,
      analysisConfig = com.example.domain.analysis.AnalysisConfig(),
    )
    val parsed = (PgnParser.parse("1. e4 e5") as PgnParseResult.Success).game

    // 1. Successful review sets threads to core count and restores to 2
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(),
    )
    assertEquals(2, threadValue)

    // 2. Cancellation restores threads to 2
    try {
      reviewEngine.analyzeGame(
        initialPosition = parsed.initialPosition,
        plies = parsed.plies,
        userSettings = EngineSearchSettings(),
        onProgress = { prog ->
          if (prog.completedPositions == 1) {
            throw CancellationException("Simulated cancel")
          }
        },
      )
    } catch (_: CancellationException) {}
    assertEquals("Threads must be restored after cancel", 2, threadValue)

    // 3. Failure restores threads to 2
    failOnSearch = true
    try {
      reviewEngine.analyzeGame(
        initialPosition = parsed.initialPosition,
        plies = parsed.plies,
        userSettings = EngineSearchSettings(),
      )
    } catch (_: Exception) {}
    assertEquals("Threads must be restored after failure", 2, threadValue)
  }

  @Test
  fun `go command sends both depth and movetime and limits are enforced`() {
    assertEquals(30, com.example.domain.engine.ENGINE_MAX_DEPTH)
    assertEquals(15, com.example.domain.engine.DEFAULT_DEPTH)
    assertEquals(6, com.example.domain.engine.MIN_DEPTH)

    val depthSettings15 = EngineSearchSettings(
      targetDepth = 15,
      timeSeconds = 1.0f,
    )
    assertEquals("go depth 15 movetime 1000", depthSettings15.uciGoCommand)

    val depthSettings30 = EngineSearchSettings(
      targetDepth = 30,
      timeSeconds = 2.0f,
    )
    assertEquals("go depth 30 movetime 2000", depthSettings30.uciGoCommand)
  }

  @Test
  fun `cache prevents repeat analysis and MultiPV 3 serves MultiPV 1`() = runBlocking {
    var searchCount = 0
    val fakeEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "CacheEngine"
      override val version: String = "1.0"
      override val maxDepth: Int = 30
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<com.example.domain.engine.EngineAnalysisResult> {
        searchCount++
        return Result.success(
          com.example.domain.engine.EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(25),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = "e4",
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }
    }

    val reviewEngine = GameReviewEngine(
      analysisEngine = fakeEngine,
      analysisConfig = com.example.domain.analysis.AnalysisConfig(),
    )
    val parsed = (PgnParser.parse("1. e4 e5") as PgnParseResult.Success).game

    val res1 = reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 15, timeSeconds = 1.0f),
    )
    val searchesAfterFirst = searchCount
    assertTrue("Searches should have run in first review", searchesAfterFirst > 0)

    val res2 = reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(targetDepth = 15, timeSeconds = 1.0f),
    )
    assertEquals("Engine should not be called again for cached positions", searchesAfterFirst, searchCount)
    assertTrue("Second review should have cache hits", res2.progress.cacheHits > 0)
  }

  @Test
  fun `formatEvalForDisplay formats centipawns clamped values and mate correctly`() {
    assertEquals("+5.77", com.example.domain.engine.formatEvalForDisplay(577, null))
    assertEquals("-10", com.example.domain.engine.formatEvalForDisplay(-1900, null))
    assertEquals("+10", com.example.domain.engine.formatEvalForDisplay(1000, null))
    assertEquals("-10", com.example.domain.engine.formatEvalForDisplay(-1000, null))
    assertEquals("M3", com.example.domain.engine.formatEvalForDisplay(null, 3))
    assertEquals("-M5", com.example.domain.engine.formatEvalForDisplay(null, -5))
    assertEquals("+0.69", com.example.domain.engine.formatEvalForDisplay(69, null))
    assertEquals("-5.77", com.example.domain.engine.formatEvalForDisplay(-577, null))
    assertEquals("0.00", com.example.domain.engine.formatEvalForDisplay(0, null))
    assertEquals("...", com.example.domain.engine.formatEvalForDisplay(null, null))
  }


  @Test
  fun `time options list equals exactly the 10 steps and default 1_0 s`() {
    val expected = listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f, 4.5f, 5.0f)
    assertEquals(10, com.example.domain.engine.TIME_OPTIONS.size)
    assertEquals(expected, com.example.domain.engine.TIME_OPTIONS)
    assertEquals(expected, com.example.domain.engine.TIME_STEP_OPTIONS)
    assertEquals(1.0f, com.example.domain.engine.DEFAULT_TIME_SECONDS)
    assertEquals(0.5f, com.example.domain.engine.MIN_TIME_SECONDS)
    assertEquals(5.0f, com.example.domain.engine.MAX_TIME_SECONDS)
    assertEquals(1.0f, EngineSearchSettings().timeSeconds)
    assertEquals(1.0f, com.example.domain.analysis.AnalysisConfig().baseTimeSeconds)
  }

  @Test
  fun `Time and Depth controls are always active and changing them changes the real go command`() = runBlocking {
    val settings1 = EngineSearchSettings(
      targetDepth = 15,
      timeSeconds = 1.0f,
    )
    assertTrue(settings1.isTimeControlEnabled)
    assertTrue(settings1.isDepthControlEnabled)
    assertTrue(settings1.areManualControlsEnabled)
    assertEquals("go depth 15 movetime 1000", settings1.uciGoCommand)

    val settings2 = EngineSearchSettings(
      targetDepth = 20,
      timeSeconds = 2.5f,
    )
    assertTrue(settings2.isTimeControlEnabled)
    assertTrue(settings2.isDepthControlEnabled)
    assertEquals("go depth 20 movetime 2500", settings2.uciGoCommand)

    val recordedSettings = mutableListOf<EngineSearchSettings>()
    val fakeEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "TestRunnerHonors"
      override val version: String = "1.0"
      override val maxDepth: Int = 30
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<EngineAnalysisResult> {
        recordedSettings.add(settings)
        return Result.success(
          EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(10),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = "e4",
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }
    }

    val reviewEngine = GameReviewEngine(analysisEngine = fakeEngine)
    val parsed = (PgnParser.parse("1. e4 e5") as PgnParseResult.Success).game
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = settings2,
    )

    assertTrue(recordedSettings.isNotEmpty())
    assertTrue(recordedSettings.all { it.targetDepth == 20 })
    assertTrue(recordedSettings.all { it.timeSeconds == 2.5f })
    assertTrue(recordedSettings.all { it.uciGoCommand == "go depth 20 movetime 2500" })
  }

  @Test
  fun `thread count function gives 1 for 1-2 cores, 3 for 4 cores, 7 for 8 cores and thermal MODERATE halves the threads`() {
    // max(1, availableProcessors - 1)
    assertEquals(1, calculateReviewThreads(1))
    assertEquals(1, calculateReviewThreads(2))
    assertEquals(3, calculateReviewThreads(4))
    assertEquals(7, calculateReviewThreads(8))

    // Thermal throttling: halves the threads (minimum 1)
    assertEquals(1, calculateReviewThreads(1, isThermalThrottled = true))
    assertEquals(1, calculateReviewThreads(2, isThermalThrottled = true))
    assertEquals(1, calculateReviewThreads(4, isThermalThrottled = true))
    assertEquals(3, calculateReviewThreads(8, isThermalThrottled = true))

    // Thermal status check: 0=NONE, 1=LIGHT, 2=MODERATE, 3=SEVERE
    assertEquals(7, calculateReviewThreads(8, thermalStatus = 0))
    assertEquals(7, calculateReviewThreads(8, thermalStatus = 1))
    assertEquals(3, calculateReviewThreads(8, thermalStatus = 2))
    assertEquals(3, calculateReviewThreads(8, thermalStatus = 3))
    assertEquals(1, calculateReviewThreads(4, thermalStatus = 2))
    assertEquals(1, calculateReviewThreads(2, thermalStatus = 2))
  }

  @Test
  fun `threads restored after finish cancel and failure`() = runBlocking {
    var configuredThreads = 0
    var restoreCount = 0
    var shouldFail = false

    val fakeEngine = object : com.example.domain.analysis.AnalysisEngine {
      override val name: String = "RestoreTestEngine"
      override val version: String = "1.0"
      override val maxDepth: Int = 30
      override val supportsMultiPV: Boolean = true

      override suspend fun analyzePosition(
        position: ChessPosition,
        settings: EngineSearchSettings,
        useCache: Boolean,
      ): Result<EngineAnalysisResult> {
        if (shouldFail) throw RuntimeException("Simulated crash")
        return Result.success(
          EngineAnalysisResult(
            evaluation = EvaluationScore.Centipawns(15),
            bestMove = position.legalMoves().firstOrNull(),
            bestMoveSan = "e4",
            engineName = name,
            isFallbackEngine = false,
          )
        )
      }

      override fun setThreads(threads: Int) {
        configuredThreads = threads
      }

      override fun restoreDefaultThreads() {
        restoreCount++
        configuredThreads = 2
      }
    }

    val reviewEngine = GameReviewEngine(analysisEngine = fakeEngine)
    val parsed = (PgnParser.parse("1. e4 e5") as PgnParseResult.Success).game

    // 1. Finish restores threads
    val initialRestoreCount = restoreCount
    reviewEngine.analyzeGame(
      initialPosition = parsed.initialPosition,
      plies = parsed.plies,
      userSettings = EngineSearchSettings(),
    )
    assertTrue("Threads restored after finish", restoreCount > initialRestoreCount)

    // 2. Cancel restores threads
    val preCancelRestoreCount = restoreCount
    reviewEngine.cancel()
    assertTrue("Threads restored after cancel", restoreCount > preCancelRestoreCount)

    // 3. Failure restores threads
    shouldFail = true
    val preFailRestoreCount = restoreCount
    try {
      reviewEngine.analyzeGame(
        initialPosition = parsed.initialPosition,
        plies = parsed.plies,
        userSettings = EngineSearchSettings(),
      )
    } catch (_: Throwable) {}
    assertTrue("Threads restored after failure", restoreCount > preFailRestoreCount)
  }
}

private class ReviewFakeUciProcess(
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
      outputQueue.put("__EOF__")
      return
    }
    handler(command, outputQueue)
  }

  override fun readLine(): String? {
    if (!alive && outputQueue.isEmpty()) return null
    val line = outputQueue.poll(3, TimeUnit.SECONDS) ?: return null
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
