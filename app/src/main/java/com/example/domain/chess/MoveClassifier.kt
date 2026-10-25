package com.example.domain.chess

import android.content.Context
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.PvLine
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Single tunable configuration object for Game Review move classification (`docs/REVIEW_METHOD.md`).
 *
 * Cutoffs use the official Chess.com Expected Points loss table (`0.00`, `0.02`, `0.05`, `0.10`, `0.20`),
 * equivalent to `0%`, `2%`, `5%`, `10%`, and `20%` win-percentage loss from the mover's perspective,
 * combined with Lichess `MateSequence` rules and strict rarity guards for `BRILLIANT` and `GREAT`.
 */
data class ReviewClassificationConfig(
  val bestMaxExpectedPointsLost: Double = 0.005,
  val excellentMaxExpectedPointsLost: Double = 0.02,
  val goodMaxExpectedPointsLost: Double = 0.05,
  val inaccuracyMaxExpectedPointsLost: Double = 0.10,
  val mistakeMaxExpectedPointsLost: Double = 0.20,
  // Result category win% boundaries: LOSING (< 35%), DRAWISH/EQUAL (35%..65%), WINNING (> 65%)
  val losingCategoryMaxWinPercent: Double = 35.0,
  val winningCategoryMinWinPercent: Double = 65.0,
  // Brilliant (!!) rules: best/near-best + real SEE sacrifice + not bad after + not already winning
  val brilliantMaxExpectedPointsLost: Double = 0.015,
  val brilliantMinSeeSacrificeCp: Int = 150,
  val brilliantMinWinPercentAfter: Double = 45.0,
  val brilliantMaxWinPercentBefore: Double = 88.0,
  val brilliantMaxSecondBestWinPercent: Double = 82.0,
  // Great (!) rules: best/near-best + critical (only good move or changes result category) + not obvious recapture
  val greatMaxExpectedPointsLost: Double = 0.01,
  val greatMinWinPercentAfter: Double = 45.0,
  val greatOnlyGoodMoveMinGapWinPercent: Double = 15.0,
  val greatCategoryShiftMinSecondBestGapWinPercent: Double = 10.0,
  // Miss (×) rules: opponent just erred and mover lets the chance go back to equal/unclear
  val missMinOpponentWinPercentLoss: Double = 10.0,
  val missMinMoverWinPercentBefore: Double = 60.0,
  val missMinMoverExpectedPointsLost: Double = 0.10,
  val missMinMoverWinPercentAfter: Double = 28.0,
  val missMaxMoverWinPercentAfter: Double = 62.0,
  // Lichess MateSequence centipawn thresholds (from lila Advice.scala)
  val mateSequenceInaccuracyCpThreshold: Int = 999,
  val mateSequenceMistakeCpThreshold: Int = 700,
)

enum class GameResultCategory {
  LOSING,
  EQUAL,
  WINNING,
}

data class EvalGraphPoint(
  val plyIndex: Int,
  val moveNumber: Int,
  val san: String?,
  val evaluationWhitePerspective: EvaluationScore,
  val whiteCentipawns: Int,
  val whiteWinPercent: Double,
  val classification: ReviewMoveClassification?,
)

data class GameReviewSummary(
  val whiteAccuracy: Double,
  val blackAccuracy: Double,
  val whiteCounts: Map<MoveQuality, Int>,
  val blackCounts: Map<MoveQuality, Int>,
  val analyzedPlies: List<PlayedPly>,
  val isApproximateFallback: Boolean = false,
  val engineName: String = "Stockfish 19",
  val whiteWeightedMeanAccuracy: Double = whiteAccuracy,
  val whiteHarmonicMeanAccuracy: Double = whiteAccuracy,
  val blackWeightedMeanAccuracy: Double = blackAccuracy,
  val blackHarmonicMeanAccuracy: Double = blackAccuracy,
  val whiteClassificationCounts: Map<ReviewMoveClassification, Int> = emptyMap(),
  val blackClassificationCounts: Map<ReviewMoveClassification, Int> = emptyMap(),
  val detectedOpening: OpeningEntry? = null,
  val bookPlyCount: Int = 0,
  val positionEvaluationsWhitePerspective: List<EvaluationScore> = emptyList(),
  val evalGraphPoints: List<EvalGraphPoint> = emptyList(),
) {
  val openingName: String?
    get() = detectedOpening?.let { "${it.eco}: ${it.name}" }

  val keyMoments: List<PlayedPly>
    get() = analyzedPlies.filter {
      it.moveQuality in setOf(
        MoveQuality.BRILLIANT,
        MoveQuality.GREAT,
        MoveQuality.INACCURACY,
        MoveQuality.MISTAKE,
        MoveQuality.MISS,
        MoveQuality.BLUNDER,
      )
    }
}

