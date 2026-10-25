package com.example.domain.chess

import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EvaluationScore
import java.util.Locale
import kotlin.math.max

/**
 * Generates the compact plain-text debug export of full game reviews.
 * Format:
 * - Header lines: White (and Elo), Black (and Elo), Result, Engine, Settings (time, depth, MultiPV)
 * - Ply lines (tab-separated, 17 columns):
 *   1. ply number
 *   2. side (W/B)
 *   3. SAN of the played move
 *   4. our label
 *   5. label reason code (BEST_MATCH, LOSS_BAND, MISS_RULE, BRILLIANT_RULE, GREAT_RULE, BOOK, FORCED)
 *   6. best move SAN
 *   7. RAW eval before the played move as centipawns or mate distance (white's view, e.g. 35 or M3 or -M5)
 *   8. RAW eval after the played move (same format)
 *   9. win% before (mover's view)
 *   10. win% after (mover's view)
 *   11. win% loss
 *   12. RAW eval of the best move ("-" if not analyzed)
 *   13. RAW eval of the second-best move ("-" if not analyzed)
 *   14. depth reached
 *   15. opponent's previous-move win% loss
 *   16. sacrifice flag (net material change for the mover after the capture exchange, or "-")
 *   17. forced-mate-available flag (yes/no)
 */
object GameReviewExporter {

  fun formatRawEval(score: EvaluationScore?): String = when (score) {
    null, EvaluationScore.Unavailable -> "-"
    is EvaluationScore.Centipawns -> score.whitePerspectiveCp.toString()
    is EvaluationScore.MateIn -> {
      val m = score.whitePerspectiveMoves
      if (m >= 0) "M$m" else "-M${-m}"
    }
  }

  fun determineReasonCode(ply: PlayedPly): String {
    val classification = ply.reviewClassification
    return when {
      ply.isBookMove || classification == ReviewMoveClassification.BOOK || ply.moveQuality == MoveQuality.BOOK -> "BOOK"
      ply.isForcedMove || classification == ReviewMoveClassification.FORCED -> "FORCED"
      classification == ReviewMoveClassification.BRILLIANT || ply.moveQuality == MoveQuality.BRILLIANT -> "BRILLIANT_RULE"
      classification == ReviewMoveClassification.GREAT || ply.moveQuality == MoveQuality.GREAT -> "GREAT_RULE"
      classification == ReviewMoveClassification.MISS || ply.moveQuality == MoveQuality.MISS -> "MISS_RULE"
      classification == ReviewMoveClassification.BEST || ply.moveQuality == MoveQuality.BEST -> "BEST_MATCH"
      else -> "LOSS_BAND"
    }
  }

