package com.example.domain.engine

import android.content.Context
import android.os.Build
import android.os.PowerManager
import com.example.data.games.SavedGamesRepository
import com.example.domain.analysis.AnalysisConfig
import com.example.domain.analysis.AnalysisEngine
import com.example.domain.analysis.LocalAnalysisEngineAdapter
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.GameReviewSummary
import com.example.domain.chess.GameStatus
import com.example.domain.chess.MoveClassifier
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PlayedPly
import com.example.domain.chess.ReviewClassificationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

enum class GameReviewRunState {
  IDLE,
  RUNNING,
  CANCELLED,
  COMPLETED,
  FALLBACK_UNSUPPORTED,
  FAILED,
}

data class GameReviewProgress(
  val state: GameReviewRunState = GameReviewRunState.IDLE,
  val completedPositions: Int = 0,
  val totalPositions: Int = 0,
  val currentPlyIndex: Int = 0,
  val cacheHits: Int = 0,
  val engineSearchesRun: Int = 0,
  val isFallbackEngine: Boolean = false,
  val errorMessage: String? = null,
  val estimatedSecondsRemaining: Long = 0L,
) {
  val fraction: Float
    get() = if (totalPositions <= 0) {
      0f
    } else {
      (completedPositions.toFloat() / totalPositions.toFloat()).coerceIn(0f, 1f)
    }

  val titleText: String
    get() = "Analyzing $completedPositions of $totalPositions"

  val estimatedTimeRemainingText: String
    get() {
      val sec = estimatedSecondsRemaining
      return when {
        sec <= 0 -> ""
        sec < 60 -> "about 1 min left"
        else -> {
          val mins = (sec + 30) / 60
          "about $mins min left"
        }
      }
    }
}

data class GameReviewExecutionResult(
  val initialEvaluation: EvaluationScore,
  val analyzedPlies: List<PlayedPly>,
  val summary: GameReviewSummary?,
  val positionAnalyses: List<EngineAnalysisResult>,
  val progress: GameReviewProgress,
)

data class ReviewCacheKey(
  val fen: String,
  val targetDepth: Int,
  val moveTimeMillis: Long,
  val multiPv: Int,
)

/**
 * Single-pass game review engine:
 * - Analyzes every position exactly once using `go depth D movetime T` with MultiPV 3.
 * - Stops at whichever comes first: depth D reached, or time T used.
 * - Caches results by (FEN, depth, time, multiPv).
 * - Logs each position analysis as: "POS n depth=<reached> took=<ms>ms".
 */