/**
 * Game Review Move Classification & Accuracy Engine (`docs/REVIEW_METHOD.md`).
 *
 * Implements:
 * 1. Lichess Win% curve (`50 + 50 * (2 / (1 + exp(-0.00368208 * cp)) - 1)`) from mover's POV,
 *    with consistent mate mapping (`100.0%` for forced mate for mover, `0.0%` for forced mate against mover).
 * 2. Lichess per-move accuracy (`103.1668 * exp(-0.04354 * winLoss) - 3.1669`, clamped to `0..100`)
 *    and `lila` game accuracy (average of volatility-weighted mean and harmonic mean over sliding windows
 *    of size `(plies / 10).coerceIn(2, 8)` with weights clamped to `[0.5, 12.0]`, excluding Book and Forced moves).
 * 3. Chess.com Expected Points cutoff table (`0.00`, `0.02`, `0.05`, `0.10`, `0.20`, `1.00`) combined
 *    with single-pass classification (`BOOK`, `FORCED`, `BRILLIANT`, `GREAT`, `BEST`, `EXCELLENT`,
 *    `GOOD`, `MISS`, `INACCURACY`, `MISTAKE`, `BLUNDER`), Static Exchange Evaluation (`SEE`) sacrifice
 *    verification, obvious-recapture filtering, and Lichess `MateSequence` handling.
 */
object MoveClassifier {

  val defaultConfig = ReviewClassificationConfig()

  /**
   * Converts [score] to centipawns from [mover]'s perspective, or `null` if [EvaluationScore.Unavailable].
   */
  fun toMoverCentipawns(score: EvaluationScore, mover: PieceColor): Int? {
    val whiteCp = when (score) {
      EvaluationScore.Unavailable -> return null
      is EvaluationScore.Centipawns -> score.whitePerspectiveCp
      is EvaluationScore.MateIn -> {
        val m = score.whitePerspectiveMoves
        if (m > 0) 10000 - min(m, 50) * 100
        else if (m < 0) -10000 + min(-m, 50) * 100
        else 10000
      }
    }
    return if (mover == PieceColor.WHITE) whiteCp else -whiteCp
  }

  /**
   * Lichess logistic win-percentage formula from centipawns (`mover`'s perspective):
   * `Win% = 50 + 50 * (2 / (1 + exp(-0.00368208 * cp)) - 1)`.
   */
  fun winPercentageFromCentipawns(cp: Int): Double {
    val clamped = cp.coerceIn(-10000, 10000).toDouble()
    return 50.0 + 50.0 * (2.0 / (1.0 + exp(-0.00368208 * clamped)) - 1.0)
  }

  /**
   * Computes expected Win% (`0.0..100.0`) from [mover]'s perspective for any [EvaluationScore].
   * Maps forced mate for [mover] to `100.0%` and forced mate against [mover] to `0.0%` consistently.
   */
  fun winPercentageFromScore(score: EvaluationScore, mover: PieceColor): Double? {
    return when (score) {
      EvaluationScore.Unavailable -> null
      is EvaluationScore.Centipawns -> {
        val moverCp = if (mover == PieceColor.WHITE) score.whitePerspectiveCp else -score.whitePerspectiveCp
        winPercentageFromCentipawns(moverCp)
      }
      is EvaluationScore.MateIn -> {
        val moverMate = if (mover == PieceColor.WHITE) score.whitePerspectiveMoves else -score.whitePerspectiveMoves
        if (moverMate > 0) 100.0 else 0.0
      }
    }
  }

  /**
   * Maps a mover-perspective win percentage into [GameResultCategory] (`LOSING`, `EQUAL`, `WINNING`).
   */
  fun resultCategoryForWinPercent(
    winPercent: Double,
    config: ReviewClassificationConfig = defaultConfig,
  ): GameResultCategory {
    return when {
      winPercent < config.losingCategoryMaxWinPercent -> GameResultCategory.LOSING
      winPercent > config.winningCategoryMinWinPercent -> GameResultCategory.WINNING
      else -> GameResultCategory.EQUAL
    }
  }

  /**
   * Per-move accuracy from win-percentage loss (`0.0..100.0`):
   * `Move accuracy = clamp(103.1668 * exp(-0.04354 * winLoss) - 3.1669, 0.0, 100.0)`.
   *
   * - `winLoss = 0` -> `100.0` (clamped from `99.9999`)
   * - `winLoss = 10` -> `~63.58` (about 64)
   * - `winLoss = 20` -> `~40.02` (about 40)
   * - `winLoss = 30` -> `~24.78` (about 25)
   */
  fun moveAccuracyFromWinLoss(winPercentLoss: Double): Double {
    val loss = max(0.0, winPercentLoss)
    if (loss <= 0.0) return 100.0
    val raw = 103.1668 * exp(-0.04354 * loss) - 3.1669
    return raw.coerceIn(0.0, 100.0)
  }

  /**
   * Population standard deviation matching `scalalib.Maths.standardDeviation` used in `lila`.
   */
  fun standardDeviation(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val mean = values.sum() / values.size
    val variance = values.fold(0.0) { acc, x -> acc + (x - mean).pow(2) } / values.size
    return sqrt(variance)
  }

  /**
   * Harmonic mean matching `scalalib.Maths.harmonicMean` (`size / sum(1 / max(1.0, x))`).
   */
  fun harmonicMean(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val reciprocalSum = values.fold(0.0) { acc, v -> acc + 1.0 / max(1.0, v) }
    if (reciprocalSum <= 0.0) return null
    return values.size / reciprocalSum
  }

  /**
   * Weighted arithmetic mean matching `scalalib.Maths.weightedMean`.
   */
  fun weightedMean(weightedValues: List<Pair<Double, Double>>): Double? {
    if (weightedValues.isEmpty()) return null
    var weightedSum = 0.0
    var totalWeight = 0.0
    for ((value, weight) in weightedValues) {
      weightedSum += value * weight
      totalWeight += weight
    }
    if (totalWeight <= 0.0) return null
    return weightedSum / totalWeight
  }

