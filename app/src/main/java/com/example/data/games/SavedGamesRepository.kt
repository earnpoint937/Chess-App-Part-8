package com.example.data.games

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.chess.EvalGraphPoint
import com.example.domain.chess.GameReviewSummary
import com.example.domain.chess.MoveClassifier
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.OpeningEntry
import com.example.domain.chess.ParsedPgnGame
import com.example.domain.chess.PgnParseResult
import com.example.domain.chess.PgnParser
import com.example.domain.chess.PieceColor
import com.example.domain.chess.ReviewMoveClassification
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.PvLine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

enum class SavedGamesFilter {
  ALL_GAMES,
  FAVORITES,
}

data class SavedGame(
  val id: String,
  val rawPgn: String,
  val whitePlayer: String?,
  val blackPlayer: String?,
  val result: String?,
  val date: String?,
  val opening: String?,
  val event: String?,
  val moveCountPly: Int,
  val isFavorite: Boolean = false,
  val inRecentHistory: Boolean = true,
  val importedAtMillis: Long = System.currentTimeMillis(),
  val savedReview: GameReviewSummary? = null,
) {
  /**
   * Builds a clean, honest title from available PGN metadata without inventing missing names.
   */
  val displayTitle: String
    get() = when {
      whitePlayer != null && blackPlayer != null -> "$whitePlayer vs $blackPlayer"
      whitePlayer != null -> whitePlayer
      blackPlayer != null -> blackPlayer
      opening != null -> opening
      event != null -> event
      else -> {
        val fullMoves = (moveCountPly + 1) / 2
        "Game ($fullMoves ${if (fullMoves == 1) "move" else "moves"})"
      }
    }

  /**
   * Builds a secondary metadata line containing only real non-null fields from the PGN.
   */
  val displaySubtitle: String?
    get() {
      val parts = mutableListOf<String>()
      if (result != null) parts.add(result)
      if (opening != null && displayTitle != opening) parts.add(opening)
      if (date != null) parts.add(date)
      if (parts.isEmpty() && (whitePlayer != null || blackPlayer != null)) {
        val fullMoves = (moveCountPly + 1) / 2
        parts.add("$fullMoves ${if (fullMoves == 1) "move" else "moves"}")
      }
      return if (parts.isEmpty()) null else parts.joinToString(" • ")
    }
}

class SavedGamesRepository(context: Context? = null) {
  private val prefs: SharedPreferences? =
    context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _games = MutableStateFlow(loadGamesFromStorage())
  val games: StateFlow<List<SavedGame>> = _games.asStateFlow()

  fun recordImportedGame(parsed: ParsedPgnGame): SavedGame {
    val gameId = computeGameId(parsed.rawPgn)
    val currentList = _games.value.toMutableList()
    val existingIndex = currentList.indexOfFirst { it.id == gameId }
    val now = System.currentTimeMillis()

    val savedGame = if (existingIndex >= 0) {
      val existing = currentList.removeAt(existingIndex)
      existing.copy(
        rawPgn = parsed.rawPgn,
        whitePlayer = parsed.whitePlayer,
        blackPlayer = parsed.blackPlayer,
        result = parsed.result,
        date = parsed.date,
        opening = parsed.opening ?: existing.opening,
        event = parsed.event,
        moveCountPly = parsed.plies.size,
        inRecentHistory = true,
        importedAtMillis = now,
      )
    } else {
      SavedGame(
        id = gameId,
        rawPgn = parsed.rawPgn,
        whitePlayer = parsed.whitePlayer,
        blackPlayer = parsed.blackPlayer,
        result = parsed.result,
        date = parsed.date,
        opening = parsed.opening,
        event = parsed.event,
        moveCountPly = parsed.plies.size,
        isFavorite = false,
        inRecentHistory = true,
        importedAtMillis = now,
        savedReview = null,
      )
    }

    currentList.add(0, savedGame)
    persistAndEmit(currentList)
    return savedGame
  }