class GameReviewEngine(
  private val analysisEngine: AnalysisEngine,
  private val context: Context? = null,
  private val savedGamesRepository: SavedGamesRepository? = null,
  private val classificationConfig: ReviewClassificationConfig = MoveClassifier.defaultConfig,
  private val analysisConfig: AnalysisConfig = AnalysisConfig(),
  private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
  constructor(
    localChessEngine: LocalChessEngine,
    context: Context? = null,
    savedGamesRepository: SavedGamesRepository? = null,
    classificationConfig: ReviewClassificationConfig = MoveClassifier.defaultConfig,
    analysisConfig: AnalysisConfig = AnalysisConfig(),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
  ) : this(
    analysisEngine = LocalAnalysisEngineAdapter(localChessEngine),
    context = context,
    savedGamesRepository = savedGamesRepository,
    classificationConfig = classificationConfig,
    analysisConfig = analysisConfig,
    dispatcher = dispatcher,
  )

  private val _progress = MutableStateFlow(GameReviewProgress())
  val progress: StateFlow<GameReviewProgress> = _progress.asStateFlow()

  private var activeJob: Job? = null
  private var lastInitialPosition: ChessPosition? = null
  private var lastPlies: List<PlayedPly> = emptyList()
  private var lastUserSettings: EngineSearchSettings = EngineSearchSettings()
  private var lastEngineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI
  private var lastSavedGameId: String? = null

  private val reviewCache = ConcurrentHashMap<ReviewCacheKey, EngineAnalysisResult>()

  @Volatile
  var lastResult: GameReviewExecutionResult? = null
    private set

  fun startInBackground(
    scope: CoroutineScope,
    initialPosition: ChessPosition,
    plies: List<PlayedPly>,
    userSettings: EngineSearchSettings,
    engineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
    savedGameId: String? = null,
    onProgress: (GameReviewProgress) -> Unit = {},
    onCompleted: (GameReviewExecutionResult) -> Unit = {},
  ): Job {
    activeJob?.cancel()
    lastInitialPosition = initialPosition
    lastPlies = plies
    lastUserSettings = userSettings
    lastEngineType = engineType
    lastSavedGameId = savedGameId

    val job = scope.launch(dispatcher) {
      val result = analyzeGame(
        initialPosition = initialPosition,
        plies = plies,
        userSettings = userSettings,
        engineType = engineType,
        savedGameId = savedGameId,
        onProgress = onProgress,
      )
      onCompleted(result)
    }
    activeJob = job
    return job
  }

  fun cancel() {
    activeJob?.cancel()
    activeJob = null
    val cur = _progress.value
    if (cur.state == GameReviewRunState.RUNNING) {
      _progress.value = cur.copy(state = GameReviewRunState.CANCELLED)
    }
    analysisEngine.restoreDefaultThreads()
  }

  suspend fun resume(
    onProgress: (GameReviewProgress) -> Unit = {},
  ): GameReviewExecutionResult? {
    val initPos = lastInitialPosition ?: return null
    if (lastPlies.isEmpty()) return null
    return analyzeGame(
      initialPosition = initPos,
      plies = lastPlies,
      userSettings = lastUserSettings,
      engineType = lastEngineType,
      savedGameId = lastSavedGameId,
      onProgress = onProgress,
    )
  }

  suspend fun analyzeGame(
    initialPosition: ChessPosition,
    plies: List<PlayedPly>,
    userSettings: EngineSearchSettings,
    engineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
    savedGameId: String? = null,
    allowLimitedEngineForUiTesting: Boolean = false,
    onProgress: (GameReviewProgress) -> Unit = {},
  ): GameReviewExecutionResult = withContext(dispatcher) {
    lastInitialPosition = initialPosition
    lastPlies = plies
    lastUserSettings = userSettings
    lastEngineType = engineType
    lastSavedGameId = savedGameId

    val totalPositions = if (plies.isEmpty()) 0 else plies.size + 1
    if (plies.isEmpty()) {
      val emptyProgress = GameReviewProgress(
        state = GameReviewRunState.COMPLETED,
        completedPositions = 0,
        totalPositions = 0,
      )
      _progress.value = emptyProgress
      onProgress(emptyProgress)
      return@withContext GameReviewExecutionResult(
        initialEvaluation = EvaluationScore.Unavailable,
        analyzedPlies = emptyList(),
        summary = null,
        positionAnalyses = emptyList(),
        progress = emptyProgress,
      )
    }

    if (engineType == EngineTypeOption.BUILT_IN_LOCAL && !allowLimitedEngineForUiTesting) {
      return@withContext buildUnclassifiedFallbackResult(plies, totalPositions, onProgress)
    }

    val positions = ArrayList<ChessPosition>(totalPositions)
    positions.add(initialPosition)
    for (ply in plies) {
      positions.add(ply.positionAfter)
    }

    val startTimeMs = System.currentTimeMillis()
    val availableCores = Runtime.getRuntime().availableProcessors()
    val isThermalThrottled = isThermalModerateOrHigher(context)
    val reviewThreads = calculateReviewThreads(availableCores, isThermalThrottled)
    analysisEngine.setThreads(reviewThreads)

    var cacheHits = 0
    var engineSearches = 0
    var forcedSkippedCount = 0

    val initialProgress = GameReviewProgress(
      state = GameReviewRunState.RUNNING,
      completedPositions = 0,
      totalPositions = totalPositions,
      currentPlyIndex = 0,
    )
    _progress.value = initialProgress
    onProgress(initialProgress)

    try {
      val reviewSettings = userSettings.copy(multiPv = REVIEW_MULTI_PV)
      val positionResults = ArrayList<EngineAnalysisResult>(totalPositions)

      for ((posIdx, position) in positions.withIndex()) {
        coroutineContext.ensureActive()
        val posStartMs = System.currentTimeMillis()

        val cached = lookupCachedResult(position, reviewSettings, requiredMultiPv = REVIEW_MULTI_PV)
        val posAnalysis: EngineAnalysisResult = if (cached != null) {
          cacheHits++
          cached
        } else if (isTerminalPosition(position)) {
          buildTerminalAnalysisResult(position)
        } else if (position.legalMoves().size <= 1) {
          forcedSkippedCount++
          buildSingleLegalMoveAnalysisResult(position)
        } else {
          val searchResult = analysisEngine.analyzePosition(
            position = position,
            settings = reviewSettings,
            useCache = true,
          )
          if (searchResult.isFailure) {
            val err = searchResult.exceptionOrNull()
            val failProgress = GameReviewProgress(
              state = GameReviewRunState.FAILED,
              completedPositions = posIdx,
              totalPositions = totalPositions,
              currentPlyIndex = posIdx,
              errorMessage = err?.message ?: "Engine analysis failed",
            )
            _progress.value = failProgress
            onProgress(failProgress)
            val result = GameReviewExecutionResult(
              initialEvaluation = EvaluationScore.Unavailable,
              analyzedPlies = plies,
              summary = null,
              positionAnalyses = emptyList(),
              progress = failProgress,
            )
            lastResult = result
            return@withContext result
          }
          val posRes = searchResult.getOrThrow()
          if (posRes.fromCache) {
            cacheHits++
          } else {
            engineSearches++
          }
          storeCachedResult(position, posRes, reviewSettings, REVIEW_MULTI_PV)
          posRes
        }

        val posElapsedMs = (System.currentTimeMillis() - posStartMs).coerceAtLeast(0L)
        EngineLog.log("POS ${posIdx + 1} depth=${posAnalysis.depthReached} took=${posElapsedMs}ms")
        positionResults.add(posAnalysis)

        val remainingPos = totalPositions - (posIdx + 1)
        val elapsedMs = (System.currentTimeMillis() - startTimeMs).coerceAtLeast(1L)
        val avgSecPerPos = (elapsedMs / 1000.0) / (posIdx + 1)
        val estSec = (avgSecPerPos * remainingPos).toLong().coerceAtLeast(0L)

        val progressUpdate = GameReviewProgress(
          state = GameReviewRunState.RUNNING,
          completedPositions = posIdx + 1,
          totalPositions = totalPositions,
          currentPlyIndex = posIdx.coerceAtMost(plies.size),
          cacheHits = cacheHits,
          engineSearchesRun = engineSearches,
          estimatedSecondsRemaining = estSec,
        )
        _progress.value = progressUpdate
        onProgress(progressUpdate)
      }

      if (positionResults.any { it.isFallbackEngine } && !allowLimitedEngineForUiTesting) {
        return@withContext buildUnclassifiedFallbackResult(plies, totalPositions, onProgress)
      }

      val initialEval = positionResults.first().evaluation
      val engineName = positionResults.first().engineName

      val populatedPlies = plies.mapIndexed { idx, ply ->
        val beforeAnalysis = positionResults[idx]
        val afterAnalysis = positionResults[idx + 1]
        val continuation = afterAnalysis.multiPvLines.firstOrNull()?.legalMoves?.take(2)
          ?: listOfNotNull(afterAnalysis.bestMove)
        ply.copy(
          evaluationBefore = beforeAnalysis.evaluation,
          evaluation = afterAnalysis.evaluation,
          moveQuality = null,
          reviewClassification = null,
          bestAlternativeSan = beforeAnalysis.bestMoveSan,
          bestAlternativeMove = beforeAnalysis.bestMove,
          multiPvLinesBefore = beforeAnalysis.multiPvLines,
          punishingReplyMove = afterAnalysis.bestMove,
          punishingReplySan = afterAnalysis.bestMoveSan,
          continuationMoves = continuation,
        )
      }

      val hasFallbackAnalysis = positionResults.any { it.isFallbackEngine } || engineType == EngineTypeOption.BUILT_IN_LOCAL
      val reviewSummary = MoveClassifier.buildGameReviewSummary(
        initialEval = initialEval,
        plies = populatedPlies,
        isApproximateFallback = hasFallbackAnalysis,
        engineName = engineName,
        initialPosition = initialPosition,
        context = context,
        enableOpeningBook = true,
        config = classificationConfig,
      )

      if (savedGameId != null && reviewSummary != null) {
        savedGamesRepository?.saveGameReview(savedGameId, reviewSummary)
      }

      val totalDurationSec = (System.currentTimeMillis() - startTimeMs) / 1000.0
      val avgSec = if (totalPositions > 0) totalDurationSec / totalPositions else 0.0
      val logLine = String.format(
        Locale.US,
        "Review Log: total=%d, forced_skipped=%d, total_seconds=%.2fs, avg_seconds_per_pos=%.3fs, threads=%d",
        totalPositions,
        forcedSkippedCount,
        totalDurationSec,
        avgSec,
        availableCores,
      )
      lastReviewLogLine = logLine

      val finalCompletedProgress = GameReviewProgress(
        state = GameReviewRunState.COMPLETED,
        completedPositions = totalPositions,
        totalPositions = totalPositions,
        currentPlyIndex = plies.size,
        cacheHits = cacheHits,
        engineSearchesRun = engineSearches,
        isFallbackEngine = false,
        estimatedSecondsRemaining = 0L,
      )
      _progress.value = finalCompletedProgress
      onProgress(finalCompletedProgress)

      val finalPlies = reviewSummary?.analyzedPlies ?: populatedPlies
      val finalResult = GameReviewExecutionResult(
        initialEvaluation = initialEval,
        analyzedPlies = finalPlies,
        summary = reviewSummary,
        positionAnalyses = positionResults,
        progress = finalCompletedProgress,
      )
      lastResult = finalResult
      finalResult
    } catch (cancel: CancellationException) {
      val cancelledProgress = _progress.value.copy(
        state = GameReviewRunState.CANCELLED,
      )
      _progress.value = cancelledProgress
      onProgress(cancelledProgress)
      throw cancel
    } finally {
      analysisEngine.restoreDefaultThreads()
    }
  }

  private fun lookupCachedResult(
    position: ChessPosition,
    settings: EngineSearchSettings,
    requiredMultiPv: Int,
  ): EngineAnalysisResult? {
    val key = ReviewCacheKey(
      fen = position.toFen(),
      targetDepth = settings.targetDepth,
      moveTimeMillis = settings.moveTimeMillis,
      multiPv = requiredMultiPv,
    )
    return reviewCache[key]?.copy(fromCache = true)
  }

  private fun storeCachedResult(
    position: ChessPosition,
    result: EngineAnalysisResult,
    settings: EngineSearchSettings,
    multiPv: Int,
  ) {
    val key = ReviewCacheKey(
      fen = position.toFen(),
      targetDepth = settings.targetDepth,
      moveTimeMillis = settings.moveTimeMillis,
      multiPv = multiPv,
    )
    reviewCache[key] = result
  }

  private fun isTerminalPosition(position: ChessPosition): Boolean {
    return when (position.gameStatus()) {
      GameStatus.CHECKMATE,
      GameStatus.STALEMATE,
      GameStatus.DRAW_FIFTY_MOVE,
      GameStatus.DRAW_INSUFFICIENT_MATERIAL -> true
      else -> false
    }
  }

  private fun buildTerminalAnalysisResult(position: ChessPosition): EngineAnalysisResult {
    val terminalEval = when (position.gameStatus()) {
      GameStatus.CHECKMATE -> EvaluationScore.MateIn(
        if (position.sideToMove == PieceColor.WHITE) -1 else 1
      )
      else -> EvaluationScore.Centipawns(0)
    }
    return EngineAnalysisResult(
      evaluation = terminalEval,
      bestMove = null,
      bestMoveSan = null,
      engineName = analysisEngine.name,
      isFallbackEngine = false,
      fromCache = true,
    )
  }

  private fun buildSingleLegalMoveAnalysisResult(position: ChessPosition): EngineAnalysisResult {
    val singleMove = position.legalMoves().firstOrNull()
    return EngineAnalysisResult(
      evaluation = EvaluationScore.Centipawns(0),
      bestMove = singleMove,
      bestMoveSan = singleMove?.let { com.example.domain.chess.PgnParser.formatMoveToSan(position, it) },
      engineName = analysisEngine.name,
      isFallbackEngine = false,
      fromCache = true,
    )
  }

  private fun buildUnclassifiedFallbackResult(
    plies: List<PlayedPly>,
    totalPositions: Int,
    onProgress: (GameReviewProgress) -> Unit,
  ): GameReviewExecutionResult {
    val unclassifiedPlies = plies.map { ply ->
      ply.copy(
        moveQuality = null,
        reviewClassification = null,
        isBookMove = false,
        isForcedMove = false,
        moveAccuracy = null,
      )
    }
    val fallbackProgress = GameReviewProgress(
      state = GameReviewRunState.FALLBACK_UNSUPPORTED,
      completedPositions = 0,
      totalPositions = totalPositions,
      currentPlyIndex = 0,
      isFallbackEngine = true,
      errorMessage = EngineAnalysisResult.LIMITED_FALLBACK_WARNING,
    )
    _progress.value = fallbackProgress
    onProgress(fallbackProgress)
    val result = GameReviewExecutionResult(
      initialEvaluation = EvaluationScore.Unavailable,
      analyzedPlies = unclassifiedPlies,
      summary = null,
      positionAnalyses = emptyList(),
      progress = fallbackProgress,
    )
    lastResult = result
    return result
  }

  companion object {
    const val REVIEW_MULTI_PV = 3

    @Volatile
    var lastReviewLogLine: String? = null

    fun calculateReviewThreads(
      availableProcessors: Int,
      isThermalThrottled: Boolean = false,
    ): Int {
      val base = (availableProcessors - 1).coerceAtLeast(1)
      return if (isThermalThrottled) {
        (base / 2).coerceAtLeast(1)
      } else {
        base
      }
    }

    fun calculateReviewThreads(
      availableProcessors: Int,
      thermalStatus: Int,
    ): Int {
      val isThrottled = thermalStatus >= 2 // PowerManager.THERMAL_STATUS_MODERATE
      return calculateReviewThreads(availableProcessors, isThrottled)
    }

    fun isThermalModerateOrHigher(context: Context?): Boolean {
      if (context == null) return false
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
          val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
          val status = pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE
          return status >= PowerManager.THERMAL_STATUS_MODERATE
        } catch (_: Throwable) {
          return false
        }
      }
      return false
    }
  }
}

fun calculateReviewThreads(
  availableProcessors: Int,
  isThermalThrottled: Boolean = false,
): Int = GameReviewEngine.calculateReviewThreads(availableProcessors, isThermalThrottled)

fun calculateReviewThreads(
  availableProcessors: Int,
  thermalStatus: Int,
): Int = GameReviewEngine.calculateReviewThreads(availableProcessors, thermalStatus)

fun isThermalModerateOrHigher(context: Context?): Boolean =
  GameReviewEngine.isThermalModerateOrHigher(context)