  /**
   * Computes `lila` sliding-window volatility weights (`AccuracyPercent.scala`):
   * - `windowSize = (numPlies / 10).coerceIn(2, 8)`
   * - `windows = List.fill(windowSize.atMost(allWinPercents.size) - 2)(allWinPercents.take(windowSize)) ::: allWinPercents.sliding(windowSize)`
   * - Each weight is `standardDeviation(window).coerceIn(0.5, 12.0)`.
   */
  fun computeLilaVolatilityWeights(allWhiteWinPercents: List<Double>): List<Double> {
    val numPlies = (allWhiteWinPercents.size - 1).coerceAtLeast(0)
    if (numPlies == 0) return emptyList()
    val windowSize = (numPlies / 10).coerceIn(2, 8)
    val effectiveWindowSize = min(windowSize, allWhiteWinPercents.size)
    val prefixCount = max(0, effectiveWindowSize - 2)
    val firstWindow = allWhiteWinPercents.take(effectiveWindowSize)
    val slidingWindows = allWhiteWinPercents.windowed(
      size = effectiveWindowSize,
      step = 1,
      partialWindows = false,
    )
    val allWindows = List(prefixCount) { firstWindow } + slidingWindows
    return allWindows.take(numPlies).map { window ->
      standardDeviation(window).coerceIn(0.5, 12.0)
    }
  }

  /**
   * Computes the net Static Exchange Evaluation (SEE) in centipawns from the mover's perspective
   * for executing [move] on [positionBefore]:
   * - Positive or zero means the move wins or trades equal material on `move.to`.
   * - Negative (e.g., `<= -150`) means the mover loses material on `move.to` after optimal
   *   least-valuable-attacker recaptures (including x-ray discovered attacks along files, ranks,
   *   and diagonals).
   */
  fun staticExchangeEvaluation(
    positionBefore: ChessPosition,
    move: ChessMove,
  ): Int {
    val mover = positionBefore.sideToMove
    val movingPiece = positionBefore.pieceAt(move.from) ?: return 0
    val directCaptured = positionBefore.pieceAt(move.to)
    val isEnPassant = movingPiece.type == PieceType.PAWN &&
      directCaptured == null &&
      move.from.file != move.to.file &&
      positionBefore.enPassantTarget == move.to

    val capturedValue = when {
      directCaptured != null -> directCaptured.type.centipawnValue
      isEnPassant -> PieceType.PAWN.centipawnValue
      else -> 0
    }

    val board = positionBefore.pieces.toMutableMap()
    board.remove(move.from)
    if (isEnPassant) {
      board.remove(BoardSquare(move.to.file, move.from.rank))
    }
    val placedPiece = if (move.promotion != null) {
      ChessPiece(move.promotion, mover)
    } else {
      movingPiece
    }
    board[move.to] = placedPiece

    val opponentGain = staticExchangeGainOnSquare(
      board = board,
      target = move.to,
      attackerColor = mover.opposite,
    )
    return capturedValue - opponentGain
  }

  /**
   * Computes the maximum static exchange gain (in centipawns, `>= 0`) that [attackerColor] can
   * achieve by initiating a capture sequence on [target] in [board] using least-valuable attackers.
   */
  fun staticExchangeGainOnSquare(
    board: Map<BoardSquare, ChessPiece>,
    target: BoardSquare,
    attackerColor: PieceColor,
  ): Int {
    val victim = board[target] ?: return 0
    val leastAttacker = findLeastValuableAttacker(board, target, attackerColor) ?: return 0
    val (attackerSq, attackerPiece) = leastAttacker

    val nextBoard = board.toMutableMap()
    nextBoard.remove(attackerSq)
    // Handle pawn promotion on the 1st/8th rank during exchange sequence
    val promotedPiece = if (
      attackerPiece.type == PieceType.PAWN &&
      (target.rank == 0 || target.rank == 7)
    ) {
      ChessPiece(PieceType.QUEEN, attackerColor)
    } else {
      attackerPiece
    }
    nextBoard[target] = promotedPiece

    val victimVal = victim.type.centipawnValue
    val promotionDelta = promotedPiece.type.centipawnValue - attackerPiece.type.centipawnValue
    val replyGain = staticExchangeGainOnSquare(
      board = nextBoard,
      target = target,
      attackerColor = attackerColor.opposite,
    )
    return max(0, victimVal + promotionDelta - replyGain)
  }

  private fun findLeastValuableAttacker(
    board: Map<BoardSquare, ChessPiece>,
    target: BoardSquare,
    attackerColor: PieceColor,
  ): Pair<BoardSquare, ChessPiece>? {
    var bestSq: BoardSquare? = null
    var bestPiece: ChessPiece? = null
    var bestValue = Int.MAX_VALUE

    for ((sq, piece) in board) {
      if (piece.color != attackerColor || sq == target) continue
      if (!doesPieceAttackSquare(board, sq, piece, target)) continue
      val value = if (piece.type == PieceType.KING) 20000 else piece.type.centipawnValue
      if (value < bestValue) {
        bestValue = value
        bestSq = sq
        bestPiece = piece
      }
    }
    return if (bestSq != null && bestPiece != null) bestSq to bestPiece else null
  }