  fun exportReviewData(
    whitePlayer: String?,
    whiteElo: String?,
    blackPlayer: String?,
    blackElo: String?,
    result: String?,
    engineName: String?,
    searchSettings: EngineSearchSettings?,
    plies: List<PlayedPly>,
    reviewSummary: GameReviewSummary? = null,
  ): String {
    val lines = mutableListOf<String>()

    // 1. Header lines
    val whiteName = whitePlayer?.takeIf { it.isNotBlank() } ?: "White"
    val whiteHeader = if (!whiteElo.isNullOrBlank()) "White: $whiteName ($whiteElo)" else "White: $whiteName"
    lines.add(whiteHeader)

    val blackName = blackPlayer?.takeIf { it.isNotBlank() } ?: "Black"
    val blackHeader = if (!blackElo.isNullOrBlank()) "Black: $blackName ($blackElo)" else "Black: $blackName"
    lines.add(blackHeader)

    val res = result?.takeIf { it.isNotBlank() } ?: "*"
    lines.add("Result: $res")

    val engine = reviewSummary?.engineName ?: engineName ?: "Stockfish 19"
    lines.add("Engine: $engine")

    val timeSec = searchSettings?.timeSeconds ?: 1.0f
    val depth = searchSettings?.depth ?: 15
    val timeStr = String.format(Locale.US, "%.1fs", timeSec)
    lines.add("Settings: time per move $timeStr, depth $depth, MultiPV 3")

    // 2. Plies lines
    var prevEval: EvaluationScore = plies.firstOrNull()?.evaluationBefore?.takeIf { it != EvaluationScore.Unavailable }
      ?: EvaluationScore.Centipawns(20)
    var prevOpponentWinLoss = 0.0

    for (ply in plies) {
      val evalBefore = ply.evaluationBefore.takeIf { it != EvaluationScore.Unavailable } ?: prevEval
      val evalAfter = ply.evaluation
      val winBefore = ply.winPercentBefore
        ?: MoveClassifier.winPercentageFromScore(evalBefore, ply.color) ?: 50.0
      val winAfter = ply.winPercentAfter
        ?: MoveClassifier.winPercentageFromScore(evalAfter, ply.color) ?: 50.0
      val winLoss = ply.winPercentLoss ?: max(0.0, winBefore - winAfter)

      val reasonCode = determineReasonCode(ply)
      val label = ply.label ?: ply.reviewClassification?.displayName ?: ply.moveQuality?.displayName ?: "Best"
      val bestMoveSan = ply.bestAlternativeSan
        ?: ply.multiPvLinesBefore.firstOrNull { it.multiPvIndex == 1 }?.sanMoves?.firstOrNull()
        ?: ply.san

      val rawEvalBefore = formatRawEval(evalBefore)
      val rawEvalAfter = formatRawEval(evalAfter)

      val bestMoveEval = ply.multiPvLinesBefore.firstOrNull { it.multiPvIndex == 1 }?.evaluation
      val rawEvalBestMove = if (bestMoveEval != null && bestMoveEval != EvaluationScore.Unavailable) {
        formatRawEval(bestMoveEval)
      } else if (reasonCode == "BEST_MATCH" && evalAfter != EvaluationScore.Unavailable) {
        rawEvalAfter
      } else {
        "-"
      }

      val secondBestEval = ply.multiPvLinesBefore.firstOrNull { it.multiPvIndex == 2 }?.evaluation
      val rawEvalSecondBestMove = if (secondBestEval != null && secondBestEval != EvaluationScore.Unavailable) {
        formatRawEval(secondBestEval)
      } else {
        "-"
      }

      val depthReached = ply.multiPvLinesBefore.firstOrNull()?.depth?.takeIf { it > 0 } ?: depth

      val see = MoveClassifier.staticExchangeEvaluation(ply.positionBefore, ply.move)
      val isPieceSac = MoveClassifier.detectPieceSacrifice(ply.positionBefore, ply.move, ply.positionAfter)
      val sacrificeFlag = if (see < 0 || isPieceSac) {
        if (see < 0) see.toString() else "-300"
      } else {
        "-"
      }

      val moverMateBefore = (evalBefore as? EvaluationScore.MateIn)?.let {
        if (ply.color == PieceColor.WHITE) it.whitePerspectiveMoves else -it.whitePerspectiveMoves
      }
      val topPvMate = (ply.multiPvLinesBefore.firstOrNull()?.evaluation as? EvaluationScore.MateIn)?.let {
        if (ply.color == PieceColor.WHITE) it.whitePerspectiveMoves else -it.whitePerspectiveMoves
      }
      val forcedMateAvail = (moverMateBefore != null && moverMateBefore > 0) || (topPvMate != null && topPvMate > 0)
      val forcedMateFlag = if (forcedMateAvail) "yes" else "no"

      val row = listOf(
        ply.plyIndex.toString(),
        if (ply.color == PieceColor.WHITE) "W" else "B",
        ply.san,
        label,
        reasonCode,
        bestMoveSan,
        rawEvalBefore,
        rawEvalAfter,
        String.format(Locale.US, "%.1f", winBefore),
        String.format(Locale.US, "%.1f", winAfter),
        String.format(Locale.US, "%.1f", winLoss),
        rawEvalBestMove,
        rawEvalSecondBestMove,
        depthReached.toString(),
        String.format(Locale.US, "%.1f", prevOpponentWinLoss),
        sacrificeFlag,
        forcedMateFlag,
      ).joinToString("\t")

      lines.add(row)

      prevOpponentWinLoss = winLoss
      if (evalAfter != EvaluationScore.Unavailable) {
        prevEval = evalAfter
      }
    }

    return lines.joinToString("\n")
  }
}