  /**
   * Saves a finished [GameReviewSummary] with the saved game identified by [gameId].
   */
  fun saveGameReview(gameId: String, reviewSummary: GameReviewSummary): SavedGame? {
    var updatedTarget: SavedGame? = null
    val updated = _games.value.map { game ->
      if (game.id != gameId) {
        game
      } else {
        val detectedOpeningLabel = reviewSummary.openingName
        val nextGame = game.copy(
          opening = game.opening ?: detectedOpeningLabel,
          savedReview = reviewSummary,
        )
        updatedTarget = nextGame
        nextGame
      }
    }
    if (updatedTarget != null) {
      persistAndEmit(updated)
    }
    return updatedTarget
  }

  fun getSavedGame(gameId: String): SavedGame? {
    return _games.value.firstOrNull { it.id == gameId }
  }

  fun toggleFavorite(gameId: String) {
    val updated = _games.value.mapNotNull { game ->
      if (game.id != gameId) {
        game
      } else {
        val nextFav = !game.isFavorite
        if (!nextFav && !game.inRecentHistory) {
          null
        } else {
          game.copy(isFavorite = nextFav)
        }
      }
    }
    persistAndEmit(updated)
  }

  /**
   * Removes a game from the ordinary recent-history list while preserving it in Favorites
   * if it is currently marked as a favorite.
   */
  fun removeFromRecentHistory(gameId: String) {
    val updated = _games.value.mapNotNull { game ->
      if (game.id != gameId) {
        game
      } else if (game.isFavorite) {
        game.copy(inRecentHistory = false)
      } else {
        null
      }
    }
    persistAndEmit(updated)
  }

  /**
   * Permanently deletes a game from both Recent Games and Favorites.
   */
  fun deleteGameEverywhere(gameId: String) {
    val updated = _games.value.filterNot { it.id == gameId }
    persistAndEmit(updated)
  }

  private fun persistAndEmit(list: List<SavedGame>) {
    if (prefs != null) {
      val array = JSONArray()
      for (game in list) {
        val obj = JSONObject().apply {
          put("id", game.id)
          put("rawPgn", game.rawPgn)
          if (game.whitePlayer != null) put("whitePlayer", game.whitePlayer)
          if (game.blackPlayer != null) put("blackPlayer", game.blackPlayer)
          if (game.result != null) put("result", game.result)
          if (game.date != null) put("date", game.date)
          if (game.opening != null) put("opening", game.opening)
          if (game.event != null) put("event", game.event)
          put("moveCountPly", game.moveCountPly)
          put("isFavorite", game.isFavorite)
          put("inRecentHistory", game.inRecentHistory)
          put("importedAtMillis", game.importedAtMillis)
          if (game.savedReview != null) {
            put("savedReview", serializeReviewSummary(game.savedReview))
          }
        }
        array.put(obj)
      }
      prefs.edit().putString(KEY_SAVED_GAMES_JSON, array.toString()).apply()
    }
    _games.value = list
  }