  private fun doesPieceAttackSquare(
    board: Map<BoardSquare, ChessPiece>,
    from: BoardSquare,
    piece: ChessPiece,
    target: BoardSquare,
  ): Boolean {
    val df = target.file - from.file
    val dr = target.rank - from.rank
    val absDf = abs(df)
    val absDr = abs(dr)
    return when (piece.type) {
      PieceType.PAWN -> {
        val forward = if (piece.color == PieceColor.WHITE) 1 else -1
        dr == forward && absDf == 1
      }
      PieceType.KNIGHT -> (absDf == 1 && absDr == 2) || (absDf == 2 && absDr == 1)
      PieceType.KING -> absDf <= 1 && absDr <= 1 && (absDf + absDr > 0)
      PieceType.BISHOP -> absDf == absDr && absDf > 0 && isRayUnobstructed(board, from, target)
      PieceType.ROOK -> (df == 0 || dr == 0) && (absDf + absDr > 0) && isRayUnobstructed(board, from, target)
      PieceType.QUEEN -> ((absDf == absDr && absDf > 0) || ((df == 0 || dr == 0) && (absDf + absDr > 0))) &&
        isRayUnobstructed(board, from, target)
    }
  }

  private fun isRayUnobstructed(
    board: Map<BoardSquare, ChessPiece>,
    from: BoardSquare,
    target: BoardSquare,
  ): Boolean {
    val stepF = (target.file - from.file).coerceIn(-1, 1)
    val stepR = (target.rank - from.rank).coerceIn(-1, 1)
    var curF = from.file + stepF
    var curR = from.rank + stepR
    while (curF != target.file || curR != target.rank) {
      if (board.containsKey(BoardSquare(curF, curR))) return false
      curF += stepF
      curR += stepR
    }
    return true
  }

  /**
   * Detects whether [move] in [positionBefore] -> [positionAfter] is a genuine piece sacrifice
   * verified by a Static Exchange Evaluation (`SEE`) check:
   * - Never a promotion (`move.promotion != null` -> `false`).
   * - Never a plain equal or winning trade (`capturedVal >= moverVal` -> `false`).
   * - Direct sacrifice: a non-pawn piece (`Knight`, `Bishop`, `Rook`, `Queen`) moves to [move.to]
   *   where `staticExchangeEvaluation(positionBefore, move) <= -minSeeSacrificeCp` (losing at least
   *   [minSeeSacrificeCp] centipawns on that square via SEE).
   * - Indirect sacrifice: [move] does not capture an equal/valuable piece (`capturedVal < 300`) and
   *   leaves another friendly non-pawn piece (`sq != move.to`) exposed where the opponent's static
   *   exchange gain on `sq` increases from `< minSeeSacrificeCp` before the move to
   *   `>= capturedVal + minSeeSacrificeCp` after the move.
   */
  fun detectPieceSacrifice(
    positionBefore: ChessPosition,
    move: ChessMove,
    positionAfter: ChessPosition,
    minSeeSacrificeCp: Int = defaultConfig.brilliantMinSeeSacrificeCp,
  ): Boolean {
    if (move.promotion != null) return false

    val mover = positionBefore.sideToMove
    val opponent = mover.opposite
    val movingPiece = positionBefore.pieceAt(move.from) ?: return false
    val capturedPiece = positionBefore.pieceAt(move.to)
    val capturedVal = capturedPiece?.type?.centipawnValue ?: 0
    val moverVal = movingPiece.type.centipawnValue

    // 1. Direct sacrifice on move.to verified by Static Exchange Evaluation (SEE)
    if (
      movingPiece.type != PieceType.PAWN &&
      movingPiece.type != PieceType.KING &&
      capturedVal < moverVal
    ) {
      val seeScore = staticExchangeEvaluation(positionBefore, move)
      if (seeScore <= -minSeeSacrificeCp) {
        return true
      }
    }

    // 2. Indirect sacrifice: leaving another friendly non-pawn piece en prise with negative net SEE
    //    (never a plain trade where mover just captured an equal piece elsewhere).
    if (capturedVal >= 300) return false

    for ((sq, piece) in positionAfter.pieces) {
      if (sq == move.to || piece.color != mover) continue
      if (piece.type == PieceType.PAWN || piece.type == PieceType.KING) continue

      val gainBefore = staticExchangeGainOnSquare(positionBefore.pieces, sq, opponent)
      val gainAfter = staticExchangeGainOnSquare(positionAfter.pieces, sq, opponent)
      if (gainBefore < minSeeSacrificeCp && (gainAfter - capturedVal) >= minSeeSacrificeCp) {
        return true
      }
    }

    return false
  }

  /**
   * Detects whether [move] is an obvious recapture on the exact same square where the opponent
   * just captured a piece on the immediately preceding ply.
   */
  fun isObviousRecapture(
    positionBefore: ChessPosition,
    move: ChessMove,
    previousPly: PlayedPly?,
  ): Boolean {
    if (previousPly == null) return false
    val opponentCapturedPiece = previousPly.positionBefore.pieceAt(previousPly.move.to)
    val opponentWasEnPassant = previousPly.positionBefore.pieceAt(previousPly.move.from)?.type == PieceType.PAWN &&
      previousPly.move.from.file != previousPly.move.to.file &&
      opponentCapturedPiece == null
    val opponentJustCaptured = opponentCapturedPiece != null || opponentWasEnPassant
    if (!opponentJustCaptured || previousPly.move.to != move.to) return false

    // If recapture on the same square does not lose material via SEE, it is a routine recapture
    return staticExchangeEvaluation(positionBefore, move) >= -50
  }

  /**
   * Classifies a move in a single deterministic pass according to `docs/REVIEW_METHOD.md` and [config].
   * Returns `null` if [isFallbackEngine] is `true` or either evaluation is [EvaluationScore.Unavailable].
   */
  fun classifyMoveInOnePass(
    mover: PieceColor,
    evalBefore: EvaluationScore,
    evalAfter: EvaluationScore,
    isEngineTopMove: Boolean,
    isBookMove: Boolean = false,
    isForcedMove: Boolean = false,
    isMaterialSacrifice: Boolean = false,
    isObviousRecapture: Boolean = false,
    isPromotionMove: Boolean = false,
    isPlainTrade: Boolean = false,
    isTacticalHighlight: Boolean = false,
    multiPvLinesBefore: List<PvLine> = emptyList(),
    opponentPreviousWinLoss: Double = 0.0,
    isFallbackEngine: Boolean = false,
    config: ReviewClassificationConfig = defaultConfig,
  ): ReviewMoveClassification? {
    if (isFallbackEngine) return null
    if (isBookMove) return ReviewMoveClassification.BOOK
    if (isForcedMove) return ReviewMoveClassification.FORCED

    val winBefore = winPercentageFromScore(evalBefore, mover) ?: return null
    val winAfter = winPercentageFromScore(evalAfter, mover) ?: return null
    val cpBefore = toMoverCentipawns(evalBefore, mover)
    val cpAfter = toMoverCentipawns(evalAfter, mover)

    val winLoss = max(0.0, winBefore - winAfter)
    val expectedPointsLost = winLoss / 100.0

    val pv1Eval = multiPvLinesBefore.firstOrNull { it.multiPvIndex == 1 }?.evaluation ?: evalBefore
    val pv2Eval = multiPvLinesBefore.firstOrNull { it.multiPvIndex == 2 }?.evaluation
    val pv1Win = winPercentageFromScore(pv1Eval, mover) ?: winBefore
    val pv2Win = pv2Eval?.let { winPercentageFromScore(it, mover) }
    val onlyGoodMoveGap = if (pv2Win != null) max(0.0, pv1Win - pv2Win) else 0.0

    val moverMateBefore = (evalBefore as? EvaluationScore.MateIn)?.let {
      if (mover == PieceColor.WHITE) it.whitePerspectiveMoves else -it.whitePerspectiveMoves
    }
    val moverMateAfter = (evalAfter as? EvaluationScore.MateIn)?.let {
      if (mover == PieceColor.WHITE) it.whitePerspectiveMoves else -it.whitePerspectiveMoves
    }

    // 1. Mate Sequence Overrides (from lila Advice.scala: MateCreated / MateLost)
    val lostForcedMate = moverMateBefore != null && moverMateBefore > 0 && (moverMateAfter == null || moverMateAfter <= 0)
    if (lostForcedMate) {
      val nextCp = cpAfter ?: 0
      return when {
        nextCp > config.mateSequenceInaccuracyCpThreshold -> ReviewMoveClassification.INACCURACY
        nextCp > config.mateSequenceMistakeCpThreshold -> ReviewMoveClassification.MISTAKE
        else -> ReviewMoveClassification.BLUNDER
      }
    }

    val allowedForcedMate = (moverMateBefore == null || moverMateBefore >= 0) &&
      moverMateAfter != null && moverMateAfter < 0
    if (allowedForcedMate) {
      val prevCp = cpBefore ?: 0
      return when {
        prevCp < -config.mateSequenceInaccuracyCpThreshold -> ReviewMoveClassification.INACCURACY
        prevCp < -config.mateSequenceMistakeCpThreshold -> ReviewMoveClassification.MISTAKE
        else -> ReviewMoveClassification.BLUNDER
      }
    }

    // 2. Brilliant (!!): best or near-best AND a real good sacrifice found with a static exchange check,
    //    never a plain trade or promotion, the position afterwards not bad, and the mover not already
    //    completely winning.
    val isTopOrNearTopForBrilliant = isEngineTopMove || expectedPointsLost <= config.brilliantMaxExpectedPointsLost
    val notAlreadyCompletelyWinning = winBefore < config.brilliantMaxWinPercentBefore &&
      (pv2Win == null || pv2Win < config.brilliantMaxSecondBestWinPercent)
    if (
      isTopOrNearTopForBrilliant &&
      isMaterialSacrifice &&
      !isPromotionMove &&
      !isPlainTrade &&
      winAfter >= config.brilliantMinWinPercentAfter &&
      notAlreadyCompletelyWinning
    ) {
      return ReviewMoveClassification.BRILLIANT
    }

    // 3. Great (!): best or near-best and critical (the only good move, or it changes the result category),
    //    and NOT an obvious recapture.
    val isBestOrNearBestForGreat = isEngineTopMove || expectedPointsLost <= config.greatMaxExpectedPointsLost
    val categoryBefore = resultCategoryForWinPercent(winBefore, config)
    val categoryAfter = resultCategoryForWinPercent(winAfter, config)
    val categorySecondBest = pv2Win?.let { resultCategoryForWinPercent(it, config) }

    val isOnlyGoodMove = onlyGoodMoveGap >= config.greatOnlyGoodMoveMinGapWinPercent &&
      winAfter >= config.greatMinWinPercentAfter
    val improvesResultCategory = categoryAfter.ordinal > categoryBefore.ordinal &&
      (winAfter - winBefore) >= 12.0
    val preservesCategoryOverAlternatives = categorySecondBest != null &&
      categoryAfter.ordinal > categorySecondBest.ordinal &&
      onlyGoodMoveGap >= config.greatCategoryShiftMinSecondBestGapWinPercent
    val changesResultCategory = improvesResultCategory || preservesCategoryOverAlternatives

    if (
      isBestOrNearBestForGreat &&
      !isObviousRecapture &&
      winAfter >= config.greatMinWinPercentAfter &&
      (isOnlyGoodMove || changesResultCategory)
    ) {
      return ReviewMoveClassification.GREAT
    }

    // 4. Best (★): 0.00 expected points lost or matches Stockfish MultiPV 1 move
    if (isEngineTopMove || expectedPointsLost <= config.bestMaxExpectedPointsLost) {
      return ReviewMoveClassification.BEST
    }

    // 5. Excellent (✓+): (0.00, 0.02] expected points lost
    if (expectedPointsLost <= config.excellentMaxExpectedPointsLost) {
      return ReviewMoveClassification.EXCELLENT
    }

    // 6. Good (✓): (0.02, 0.05] expected points lost
    if (expectedPointsLost <= config.goodMaxExpectedPointsLost) {
      return ReviewMoveClassification.GOOD
    }

    // 7. Miss (×): the opponent just erred (or left a clear tactical shot) and this move lets the chance go,
    //    losing > 0.10 expected points and landing in an equal/non-winning position rather than losing outright.
    val hadWinningOpportunity = winBefore >= config.missMinMoverWinPercentBefore &&
      (opponentPreviousWinLoss >= config.missMinOpponentWinPercentLoss ||
        onlyGoodMoveGap >= config.greatOnlyGoodMoveMinGapWinPercent ||
        (cpBefore != null && cpBefore >= 200))
    if (
      hadWinningOpportunity &&
      expectedPointsLost > config.missMinMoverExpectedPointsLost &&
      winAfter in config.missMinMoverWinPercentAfter..config.missMaxMoverWinPercentAfter
    ) {
      return ReviewMoveClassification.MISS
    }

    // 8. Inaccuracy (?!): (0.05, 0.10] expected points lost
    if (expectedPointsLost <= config.inaccuracyMaxExpectedPointsLost) {
      return ReviewMoveClassification.INACCURACY
    }

    // 9. Mistake (?): (0.10, 0.20] expected points lost
    if (expectedPointsLost <= config.mistakeMaxExpectedPointsLost) {
      return ReviewMoveClassification.MISTAKE
    }

    // 10. Blunder (??): (0.20, 1.00] expected points lost
    return ReviewMoveClassification.BLUNDER
  }