  private fun loadGamesFromStorage(): List<SavedGame> {
    val rawJson = prefs?.getString(KEY_SAVED_GAMES_JSON, null) ?: return emptyList()
    return try {
      val array = JSONArray(rawJson)
      val list = mutableListOf<SavedGame>()
      for (i in 0 until array.length()) {
        val obj = array.getJSONObject(i)
        val rawPgn = obj.getString("rawPgn")
        val reviewObj = obj.optJSONObject("savedReview")
        val savedReview = if (reviewObj != null) {
          deserializeReviewSummary(rawPgn, reviewObj)
        } else {
          null
        }
        list.add(
          SavedGame(
            id = obj.getString("id"),
            rawPgn = rawPgn,
            whitePlayer = obj.optStringOrNull("whitePlayer"),
            blackPlayer = obj.optStringOrNull("blackPlayer"),
            result = obj.optStringOrNull("result"),
            date = obj.optStringOrNull("date"),
            opening = obj.optStringOrNull("opening"),
            event = obj.optStringOrNull("event"),
            moveCountPly = obj.optInt("moveCountPly", 0),
            isFavorite = obj.optBoolean("isFavorite", false),
            inRecentHistory = obj.optBoolean("inRecentHistory", true),
            importedAtMillis = obj.optLong("importedAtMillis", 0L),
            savedReview = savedReview,
          )
        )
      }
      list
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun serializeReviewSummary(summary: GameReviewSummary): JSONObject {
    return JSONObject().apply {
      put("whiteAccuracy", summary.whiteAccuracy)
      put("blackAccuracy", summary.blackAccuracy)
      put("whiteWeightedMeanAccuracy", summary.whiteWeightedMeanAccuracy)
      put("whiteHarmonicMeanAccuracy", summary.whiteHarmonicMeanAccuracy)
      put("blackWeightedMeanAccuracy", summary.blackWeightedMeanAccuracy)
      put("blackHarmonicMeanAccuracy", summary.blackHarmonicMeanAccuracy)
      put("isApproximateFallback", summary.isApproximateFallback)
      put("engineName", summary.engineName)
      put("bookPlyCount", summary.bookPlyCount)
      if (summary.detectedOpening != null) {
        put(
          "detectedOpening",
          JSONObject().apply {
            put("eco", summary.detectedOpening.eco)
            put("name", summary.detectedOpening.name)
            put("pgn", summary.detectedOpening.pgn)
            put("uciMoves", JSONArray(summary.detectedOpening.uciMoves))
            put("epd", summary.detectedOpening.epd)
          },
        )
      }
      val posEvalsArray = JSONArray()
      for (eval in summary.positionEvaluationsWhitePerspective) {
        posEvalsArray.put(serializeEval(eval))
      }
      put("positionEvaluationsWhitePerspective", posEvalsArray)

      val pliesArray = JSONArray()
      for (ply in summary.analyzedPlies) {
        val plyObj = JSONObject().apply {
          put("plyIndex", ply.plyIndex)
          put("evaluationBefore", serializeEval(ply.evaluationBefore))
          put("evaluation", serializeEval(ply.evaluation))
          if (ply.moveQuality != null) put("moveQuality", ply.moveQuality.name)
          if (ply.reviewClassification != null) put("reviewClassification", ply.reviewClassification.name)
          put("isBookMove", ply.isBookMove)
          put("isForcedMove", ply.isForcedMove)
          if (ply.winPercentBefore != null) put("winPercentBefore", ply.winPercentBefore)
          if (ply.winPercentAfter != null) put("winPercentAfter", ply.winPercentAfter)
          if (ply.winPercentLoss != null) put("winPercentLoss", ply.winPercentLoss)
          if (ply.moveAccuracy != null) put("moveAccuracy", ply.moveAccuracy)
          if (ply.bestAlternativeSan != null) put("bestAlternativeSan", ply.bestAlternativeSan)
          if (ply.bestAlternativeMove != null) put("bestAlternativeMoveUci", ply.bestAlternativeMove.toUciString())
          val pvArray = JSONArray()
          for (pv in ply.multiPvLinesBefore) {
            pvArray.put(
              JSONObject().apply {
                put("multiPvIndex", pv.multiPvIndex)
                put("depth", pv.depth)
                if (pv.selectiveDepth != null) put("selectiveDepth", pv.selectiveDepth)
                put("evaluation", serializeEval(pv.evaluation))
                put("uciMoves", JSONArray(pv.uciMoves))
                put("sanMoves", JSONArray(pv.sanMoves))
              }
            )
          }
          put("multiPvLinesBefore", pvArray)
        }
        pliesArray.put(plyObj)
      }
      put("analyzedPlies", pliesArray)
    }
  }

  private fun deserializeReviewSummary(rawPgn: String, obj: JSONObject): GameReviewSummary? {
    val parsed = (PgnParser.parse(rawPgn) as? PgnParseResult.Success)?.game ?: return null
    val pliesJson = obj.optJSONArray("analyzedPlies") ?: return null
    if (pliesJson.length() != parsed.plies.size) return null

    val whiteCounts = MoveQuality.entries.associateWith { 0 }.toMutableMap()
    val blackCounts = MoveQuality.entries.associateWith { 0 }.toMutableMap()
    val whiteClassCounts = ReviewMoveClassification.entries.associateWith { 0 }.toMutableMap()
    val blackClassCounts = ReviewMoveClassification.entries.associateWith { 0 }.toMutableMap()

    val restoredPlies = parsed.plies.mapIndexed { idx, basePly ->
      val pObj = pliesJson.getJSONObject(idx)
      val evalBefore = deserializeEval(pObj.optJSONObject("evaluationBefore"))
      val evalAfter = deserializeEval(pObj.optJSONObject("evaluation"))
      val quality = pObj.optStringOrNull("moveQuality")?.let {
        runCatching { MoveQuality.valueOf(it) }.getOrNull()
      }
      val classification = pObj.optStringOrNull("reviewClassification")?.let {
        runCatching { ReviewMoveClassification.valueOf(it) }.getOrNull()
      }
      val bestMoveUci = pObj.optStringOrNull("bestAlternativeMoveUci")
      val bestMove = bestMoveUci?.let { uci ->
        basePly.positionBefore.legalMoves().firstOrNull { it.toUciString() == uci }
      }
      val pvLines = mutableListOf<PvLine>()
      val pvArray = pObj.optJSONArray("multiPvLinesBefore")
      if (pvArray != null) {
        for (k in 0 until pvArray.length()) {
          val pvObj = pvArray.getJSONObject(k)
          val uciList = mutableListOf<String>()
          val uciArr = pvObj.optJSONArray("uciMoves")
          if (uciArr != null) {
            for (m in 0 until uciArr.length()) uciList.add(uciArr.getString(m))
          }
          val sanList = mutableListOf<String>()
          val sanArr = pvObj.optJSONArray("sanMoves")
          if (sanArr != null) {
            for (m in 0 until sanArr.length()) sanList.add(sanArr.getString(m))
          }
          pvLines.add(
            PvLine(
              multiPvIndex = pvObj.optInt("multiPvIndex", k + 1),
              depth = pvObj.optInt("depth", 0),
              selectiveDepth = if (pvObj.has("selectiveDepth")) pvObj.optInt("selectiveDepth") else null,
              evaluation = deserializeEval(pvObj.optJSONObject("evaluation")),
              uciMoves = uciList,
              sanMoves = sanList,
            )
          )
        }
      }

      if (basePly.color == PieceColor.WHITE) {
        if (quality != null) whiteCounts[quality] = (whiteCounts[quality] ?: 0) + 1
        if (classification != null) whiteClassCounts[classification] = (whiteClassCounts[classification] ?: 0) + 1
      } else {
        if (quality != null) blackCounts[quality] = (blackCounts[quality] ?: 0) + 1
        if (classification != null) blackClassCounts[classification] = (blackClassCounts[classification] ?: 0) + 1
      }

      basePly.copy(
        evaluationBefore = evalBefore,
        evaluation = evalAfter,
        moveQuality = quality,
        reviewClassification = classification,
        isBookMove = pObj.optBoolean("isBookMove", false),
        isForcedMove = pObj.optBoolean("isForcedMove", false),
        winPercentBefore = if (pObj.has("winPercentBefore")) pObj.optDouble("winPercentBefore") else null,
        winPercentAfter = if (pObj.has("winPercentAfter")) pObj.optDouble("winPercentAfter") else null,
        winPercentLoss = if (pObj.has("winPercentLoss")) pObj.optDouble("winPercentLoss") else null,
        moveAccuracy = if (pObj.has("moveAccuracy")) pObj.optDouble("moveAccuracy") else null,
        bestAlternativeSan = pObj.optStringOrNull("bestAlternativeSan"),
        bestAlternativeMove = bestMove,
        multiPvLinesBefore = pvLines,
      )
    }

    val openingObj = obj.optJSONObject("detectedOpening")
    val detectedOpening = if (openingObj != null) {
      val uciMovesList = mutableListOf<String>()
      val uciMovesArr = openingObj.optJSONArray("uciMoves")
      if (uciMovesArr != null) {
        for (m in 0 until uciMovesArr.length()) uciMovesList.add(uciMovesArr.getString(m))
      }
      OpeningEntry(
        eco = openingObj.optString("eco", ""),
        name = openingObj.optString("name", ""),
        pgn = openingObj.optString("pgn", ""),
        uciMoves = uciMovesList,
        epd = openingObj.optString("epd", ""),
      )
    } else {
      null
    }

    val posEvals = mutableListOf<EvaluationScore>()
    val posEvalsArr = obj.optJSONArray("positionEvaluationsWhitePerspective")
    if (posEvalsArr != null) {
      for (i in 0 until posEvalsArr.length()) {
        posEvals.add(deserializeEval(posEvalsArr.optJSONObject(i)))
      }
    } else if (restoredPlies.isNotEmpty()) {
      posEvals.add(restoredPlies.first().evaluationBefore)
      for (p in restoredPlies) posEvals.add(p.evaluation)
    }

    val initialEval = posEvals.firstOrNull() ?: EvaluationScore.Centipawns(15)
    val evalGraphPoints = ArrayList<EvalGraphPoint>(restoredPlies.size + 1)
    evalGraphPoints.add(
      EvalGraphPoint(
        plyIndex = 0,
        moveNumber = 0,
        san = null,
        evaluationWhitePerspective = initialEval,
        whiteCentipawns = MoveClassifier.toMoverCentipawns(initialEval, PieceColor.WHITE) ?: 0,
        whiteWinPercent = MoveClassifier.winPercentageFromScore(initialEval, PieceColor.WHITE) ?: 50.0,
        classification = null,
      )
    )
    for (ply in restoredPlies) {
      evalGraphPoints.add(
        EvalGraphPoint(
          plyIndex = ply.plyIndex,
          moveNumber = ply.moveNumber,
          san = ply.san,
          evaluationWhitePerspective = ply.evaluation,
          whiteCentipawns = MoveClassifier.toMoverCentipawns(ply.evaluation, PieceColor.WHITE) ?: 0,
          whiteWinPercent = MoveClassifier.winPercentageFromScore(ply.evaluation, PieceColor.WHITE) ?: 50.0,
          classification = ply.reviewClassification,
        )
      )
    }

    val whiteAcc = obj.optDouble("whiteAccuracy", 0.0)
    val blackAcc = obj.optDouble("blackAccuracy", 0.0)

    return GameReviewSummary(
      whiteAccuracy = whiteAcc,
      blackAccuracy = blackAcc,
      whiteCounts = whiteCounts,
      blackCounts = blackCounts,
      analyzedPlies = restoredPlies,
      isApproximateFallback = obj.optBoolean("isApproximateFallback", false),
      engineName = obj.optString("engineName", "Stockfish 19"),
      whiteWeightedMeanAccuracy = obj.optDouble("whiteWeightedMeanAccuracy", whiteAcc),
      whiteHarmonicMeanAccuracy = obj.optDouble("whiteHarmonicMeanAccuracy", whiteAcc),
      blackWeightedMeanAccuracy = obj.optDouble("blackWeightedMeanAccuracy", blackAcc),
      blackHarmonicMeanAccuracy = obj.optDouble("blackHarmonicMeanAccuracy", blackAcc),
      whiteClassificationCounts = whiteClassCounts,
      blackClassificationCounts = blackClassCounts,
      detectedOpening = detectedOpening,
      bookPlyCount = obj.optInt("bookPlyCount", 0),
      positionEvaluationsWhitePerspective = posEvals,
      evalGraphPoints = evalGraphPoints,
    )
  }

  private fun serializeEval(eval: EvaluationScore): JSONObject {
    return JSONObject().apply {
      when (eval) {
        EvaluationScore.Unavailable -> put("type", "unavailable")
        is EvaluationScore.Centipawns -> {
          put("type", "cp")
          put("value", eval.whitePerspectiveCp)
        }
        is EvaluationScore.MateIn -> {
          put("type", "mate")
          put("value", eval.whitePerspectiveMoves)
        }
      }
    }
  }

  private fun deserializeEval(obj: JSONObject?): EvaluationScore {
    if (obj == null) return EvaluationScore.Unavailable
    return when (obj.optString("type")) {
      "cp" -> EvaluationScore.Centipawns(obj.optInt("value", 0))
      "mate" -> EvaluationScore.MateIn(obj.optInt("value", 0))
      else -> EvaluationScore.Unavailable
    }
  }

  private fun JSONObject.optStringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val v = optString(key, "").trim()
    return v.ifEmpty { null }
  }

  private fun computeGameId(rawPgn: String): String {
    val normalized = rawPgn.trim().replace("\r\n", "\n")
    val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray())
    return digest.take(8).joinToString("") { "%02x".format(it) }
  }

  companion object {
    const val PREFS_NAME = "chess_analysis_saved_games"
    private const val KEY_SAVED_GAMES_JSON = "saved_games_json"
  }
}