  /**
   * Classifies a move into the 9 badge-backed [MoveQuality] categories (returning `null` for
   * `BOOK`, `FORCED`, `Unavailable`, or when [isFallbackEngine] is `true`).
   */
  fun classifyMove(
    mover: PieceColor,
    evalBefore: EvaluationScore,
    evalAfter: EvaluationScore,
    isEngineTopMove: Boolean,
    isMaterialSacrifice: Boolean = false,
    isObviousRecapture: Boolean = false,
    isPromotionMove: Boolean = false,
    isPlainTrade: Boolean = false,
    isTacticalHighlight: Boolean = false,
    isBookMove: Boolean = false,
    isForcedMove: Boolean = false,
    multiPvLinesBefore: List<PvLine> = emptyList(),
    opponentPreviousWinLoss: Double = 0.0,
    isFallbackEngine: Boolean = false,
    config: ReviewClassificationConfig = defaultConfig,
  ): MoveQuality? {
    return classifyMoveInOnePass(
      mover = mover,
      evalBefore = evalBefore,
      evalAfter = evalAfter,
      isEngineTopMove = isEngineTopMove,
      isBookMove = isBookMove,
      isForcedMove = isForcedMove,
      isMaterialSacrifice = isMaterialSacrifice,
      isObviousRecapture = isObviousRecapture,
      isPromotionMove = isPromotionMove,
      isPlainTrade = isPlainTrade,
      isTacticalHighlight = isTacticalHighlight,
      multiPvLinesBefore = multiPvLinesBefore,
      opponentPreviousWinLoss = opponentPreviousWinLoss,
      isFallbackEngine = isFallbackEngine,
      config = config,
    )?.badgeQuality
  }

  /**
   * Builds the complete [GameReviewSummary] using:
   * - Bundled Lichess opening book (`OpeningBook`) for `BOOK` move detection,
   * - Legal move count (`legalMoves().size == 1`) for `FORCED` move detection,
   * - Single-pass move classification (`classifyMoveInOnePass`) with [config],
   * - `lila` volatility-weighted mean + harmonic mean for White and Black game accuracy (excluding
   *   `BOOK` and `FORCED` moves).
   * - Per-position White-perspective evaluations and `evalGraphPoints`.
   * - If [isApproximateFallback] is `true`, moves are NOT classified (`moveQuality = null`,
   *   `reviewClassification = null`).
   */
  fun buildGameReviewSummary(
    initialEval: EvaluationScore,
    plies: List<PlayedPly>,
    isApproximateFallback: Boolean = false,
    engineName: String = "Stockfish 19",
    initialPosition: ChessPosition? = plies.firstOrNull()?.positionBefore,
    context: Context? = null,
    enableOpeningBook: Boolean = true,
    config: ReviewClassificationConfig = defaultConfig,
  ): GameReviewSummary? {
    if (plies.isEmpty() || plies.any { it.evaluation == EvaluationScore.Unavailable }) {
      return null
    }

    if (isApproximateFallback) {
      val clearedPlies = plies.map { ply ->
        ply.copy(
          moveQuality = null,
          reviewClassification = null,
        )
      }
      return GameReviewSummary(
        whiteAccuracy = 0.0,
        blackAccuracy = 0.0,
        whiteCounts = MoveQuality.entries.associateWith { 0 },
        blackCounts = MoveQuality.entries.associateWith { 0 },
        analyzedPlies = clearedPlies,
        isApproximateFallback = true,
        engineName = engineName,
        whiteClassificationCounts = ReviewMoveClassification.entries.associateWith { 0 },
        blackClassificationCounts = ReviewMoveClassification.entries.associateWith { 0 },
      )
    }

    val startPos = initialPosition ?: plies.first().positionBefore
    val openingAnalysis = if (enableOpeningBook) {
      OpeningBook.analyzeGameOpenings(startPos, plies, context)
    } else {
      GameOpeningAnalysis(null, emptySet(), emptyMap())
    }

    // Build White-perspective evaluations and win% sequence [w_0, w_1, ..., w_N] for lila volatility windowing
    val positionEvaluationsWhite = ArrayList<EvaluationScore>(plies.size + 1)
    positionEvaluationsWhite.add(initialEval)
    for (ply in plies) {
      positionEvaluationsWhite.add(ply.evaluation)
    }

    val initialWhiteWin = winPercentageFromScore(initialEval, PieceColor.WHITE) ?: 50.0
    val allWhiteWinPercents = ArrayList<Double>(plies.size + 1)
    allWhiteWinPercents.add(initialWhiteWin)
    for (ply in plies) {
      val whiteWin = winPercentageFromScore(ply.evaluation, PieceColor.WHITE) ?: 50.0
      allWhiteWinPercents.add(whiteWin)
    }
    val volatilityWeights = computeLilaVolatilityWeights(allWhiteWinPercents)

    val whiteCounts = MoveQuality.entries.associateWith { 0 }.toMutableMap()
    val blackCounts = MoveQuality.entries.associateWith { 0 }.toMutableMap()
    val whiteClassCounts = ReviewMoveClassification.entries.associateWith { 0 }.toMutableMap()
    val blackClassCounts = ReviewMoveClassification.entries.associateWith { 0 }.toMutableMap()

    val whiteWeightedAccuracies = mutableListOf<Pair<Double, Double>>()
    val blackWeightedAccuracies = mutableListOf<Pair<Double, Double>>()

    var prevEval = initialEval
    var prevPlyWinLoss = 0.0
    var prevPly: PlayedPly? = null

    val updatedPlies = plies.mapIndexed { idx, ply ->
      val evalBefore = if (ply.evaluationBefore != EvaluationScore.Unavailable) {
        ply.evaluationBefore
      } else {
        prevEval
      }
      val evalAfter = ply.evaluation
      val winBefore = winPercentageFromScore(evalBefore, ply.color) ?: 50.0
      val winAfter = winPercentageFromScore(evalAfter, ply.color) ?: 50.0
      val winLoss = max(0.0, winBefore - winAfter)
      val moveAcc = moveAccuracyFromWinLoss(winLoss)
      val weight = volatilityWeights.getOrElse(idx) { 0.5 }

      val isBook = ply.isBookMove || (ply.plyIndex in openingAnalysis.bookPlyIndices)
      val isForced = ply.isForcedMove || (ply.positionBefore.legalMoves().size == 1)
      val isTopMove = ply.bestAlternativeMove?.let { it == ply.move }
        ?: (ply.bestAlternativeSan == null || ply.bestAlternativeSan == ply.san)
      val isSacrifice = detectPieceSacrifice(
        positionBefore = ply.positionBefore,
        move = ply.move,
        positionAfter = ply.positionAfter,
        minSeeSacrificeCp = config.brilliantMinSeeSacrificeCp,
      )
      val obviousRecapture = isObviousRecapture(ply.positionBefore, ply.move, prevPly)
      val isPromotion = ply.move.promotion != null
      val movingPieceVal = ply.positionBefore.pieceAt(ply.move.from)?.type?.centipawnValue ?: 0
      val capturedPieceVal = ply.positionBefore.pieceAt(ply.move.to)?.type?.centipawnValue ?: 0
      val isPlainEqualTrade = capturedPieceVal > 0 && abs(capturedPieceVal - movingPieceVal) <= 50
      val isTactical = capturedPieceVal > 0 || ply.positionAfter.isInCheck(ply.color.opposite)

      val classification = ply.reviewClassification ?: classifyMoveInOnePass(
        mover = ply.color,
        evalBefore = evalBefore,
        evalAfter = evalAfter,
        isEngineTopMove = isTopMove,
        isBookMove = isBook,
        isForcedMove = isForced,
        isMaterialSacrifice = isSacrifice,
        isObviousRecapture = obviousRecapture,
        isPromotionMove = isPromotion,
        isPlainTrade = isPlainEqualTrade,
        isTacticalHighlight = isTactical,
        multiPvLinesBefore = ply.multiPvLinesBefore,
        opponentPreviousWinLoss = prevPlyWinLoss,
        isFallbackEngine = false,
        config = config,
      ) ?: ReviewMoveClassification.GOOD

      val quality = ply.moveQuality ?: classification.badgeQuality

      if (ply.color == PieceColor.WHITE) {
        whiteClassCounts[classification] = (whiteClassCounts[classification] ?: 0) + 1
        if (quality != null) {
          whiteCounts[quality] = (whiteCounts[quality] ?: 0) + 1
        }
        if (classification.countsInAccuracy) {
          whiteWeightedAccuracies.add(moveAcc to weight)
        }
      } else {
        blackClassCounts[classification] = (blackClassCounts[classification] ?: 0) + 1
        if (quality != null) {
          blackCounts[quality] = (blackCounts[quality] ?: 0) + 1
        }
        if (classification.countsInAccuracy) {
          blackWeightedAccuracies.add(moveAcc to weight)
        }
      }

      prevEval = evalAfter
      prevPlyWinLoss = winLoss
      prevPly = ply

      ply.copy(
        evaluationBefore = evalBefore,
        moveQuality = quality,
        reviewClassification = classification,
        isBookMove = classification == ReviewMoveClassification.BOOK,
        isForcedMove = classification == ReviewMoveClassification.FORCED,
        winPercentBefore = winBefore,
        winPercentAfter = winAfter,
        winPercentLoss = winLoss,
        moveAccuracy = if (classification.countsInAccuracy) moveAcc else null,
      )
    }

    val evalGraphPoints = ArrayList<EvalGraphPoint>(updatedPlies.size + 1)
    evalGraphPoints.add(
      EvalGraphPoint(
        plyIndex = 0,
        moveNumber = 0,
        san = null,
        evaluationWhitePerspective = initialEval,
        whiteCentipawns = toMoverCentipawns(initialEval, PieceColor.WHITE) ?: 0,
        whiteWinPercent = initialWhiteWin,
        classification = null,
      )
    )
    for (ply in updatedPlies) {
      evalGraphPoints.add(
        EvalGraphPoint(
          plyIndex = ply.plyIndex,
          moveNumber = ply.moveNumber,
          san = ply.san,
          evaluationWhitePerspective = ply.evaluation,
          whiteCentipawns = toMoverCentipawns(ply.evaluation, PieceColor.WHITE) ?: 0,
          whiteWinPercent = winPercentageFromScore(ply.evaluation, PieceColor.WHITE) ?: 50.0,
          classification = ply.reviewClassification,
        )
      )
    }

    val (whiteAvg, whiteWeighted, whiteHarmonic) = computePlayerGameAccuracy(whiteWeightedAccuracies)
    val (blackAvg, blackWeighted, blackHarmonic) = computePlayerGameAccuracy(blackWeightedAccuracies)

    return GameReviewSummary(
      whiteAccuracy = whiteAvg,
      blackAccuracy = blackAvg,
      whiteCounts = whiteCounts,
      blackCounts = blackCounts,
      analyzedPlies = updatedPlies,
      isApproximateFallback = false,
      engineName = engineName,
      whiteWeightedMeanAccuracy = whiteWeighted,
      whiteHarmonicMeanAccuracy = whiteHarmonic,
      blackWeightedMeanAccuracy = blackWeighted,
      blackHarmonicMeanAccuracy = blackHarmonic,
      whiteClassificationCounts = whiteClassCounts,
      blackClassificationCounts = blackClassCounts,
      detectedOpening = openingAnalysis.detectedOpening,
      bookPlyCount = openingAnalysis.bookPlyIndices.size,
      positionEvaluationsWhitePerspective = positionEvaluationsWhite,
      evalGraphPoints = evalGraphPoints,
    )
  }

  private fun computePlayerGameAccuracy(
    weightedAccuracies: List<Pair<Double, Double>>,
  ): Triple<Double, Double, Double> {
    if (weightedAccuracies.isEmpty()) {
      return Triple(100.0, 100.0, 100.0)
    }
    val wMean = weightedMean(weightedAccuracies) ?: 100.0
    val hMean = harmonicMean(weightedAccuracies.map { it.first }) ?: 100.0
    val combined = ((wMean + hMean) / 2.0).coerceIn(0.0, 100.0)
    val roundedCombined = (combined * 10.0).roundToInt() / 10.0
    val roundedW = (wMean * 10.0).roundToInt() / 10.0
    val roundedH = (hMean * 10.0).roundToInt() / 10.0
    return Triple(roundedCombined, roundedW, roundedH)
  }
}
