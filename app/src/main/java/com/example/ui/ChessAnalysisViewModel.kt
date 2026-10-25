package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.games.SavedGame
import com.example.data.games.SavedGamesFilter
import com.example.data.games.SavedGamesRepository
import com.example.data.preferences.AppThemeOption
import com.example.data.preferences.EvaluationBarPosition
import com.example.data.preferences.PreferencesRepository
import com.example.data.preferences.UserPreferences
import com.example.domain.assets.BoardThemeOption
import com.example.domain.assets.PieceSetOption
import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.GameReviewExporter
import com.example.domain.chess.GameReviewSummary
import com.example.domain.chess.MoveClassifier
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.PgnParseResult
import com.example.domain.chess.PgnParser
import com.example.domain.chess.PieceType
import com.example.domain.chess.PlayedPly
import com.example.domain.credits.AnalysisCreditState
import com.example.domain.credits.LocalFallbackRewardedAdProvider
import com.example.domain.credits.RewardedAdOutcome
import com.example.domain.credits.RewardedAdProvider
import com.example.domain.engine.EngineAnalysisResult
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EngineSelfTestResult
import com.example.domain.engine.EngineStatus
import com.example.domain.engine.EngineTypeOption
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.GameReviewEngine
import com.example.domain.engine.GameReviewProgress
import com.example.domain.engine.GameReviewRunState
import com.example.domain.engine.LocalChessEngine
import com.example.domain.engine.SearchLimitsPreset
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class AppScreen {
  HOME,
  ANALYSIS,
  SETTINGS,
  CREDITS,
  GAME_REVIEW,
  REVIEW_BOARD,
}

enum class PgnEntryMode {
  NONE,
  CHOOSE_METHOD,
  PASTE_PGN,
  IMPORT_FILE,
}

data class PendingPromotion(
  val from: BoardSquare,
  val to: BoardSquare,
)

data class ChessAnalysisUiState(
  val screenStack: List<AppScreen> = listOf(AppScreen.HOME),
  val savedGamesFilter: SavedGamesFilter = SavedGamesFilter.ALL_GAMES,
  val gamePendingDelete: SavedGame? = null,
  val pgnEntryMode: PgnEntryMode = PgnEntryMode.NONE,
  val pastedPgnText: String = "",
  val pgnValidationMessage: String? = null,
  val activeSavedGameId: String? = null,
  val activeGameTitle: String? = null,
  val activeGameOpening: String? = null,
  val activeWhitePlayer: String? = null,
  val activeBlackPlayer: String? = null,
  val activeWhiteElo: String? = null,
  val activeBlackElo: String? = null,
  val activeResult: String? = null,
  val activeRawPgn: String? = null,
  val initialPosition: ChessPosition = ChessPosition.standardStartingPosition(),
  val initialPositionEvaluation: EvaluationScore = EvaluationScore.Unavailable,
  val plies: List<PlayedPly> = emptyList(),
  val currentPlyIndex: Int = 0,
  val selectedSquare: BoardSquare? = null,
  val pendingPromotion: PendingPromotion? = null,
  val isBoardFlipped: Boolean = false,
  val bestMoveArrow: ChessMove? = null,
  val showBestMoveArrow: Boolean = false,
  val isViewingBestMoveTakeback: Boolean = false,
  val bestMoveFeedbackMessage: String? = null,
  val isAnalyzingFullGame: Boolean = false,
  val showStockfishUnavailableForReviewPrompt: Boolean = false,
  val engineHintMove: ChessMove? = null,
  val engineHintSan: String? = null,
  val showEngineHint: Boolean = false,
  val isPlaying: Boolean = false,
  val engineStatus: EngineStatus = EngineStatus.Ready(
    engineName = "Stockfish 19",
    statusLabel = "Stockfish 19 ready",
  ),
  val isRunningSelfTest: Boolean = false,
  val selfTestResult: EngineSelfTestResult? = null,
  val showEngineSetupPrompt: Boolean = false,
  val showNoCreditsPrompt: Boolean = false,
  val isGameReviewExpanded: Boolean = false,
  val gameReviewSummary: GameReviewSummary? = null,
  val gameReviewProgress: GameReviewProgress = GameReviewProgress(),
  val credits: AnalysisCreditState = AnalysisCreditState(availableCredits = 1),
) {
  val currentScreen: AppScreen
    get() = screenStack.lastOrNull() ?: AppScreen.HOME

  val currentPosition: ChessPosition
    get() = if (currentPlyIndex <= 0 || plies.isEmpty()) {
      initialPosition
    } else {
      plies[(currentPlyIndex - 1).coerceIn(0, plies.lastIndex)].positionAfter
    }

  val displayedPosition: ChessPosition
    get() = if (isViewingBestMoveTakeback && currentPly != null) {
      currentPly!!.positionBefore
    } else {
      currentPosition
    }

  val currentPly: PlayedPly?
    get() = if (currentPlyIndex <= 0 || plies.isEmpty()) {
      null
    } else {
      plies.getOrNull(currentPlyIndex - 1)
    }

  val currentEvaluation: EvaluationScore
    get() = if (currentPlyIndex <= 0 || plies.isEmpty()) {
      initialPositionEvaluation
    } else {
      currentPly?.evaluation ?: EvaluationScore.Unavailable
    }

  val canNavigateBackward: Boolean
    get() = currentPlyIndex > 0

  val canNavigateForward: Boolean
    get() = currentPlyIndex < plies.size

  val legalDestinationsForSelected: Set<BoardSquare>
    get() {
      val from = selectedSquare ?: return emptySet()
      return currentPosition.legalMoves()
        .asSequence()
        .filter { it.from == from }
        .map { it.to }
        .toSet()
    }
}

class ChessAnalysisViewModel(
  private val preferencesRepository: PreferencesRepository,
  private val savedGamesRepository: SavedGamesRepository,
  private val localChessEngine: LocalChessEngine = LocalChessEngine(),
  private val rewardedAdProvider: RewardedAdProvider = LocalFallbackRewardedAdProvider(),
) : ViewModel() {

  val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
  val savedGames: StateFlow<List<SavedGame>> = savedGamesRepository.games

  private val _uiState = MutableStateFlow(
    ChessAnalysisUiState(
      engineStatus = localChessEngine.resolveStatusForOption(
        preferencesRepository.preferences.value.engineType
      ),
      credits = AnalysisCreditState(
        availableCredits = preferencesRepository.preferences.value.availableCredits,
        freeAllowanceUsed = preferencesRepository.preferences.value.freeAllowanceUsed,
      ),
    )
  )
  val uiState: StateFlow<ChessAnalysisUiState> = _uiState.asStateFlow()

  private var analysisJob: Job? = null
  private var selfTestJob: Job? = null
  private var backgroundShutdownJob: Job? = null
  private var analysisUnlockedForCurrentSession: Boolean = false
  private val gameReviewEngine = GameReviewEngine(
    localChessEngine = localChessEngine,
    savedGamesRepository = savedGamesRepository,
  )

  init {
    localChessEngine.onStatusChanged = { status ->
      _uiState.update { state ->
        if (state.engineStatus !is EngineStatus.Searching) {
          state.copy(engineStatus = status)
        } else {
          state
        }
      }
    }

    viewModelScope.launch {
      preferencesRepository.preferences.collect { prefs ->
        _uiState.update { state ->
          val nextEngineStatus = if (state.engineStatus is EngineStatus.Searching || state.engineStatus is EngineStatus.Preparing) {
            state.engineStatus
          } else {
            localChessEngine.resolveStatusForOption(prefs.engineType)
          }
          state.copy(
            engineStatus = nextEngineStatus,
            credits = state.credits.copy(
              availableCredits = prefs.availableCredits,
              freeAllowanceUsed = prefs.freeAllowanceUsed,
            ),
          )
        }
      }
    }
  }

  fun navigateToSettings() {
    _uiState.update { state ->
      if (state.currentScreen == AppScreen.SETTINGS) {
        state
      } else {
        state.copy(
          screenStack = state.screenStack + AppScreen.SETTINGS,
          showEngineSetupPrompt = false,
          showNoCreditsPrompt = false,
        )
      }
    }
  }

  fun navigateToCredits() {
    _uiState.update { state ->
      if (state.currentScreen == AppScreen.CREDITS) {
        state
      } else {
        state.copy(
          screenStack = state.screenStack + AppScreen.CREDITS,
          showEngineSetupPrompt = false,
          showNoCreditsPrompt = false,
        )
      }
    }
  }

  fun requestRewardedAdCredit() {
    viewModelScope.launch {
      val outcome = rewardedAdProvider.requestRewardedCredit()
      val currentPrefs = preferencesRepository.preferences.value
      when (outcome) {
        RewardedAdOutcome.RewardEarned -> {
          val nextCredits = currentPrefs.availableCredits + 1
          preferencesRepository.updateCredits(nextCredits, currentPrefs.freeAllowanceUsed)
          _uiState.update { state ->
            state.copy(
              showNoCreditsPrompt = false,
              credits = state.credits.copy(
                availableCredits = nextCredits,
                lastStatusMessage = "Earned +1 analysis credit.",
              ),
            )
          }
        }
        is RewardedAdOutcome.FallbackGranted -> {
          val nextCredits = currentPrefs.availableCredits + 1
          preferencesRepository.updateCredits(nextCredits, currentPrefs.freeAllowanceUsed)
          _uiState.update { state ->
            state.copy(
              showNoCreditsPrompt = false,
              credits = state.credits.copy(
                availableCredits = nextCredits,
                lastStatusMessage = outcome.reason,
              ),
            )
          }
        }
        RewardedAdOutcome.UserCancelled -> {
          _uiState.update { state ->
            state.copy(
              credits = state.credits.copy(
                lastStatusMessage = "Rewarded ad request cancelled.",
              ),
            )
          }
        }
      }
    }
  }

  fun startFreshAnalysis() {
    analysisJob?.cancel()
    analysisUnlockedForCurrentSession = false
    localChessEngine.notifyNewGameSession("fresh_${System.nanoTime()}")
    _uiState.update { state ->
      state.copy(
        screenStack = listOf(AppScreen.HOME, AppScreen.ANALYSIS),
        pgnEntryMode = PgnEntryMode.NONE,
        pastedPgnText = "",
        pgnValidationMessage = null,
        activeSavedGameId = null,
        activeGameTitle = null,
        activeGameOpening = null,
        initialPosition = ChessPosition.standardStartingPosition(),
        initialPositionEvaluation = EvaluationScore.Unavailable,
        plies = emptyList(),
        currentPlyIndex = 0,
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showBestMoveArrow = false,
        showEngineSetupPrompt = false,
        showNoCreditsPrompt = false,
        isGameReviewExpanded = false,
        gameReviewSummary = null,
      )
    }
  }

  fun openAnalyzeGameOptions() {
    _uiState.update { state ->
      state.copy(
        pgnEntryMode = PgnEntryMode.CHOOSE_METHOD,
        pgnValidationMessage = null,
      )
    }
  }

  fun selectPastePgnOption() {
    _uiState.update { state ->
      state.copy(
        pgnEntryMode = PgnEntryMode.PASTE_PGN,
        pgnValidationMessage = null,
      )
    }
  }

  fun selectImportPgnFileOption() {
    _uiState.update { state ->
      state.copy(
        pgnEntryMode = PgnEntryMode.IMPORT_FILE,
        pgnValidationMessage = null,
      )
    }
  }

  fun updatePastedPgnText(text: String) {
    _uiState.update { state ->
      state.copy(
        pastedPgnText = text,
        pgnValidationMessage = null,
      )
    }
  }

  fun dismissPgnEntrySheet() {
    _uiState.update { state ->
      state.copy(
        pgnEntryMode = PgnEntryMode.NONE,
        pgnValidationMessage = null,
      )
    }
  }

  fun importPgnText(rawPgn: String = _uiState.value.pastedPgnText): Boolean {
    return when (val result = PgnParser.parse(rawPgn)) {
      is PgnParseResult.Error -> {
        _uiState.update { state ->
          state.copy(pgnValidationMessage = result.message)
        }
        false
      }

      is PgnParseResult.Success -> {
        analysisJob?.cancel()
        gameReviewEngine.cancel()
        fullGameAnalysisJob?.cancel()
        analysisUnlockedForCurrentSession = false
        val parsed = result.game
        val savedGame = savedGamesRepository.recordImportedGame(parsed)
        localChessEngine.notifyNewGameSession(savedGame.id)
        val savedReview = savedGame.savedReview

        val whiteName = parsed.whitePlayer ?: "White"
        val blackName = parsed.blackPlayer ?: "Black"

        if (savedReview != null) {
          // Saved review exists: go straight to the SUMMARY page
          _uiState.update { state ->
            state.copy(
              screenStack = listOf(AppScreen.HOME, AppScreen.ANALYSIS, AppScreen.GAME_REVIEW),
              pgnEntryMode = PgnEntryMode.NONE,
              pastedPgnText = "",
              pgnValidationMessage = null,
              activeSavedGameId = savedGame.id,
              activeGameTitle = savedGame.displayTitle,
              activeGameOpening = parsed.opening ?: savedReview.openingName,
              activeWhitePlayer = whiteName,
              activeBlackPlayer = blackName,
              activeWhiteElo = parsed.whiteElo,
              activeBlackElo = parsed.blackElo,
              activeResult = parsed.result,
              activeRawPgn = parsed.rawPgn,
              initialPosition = parsed.initialPosition,
              initialPositionEvaluation = savedReview.positionEvaluationsWhitePerspective.firstOrNull()
                ?: EvaluationScore.Unavailable,
              plies = savedReview.analyzedPlies,
              currentPlyIndex = 0,
              selectedSquare = null,
              pendingPromotion = null,
              bestMoveArrow = null,
              showBestMoveArrow = false,
              isViewingBestMoveTakeback = false,
              bestMoveFeedbackMessage = null,
              showEngineHint = false,
              showEngineSetupPrompt = false,
              showNoCreditsPrompt = false,
              isAnalyzingFullGame = false,
              showStockfishUnavailableForReviewPrompt = false,
              isGameReviewExpanded = true,
              gameReviewSummary = savedReview,
            )
          }
        } else {
          // Open analysis screen with board shown
          _uiState.update { state ->
            state.copy(
              screenStack = listOf(AppScreen.HOME, AppScreen.ANALYSIS),
              pgnEntryMode = PgnEntryMode.NONE,
              pastedPgnText = "",
              pgnValidationMessage = null,
              activeSavedGameId = savedGame.id,
              activeGameTitle = savedGame.displayTitle,
              activeGameOpening = parsed.opening,
              activeWhitePlayer = whiteName,
              activeBlackPlayer = blackName,
              activeWhiteElo = parsed.whiteElo,
              activeBlackElo = parsed.blackElo,
              activeResult = parsed.result,
              activeRawPgn = parsed.rawPgn,
              initialPosition = parsed.initialPosition,
              initialPositionEvaluation = EvaluationScore.Unavailable,
              plies = parsed.plies,
              currentPlyIndex = 0,
              selectedSquare = null,
              pendingPromotion = null,
              bestMoveArrow = null,
              showBestMoveArrow = false,
              isViewingBestMoveTakeback = false,
              bestMoveFeedbackMessage = null,
              showEngineHint = false,
              showEngineSetupPrompt = false,
              showNoCreditsPrompt = false,
              isGameReviewExpanded = false,
              gameReviewSummary = null,
            )
          }

          // Section 0 & 1 check: Stockfish vs Fallback
          val prefs = preferencesRepository.preferences.value
          val isNative = localChessEngine.isNativeStockfishAvailable()
          val allowFallbackUiTest = prefs.useLimitedEngineForReviewUiTesting

          if (!isNative && !allowFallbackUiTest) {
            // Limited fallback only: show clear message and do nothing silently
            _uiState.update { it.copy(showStockfishUnavailableForReviewPrompt = true) }
          } else {
            // Background whole-game analysis with loading overlay
            runFullGameAnalysisWithOverlay()
          }
        }
        true
      }
    }
  }

  fun openSavedGame(savedGame: SavedGame) {
    val parseResult = PgnParser.parse(savedGame.rawPgn)
    if (parseResult is PgnParseResult.Success) {
      analysisJob?.cancel()
      gameReviewEngine.cancel()
      fullGameAnalysisJob?.cancel()
      analysisUnlockedForCurrentSession = false
      localChessEngine.notifyNewGameSession(savedGame.id)
      val parsed = parseResult.game
      val savedReview = savedGame.savedReview

      val whiteName = savedGame.whitePlayer ?: parsed.whitePlayer ?: "White"
      val blackName = savedGame.blackPlayer ?: parsed.blackPlayer ?: "Black"

      if (savedReview != null) {
        // Saved review exists: go straight to SUMMARY page
        _uiState.update { state ->
          state.copy(
            screenStack = listOf(AppScreen.HOME, AppScreen.ANALYSIS, AppScreen.GAME_REVIEW),
            pgnEntryMode = PgnEntryMode.NONE,
            pgnValidationMessage = null,
            activeSavedGameId = savedGame.id,
            activeGameTitle = savedGame.displayTitle,
            activeGameOpening = parsed.opening ?: savedGame.opening ?: savedReview.openingName,
            activeWhitePlayer = whiteName,
            activeBlackPlayer = blackName,
            activeWhiteElo = parsed.whiteElo,
            activeBlackElo = parsed.blackElo,
            activeResult = savedGame.result ?: parsed.result,
            activeRawPgn = savedGame.rawPgn,
            initialPosition = parsed.initialPosition,
            initialPositionEvaluation = savedReview.positionEvaluationsWhitePerspective.firstOrNull()
              ?: EvaluationScore.Unavailable,
            plies = savedReview.analyzedPlies,
            currentPlyIndex = 0,
            selectedSquare = null,
            pendingPromotion = null,
            bestMoveArrow = null,
            showBestMoveArrow = false,
            isViewingBestMoveTakeback = false,
            bestMoveFeedbackMessage = null,
            showEngineHint = false,
            showEngineSetupPrompt = false,
            showNoCreditsPrompt = false,
            isAnalyzingFullGame = false,
            showStockfishUnavailableForReviewPrompt = false,
            isGameReviewExpanded = true,
            gameReviewSummary = savedReview,
          )
        }
      } else {
        _uiState.update { state ->
          state.copy(
            screenStack = listOf(AppScreen.HOME, AppScreen.ANALYSIS),
            pgnEntryMode = PgnEntryMode.NONE,
            pgnValidationMessage = null,
            activeSavedGameId = savedGame.id,
            activeGameTitle = savedGame.displayTitle,
            activeGameOpening = parsed.opening ?: savedGame.opening,
            activeWhitePlayer = whiteName,
            activeBlackPlayer = blackName,
            activeWhiteElo = parsed.whiteElo,
            activeBlackElo = parsed.blackElo,
            activeResult = savedGame.result ?: parsed.result,
            activeRawPgn = savedGame.rawPgn,
            initialPosition = parsed.initialPosition,
            initialPositionEvaluation = EvaluationScore.Unavailable,
            plies = parsed.plies,
            currentPlyIndex = 0,
            selectedSquare = null,
            pendingPromotion = null,
            bestMoveArrow = null,
            showBestMoveArrow = false,
            isViewingBestMoveTakeback = false,
            bestMoveFeedbackMessage = null,
            showEngineHint = false,
            showEngineSetupPrompt = false,
            showNoCreditsPrompt = false,
            isGameReviewExpanded = false,
            gameReviewSummary = null,
          )
        }
      }
    }
  }

  fun setSavedGamesFilter(filter: SavedGamesFilter) {
    _uiState.update { state ->
      state.copy(savedGamesFilter = filter)
    }
  }

  fun toggleFavorite(gameId: String) {
    savedGamesRepository.toggleFavorite(gameId)
  }

  fun requestDeleteGame(game: SavedGame) {
    _uiState.update { state ->
      state.copy(gamePendingDelete = game)
    }
  }

  fun cancelDeleteGame() {
    _uiState.update { state ->
      state.copy(gamePendingDelete = null)
    }
  }

  fun confirmRemoveFromRecentOnly(gameId: String) {
    savedGamesRepository.removeFromRecentHistory(gameId)
    _uiState.update { state ->
      state.copy(gamePendingDelete = null)
    }
  }

  fun confirmDeleteGameEverywhere(gameId: String) {
    savedGamesRepository.deleteGameEverywhere(gameId)
    _uiState.update { state ->
      state.copy(
        gamePendingDelete = null,
        activeSavedGameId = if (state.activeSavedGameId == gameId) null else state.activeSavedGameId,
      )
    }
  }

  private var playJob: Job? = null
  private var fullGameAnalysisJob: Job? = null

  fun navigateBack(): Boolean {
    stopPlayback()
    val currentStack = _uiState.value.screenStack
    if (currentStack.lastOrNull() == AppScreen.ANALYSIS) {
      analysisJob?.cancel()
    }
    return if (currentStack.size > 1) {
      _uiState.update { state ->
        state.copy(
          screenStack = currentStack.dropLast(1),
          showEngineSetupPrompt = false,
          showNoCreditsPrompt = false,
          pendingPromotion = null,
          isViewingBestMoveTakeback = false,
          bestMoveFeedbackMessage = null,
          showEngineHint = false,
          showBestMoveArrow = false,
          engineStatus = localChessEngine.resolveStatusForOption(
            preferencesRepository.preferences.value.engineType
          ),
        )
      }
      true
    } else {
      false
    }
  }

  fun onAppForegrounded() {
    backgroundShutdownJob?.cancel()
    backgroundShutdownJob = null
  }

  fun onAppBackgrounded() {
    stopPlayback()
    backgroundShutdownJob?.cancel()
    backgroundShutdownJob = viewModelScope.launch {
      delay(BACKGROUND_SHUTDOWN_DELAY_MS)
      analysisJob?.cancel()
      localChessEngine.shutdown()
    }
  }

  override fun onCleared() {
    analysisJob?.cancel()
    selfTestJob?.cancel()
    fullGameAnalysisJob?.cancel()
    backgroundShutdownJob?.cancel()
    localChessEngine.shutdownNow()
    super.onCleared()
  }

  fun toggleBoardFlip() {
    _uiState.update { state ->
      state.copy(isBoardFlipped = !state.isBoardFlipped)
    }
  }

  fun togglePlayPause() {
    if (_uiState.value.isPlaying) {
      stopPlayback()
    } else {
      startPlayback()
    }
  }

  fun stopPlayback() {
    playJob?.cancel()
    playJob = null
    _uiState.update { it.copy(isPlaying = false) }
  }

  fun startPlayback() {
    playJob?.cancel()
    val totalPlies = _uiState.value.plies.size
    if (totalPlies == 0) return

    val currentIndex = _uiState.value.currentPlyIndex
    if (currentIndex >= totalPlies || currentIndex <= 0) {
      _uiState.update {
        it.copy(
          currentPlyIndex = 0,
          selectedSquare = null,
          pendingPromotion = null,
          isPlaying = true,
          bestMoveArrow = null,
          showEngineHint = false,
          showBestMoveArrow = false,
          isViewingBestMoveTakeback = false,
          bestMoveFeedbackMessage = null,
        )
      }
    } else {
      _uiState.update { it.copy(isPlaying = true) }
    }

    playJob = viewModelScope.launch {
      while (_uiState.value.isPlaying && _uiState.value.currentPlyIndex < _uiState.value.plies.size) {
        kotlinx.coroutines.delay(1200L)
        if (!_uiState.value.isPlaying) break
        val nextIndex = _uiState.value.currentPlyIndex + 1
        _uiState.update {
          it.copy(
            currentPlyIndex = nextIndex,
            selectedSquare = null,
            pendingPromotion = null,
            bestMoveArrow = null,
            showEngineHint = false,
            showBestMoveArrow = false,
            isViewingBestMoveTakeback = false,
            bestMoveFeedbackMessage = null,
          )
        }
      }
      _uiState.update { it.copy(isPlaying = false) }
    }
  }

  fun goToFirstMove() {
    stopPlayback()
    _uiState.update { state ->
      state.copy(
        currentPlyIndex = 0,
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showEngineHint = false,
        showBestMoveArrow = false,
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
      )
    }
  }

  fun goToPreviousMove() {
    stopPlayback()
    _uiState.update { state ->
      state.copy(
        currentPlyIndex = (state.currentPlyIndex - 1).coerceAtLeast(0),
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showEngineHint = false,
        showBestMoveArrow = false,
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
      )
    }
  }

  fun goToNextMove() {
    stopPlayback()
    _uiState.update { state ->
      state.copy(
        currentPlyIndex = (state.currentPlyIndex + 1).coerceAtMost(state.plies.size),
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showEngineHint = false,
        showBestMoveArrow = false,
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
      )
    }
  }

  fun goToLastMove() {
    stopPlayback()
    _uiState.update { state ->
      state.copy(
        currentPlyIndex = state.plies.size,
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showEngineHint = false,
        showBestMoveArrow = false,
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
      )
    }
  }

  fun goToPly(plyIndex: Int) {
    stopPlayback()
    _uiState.update { state ->
      state.copy(
        currentPlyIndex = plyIndex.coerceIn(0, state.plies.size),
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showEngineHint = false,
        showBestMoveArrow = false,
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
      )
    }
  }

  fun onBoardSquareTapped(square: BoardSquare) {
    val state = _uiState.value
    val position = state.currentPosition
    val currentSelected = state.selectedSquare

    // Clear Hint / Best takeback when tapping any board square (Section 4)
    _uiState.update {
      it.copy(
        showEngineHint = false,
        isViewingBestMoveTakeback = false,
        showBestMoveArrow = false,
        bestMoveFeedbackMessage = null,
      )
    }

    if (currentSelected != null && currentSelected != square) {
      val matchingMoves = position.legalMoves().filter {
        it.from == currentSelected && it.to == square
      }
      if (matchingMoves.size > 1 && matchingMoves.any { it.promotion != null }) {
        _uiState.update {
          it.copy(pendingPromotion = PendingPromotion(from = currentSelected, to = square))
        }
        return
      } else if (matchingMoves.size == 1) {
        commitBoardMove(matchingMoves.first())
        return
      }
    }

    val tappedPiece = position.pieceAt(square)
    val nextSelected = if (currentSelected == square) {
      null
    } else if (tappedPiece != null && tappedPiece.color == position.sideToMove) {
      square
    } else {
      null
    }

    _uiState.update { it.copy(selectedSquare = nextSelected, pendingPromotion = null) }
  }

  fun onBoardMoveDragged(from: BoardSquare, to: BoardSquare) {
    val state = _uiState.value
    val position = state.currentPosition
    val matchingMoves = position.legalMoves().filter {
      it.from == from && it.to == to
    }
    if (matchingMoves.size > 1 && matchingMoves.any { it.promotion != null }) {
      _uiState.update {
        it.copy(
          selectedSquare = from,
          pendingPromotion = PendingPromotion(from = from, to = to),
          showEngineHint = false,
          isViewingBestMoveTakeback = false,
          showBestMoveArrow = false,
          bestMoveFeedbackMessage = null,
        )
      }
    } else if (matchingMoves.size == 1) {
      commitBoardMove(matchingMoves.first())
    }
  }

  fun onPromotionPieceSelected(promotionPiece: PieceType) {
    val pending = _uiState.value.pendingPromotion ?: return
    val position = _uiState.value.currentPosition
    val move = position.legalMoves().firstOrNull {
      it.from == pending.from &&
        it.to == pending.to &&
        it.promotion == promotionPiece
    }
    if (move != null) {
      commitBoardMove(move)
    } else {
      _uiState.update { it.copy(pendingPromotion = null) }
    }
  }

  fun cancelPromotion() {
    _uiState.update { it.copy(pendingPromotion = null) }
  }

  private fun commitBoardMove(move: ChessMove) {
    _uiState.update { state ->
      val position = state.currentPosition
      val san = PgnParser.formatMoveToSan(position, move)
      val nextPosition = position.applyMove(move)
      val retainedPlies = state.plies.take(state.currentPlyIndex)
      val newPlyNumber = retainedPlies.size + 1
      val newMoveNumber = (newPlyNumber + 1) / 2
      val newPly = PlayedPly(
        plyIndex = newPlyNumber,
        moveNumber = newMoveNumber,
        color = position.sideToMove,
        san = san,
        move = move,
        positionBefore = position,
        positionAfter = nextPosition,
      )
      state.copy(
        plies = retainedPlies + newPly,
        currentPlyIndex = newPlyNumber,
        selectedSquare = null,
        pendingPromotion = null,
        bestMoveArrow = null,
        showEngineHint = false,
        showBestMoveArrow = false,
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
      )
    }
  }

  /**
   * Section 4: Hint button.
   * Finds the best move for the side TO MOVE in the current position.
   * Draws one blue arrow and tints the two squares.
   * Reads "Hide"; tapping Hide removes the arrow. Tapping square or moving resets it to Hint.
   */
  fun toggleEngineHint() {
    stopPlayback()
    val state = _uiState.value
    if (state.showEngineHint) {
      _uiState.update {
        it.copy(
          showEngineHint = false,
          engineHintMove = null,
          engineHintSan = null,
        )
      }
      return
    }

    val curPosition = state.currentPosition
    val cached = localChessEngine.getCachedAnalysis(curPosition.toFen())

    _uiState.update {
      it.copy(
        showEngineHint = true,
        engineHintMove = cached?.bestMove,
        engineHintSan = cached?.bestMoveSan,
        isViewingBestMoveTakeback = false,
        showBestMoveArrow = false,
        bestMoveFeedbackMessage = null,
      )
    }

    val prefs = preferencesRepository.preferences.value
    viewModelScope.launch {
      val res = localChessEngine.analyzePosition(
        position = curPosition,
        engineType = prefs.engineType,
        settings = prefs.engineSearchSettings,
        useCache = true,
      )
      if (res.isSuccess) {
        val analysis = res.getOrThrow()
        _uiState.update { s ->
          // Ensure it applies to current FEN so no stale arrows appear
          if (s.showEngineHint && s.currentPosition.toFen() == curPosition.toFen()) {
            s.copy(
              engineHintMove = analysis.bestMove,
              engineHintSan = analysis.bestMoveSan,
            )
          } else {
            s
          }
        }
      }
    }
  }

  /**
   * Section 4: Best button.
   * About the move just played. If there is no previous move (start position), DISABLED.
   * Otherwise, takes move back visually, draws engine's best move for earlier position as blue arrow.
   * If played move was already best, shows "You played the best move" and changes nothing.
   * Tapping again returns to normal.
   */
  fun toggleBestMoveArrow() {
    stopPlayback()
    val state = _uiState.value
    if (state.currentPlyIndex <= 0) return // DISABLED at starting position

    if (state.isViewingBestMoveTakeback || state.showBestMoveArrow) {
      _uiState.update {
        it.copy(
          isViewingBestMoveTakeback = false,
          showBestMoveArrow = false,
          bestMoveFeedbackMessage = null,
        )
      }
      return
    }

    val currentPly = state.currentPly ?: return
    val prefs = preferencesRepository.preferences.value

    viewModelScope.launch {
      val res = localChessEngine.analyzePosition(
        position = currentPly.positionBefore,
        engineType = prefs.engineType,
        settings = prefs.engineSearchSettings,
        useCache = true,
      )
      val earlierBestMove = res.getOrNull()?.bestMove ?: currentPly.bestAlternativeMove
      val earlierBestSan = res.getOrNull()?.bestMoveSan ?: currentPly.bestAlternativeSan

      val isAlreadyBest = currentPly.moveQuality == MoveQuality.BEST ||
        (earlierBestMove != null && earlierBestMove == currentPly.move) ||
        (earlierBestSan != null && earlierBestSan == currentPly.san)

      if (isAlreadyBest) {
        _uiState.update {
          it.copy(
            bestMoveFeedbackMessage = "You played the best move",
            isViewingBestMoveTakeback = false,
            showBestMoveArrow = false,
            showEngineHint = false,
          )
        }
      } else {
        _uiState.update {
          it.copy(
            isViewingBestMoveTakeback = true,
            showBestMoveArrow = true,
            bestMoveArrow = earlierBestMove,
            bestMoveFeedbackMessage = null,
            showEngineHint = false,
          )
        }
      }
    }
  }

  /**
   * Section 4: Review button (50% width).
   * Opens the SUMMARY page, running the analysis first (with loading overlay) if no saved review exists.
   */
  fun navigateToGameReview() {
    stopPlayback()
    if (_uiState.value.gameReviewSummary != null) {
      _uiState.update { state ->
        state.copy(
          screenStack = state.screenStack + AppScreen.GAME_REVIEW,
        )
      }
      return
    }

    val prefs = preferencesRepository.preferences.value
    val isNative = localChessEngine.isNativeStockfishAvailable()
    val allowFallbackUiTest = prefs.useLimitedEngineForReviewUiTesting

    if (!isNative && !allowFallbackUiTest) {
      _uiState.update { it.copy(showStockfishUnavailableForReviewPrompt = true) }
      return
    }

    runFullGameAnalysisWithOverlay()
  }

  fun runFullGameAnalysisWithOverlay() {
    fullGameAnalysisJob?.cancel()
    val currentPlies = _uiState.value.plies
    if (currentPlies.isEmpty()) return

    val prefs = preferencesRepository.preferences.value
    val isNative = localChessEngine.isNativeStockfishAvailable()
    val allowFallbackUiTest = prefs.useLimitedEngineForReviewUiTesting

    _uiState.update { state ->
      state.copy(
        isAnalyzingFullGame = true,
        showStockfishUnavailableForReviewPrompt = false,
        gameReviewProgress = GameReviewProgress(
          state = GameReviewRunState.RUNNING,
          completedPositions = 0,
          totalPositions = currentPlies.size + 1,
        ),
      )
    }

    fullGameAnalysisJob = viewModelScope.launch {
      val reviewExec = gameReviewEngine.analyzeGame(
        initialPosition = _uiState.value.initialPosition,
        plies = currentPlies,
        userSettings = prefs.engineSearchSettings,
        engineType = if (isNative) prefs.engineType else EngineTypeOption.BUILT_IN_LOCAL,
        savedGameId = _uiState.value.activeSavedGameId,
        allowLimitedEngineForUiTesting = allowFallbackUiTest,
        onProgress = { prog ->
          _uiState.update { it.copy(gameReviewProgress = prog) }
        },
      )

      _uiState.update { state ->
        state.copy(
          isAnalyzingFullGame = false,
          gameReviewSummary = reviewExec.summary,
          plies = reviewExec.analyzedPlies,
          screenStack = state.screenStack + AppScreen.GAME_REVIEW,
        )
      }
    }
  }

  fun cancelFullGameAnalysis() {
    fullGameAnalysisJob?.cancel()
    gameReviewEngine.cancel()
    _uiState.update { it.copy(isAnalyzingFullGame = false) }
  }

  fun dismissStockfishUnavailablePrompt() {
    _uiState.update { it.copy(showStockfishUnavailableForReviewPrompt = false) }
  }

  fun startReviewBoard() {
    _uiState.update { state ->
      state.copy(
        screenStack = state.screenStack + AppScreen.REVIEW_BOARD,
        currentPlyIndex = 1.coerceAtMost(state.plies.size),
        isViewingBestMoveTakeback = false,
        bestMoveFeedbackMessage = null,
        showEngineHint = false,
        showBestMoveArrow = false,
      )
    }
  }

  fun onToggleShowBestMove() {
    toggleBestMoveArrow()
  }

  fun onToggleEngineAnalysis() {
    val prefs = preferencesRepository.preferences.value
    if (prefs.engineType == EngineTypeOption.UNCONFIGURED) {
      _uiState.update { state ->
        state.copy(showEngineSetupPrompt = !state.showEngineSetupPrompt)
      }
      return
    }

    if (_uiState.value.engineStatus is EngineStatus.Searching) {
      analysisJob?.cancel()
      _uiState.update { state ->
        state.copy(engineStatus = localChessEngine.resolveStatusForOption(prefs.engineType))
      }
      return
    }

    if (!analysisUnlockedForCurrentSession) {
      if (prefs.availableCredits <= 0) {
        _uiState.update { state ->
          state.copy(showNoCreditsPrompt = true)
        }
        return
      }
      preferencesRepository.updateCredits(
        availableCredits = (prefs.availableCredits - 1).coerceAtLeast(0),
        freeAllowanceUsed = true,
      )
      analysisUnlockedForCurrentSession = true
    }

    runBackgroundEngineAnalysis(
      engineType = prefs.engineType,
      settings = prefs.engineSearchSettings,
      autoShowHint = false,
      autoShowBestArrow = true,
    )
  }

  private fun runBackgroundEngineAnalysis(
    engineType: EngineTypeOption,
    settings: EngineSearchSettings,
    autoShowHint: Boolean = false,
    autoShowBestArrow: Boolean = false,
  ) {
    analysisJob?.cancel()
    analysisJob = viewModelScope.launch {
      _uiState.update { state ->
        state.copy(
          showEngineSetupPrompt = false,
          showNoCreditsPrompt = false,
          engineStatus = EngineStatus.Searching(
            engineName = engineType.displayName,
            currentDepth = settings.targetDepth,
          ),
        )
      }

      val snapshot = _uiState.value
      val currentPosResult = localChessEngine.analyzePosition(
        position = snapshot.currentPosition,
        engineType = engineType,
        settings = settings,
      )

      if (currentPosResult.isFailure) {
        val reason = currentPosResult.exceptionOrNull()?.message ?: "Engine analysis failed."
        _uiState.update { state ->
          state.copy(engineStatus = EngineStatus.Failed(reason))
        }
        return@launch
      }

      val posAnalysis = currentPosResult.getOrThrow()

      // If there are game plies, run GameReviewEngine (MultiPV 3, user settings, FEN caching, fallback guard)
      val currentPlies = _uiState.value.plies
      var reviewSummary: GameReviewSummary? = _uiState.value.gameReviewSummary
      var analyzedPlies = currentPlies
      var initialEvalFromReview: EvaluationScore? = null

      val allowUiTestingFallback = preferencesRepository.preferences.value.useLimitedEngineForReviewUiTesting
      if (currentPlies.isNotEmpty()) {
        val reviewExec = gameReviewEngine.analyzeGame(
          initialPosition = _uiState.value.initialPosition,
          plies = currentPlies,
          userSettings = settings,
          engineType = if (posAnalysis.isFallbackEngine) EngineTypeOption.BUILT_IN_LOCAL else engineType,
          savedGameId = _uiState.value.activeSavedGameId,
          allowLimitedEngineForUiTesting = allowUiTestingFallback,
          onProgress = { prog ->
            _uiState.update { s -> s.copy(gameReviewProgress = prog) }
          },
        )
        reviewSummary = reviewExec.summary
        analyzedPlies = reviewExec.analyzedPlies
        initialEvalFromReview = reviewExec.initialEvaluation
      }

      _uiState.update { state ->
        val updatedInitialEval = initialEvalFromReview ?: if (state.currentPlyIndex == 0) {
          posAnalysis.evaluation
        } else {
          state.initialPositionEvaluation
        }
        val isHintToShow = autoShowHint || (state.showEngineHint && posAnalysis.bestMove != null)
        val isBestToShow = autoShowBestArrow || (state.showBestMoveArrow && posAnalysis.bestMove != null)
        val resolvedStatus = if (posAnalysis.isFallbackEngine) {
          EngineStatus.Ready(
            engineName = "Limited fallback engine",
            statusLabel = "Limited fallback engine • ${EngineAnalysisResult.LIMITED_FALLBACK_WARNING}",
            isFallback = true,
            fallbackReason = posAnalysis.fallbackReason ?: EngineAnalysisResult.LIMITED_FALLBACK_WARNING,
            threads = 1,
            hashMb = 0,
          )
        } else {
          localChessEngine.resolveStatusForOption(engineType)
        }
        state.copy(
          initialPositionEvaluation = updatedInitialEval,
          plies = analyzedPlies,
          bestMoveArrow = posAnalysis.bestMove,
          engineHintMove = posAnalysis.bestMove,
          engineHintSan = posAnalysis.bestMoveSan,
          showBestMoveArrow = isBestToShow,
          showEngineHint = isHintToShow,
          engineStatus = resolvedStatus,
          gameReviewSummary = reviewSummary,
          isGameReviewExpanded = reviewSummary != null || state.isGameReviewExpanded,
        )
      }
    }
  }

  fun runEngineSelfTest() {
    if (_uiState.value.isRunningSelfTest) return
    selfTestJob?.cancel()
    selfTestJob = viewModelScope.launch {
      _uiState.update { state ->
        state.copy(
          isRunningSelfTest = true,
          selfTestResult = null,
        )
      }
      val prefs = preferencesRepository.preferences.value
      val result = localChessEngine.runSelfTest(prefs.engineType)
      _uiState.update { state ->
        state.copy(
          isRunningSelfTest = false,
          selfTestResult = result,
          engineStatus = localChessEngine.resolveStatusForOption(prefs.engineType),
        )
      }
    }
  }

  fun dismissEngineSelfTest() {
    _uiState.update { state ->
      state.copy(selfTestResult = null)
    }
  }

  fun dismissEngineSetupPrompt() {
    _uiState.update { state ->
      state.copy(showEngineSetupPrompt = false)
    }
  }

  fun toggleGameReviewExpanded() {
    _uiState.update { state ->
      state.copy(isGameReviewExpanded = !state.isGameReviewExpanded)
    }
  }

  fun setAppTheme(theme: AppThemeOption) {
    preferencesRepository.setAppTheme(theme)
  }

  fun setEvaluationBarPosition(position: EvaluationBarPosition) {
    preferencesRepository.setEvaluationBarPosition(position)
  }

  fun setBoardTheme(boardTheme: BoardThemeOption) {
    preferencesRepository.setBoardTheme(boardTheme)
  }

  fun setPieceSet(pieceSet: PieceSetOption) {
    preferencesRepository.setPieceSet(pieceSet)
  }

  fun setEngineType(engineType: EngineTypeOption) {
    preferencesRepository.setEngineType(engineType)
    localChessEngine.retryEngine(engineType)
    _uiState.update { state ->
      state.copy(
        engineStatus = localChessEngine.resolveStatusForOption(engineType)
      )
    }
    if (engineType == EngineTypeOption.STOCKFISH_LITE) {
      viewModelScope.launch(Dispatchers.IO) {
        localChessEngine.warmupLiteEngine()
      }
    }
  }

  fun retryCurrentEngine() {
    val currentEngine = preferencesRepository.preferences.value.engineType
    localChessEngine.retryEngine(currentEngine)
    _uiState.update { state ->
      state.copy(
        engineStatus = localChessEngine.resolveStatusForOption(currentEngine),
      )
    }
  }


  fun getDiagnosticReport(): String {
    val prefs = preferencesRepository.preferences.value
    return localChessEngine.collectDiagnosticReport(prefs.engineType)
  }


  fun setEngineSearchSettings(settings: EngineSearchSettings) {
    preferencesRepository.setEngineSearchSettings(settings)
  }

  fun setSearchLimits(limits: SearchLimitsPreset) {
    preferencesRepository.setSearchLimits(limits)
  }

  fun setUseLimitedEngineForReviewUiTesting(enabled: Boolean) {
    preferencesRepository.setUseLimitedEngineForReviewUiTesting(enabled)
  }

  fun getReviewExportData(): String {
    val state = _uiState.value
    val summary = state.gameReviewSummary
    val plies = summary?.analyzedPlies?.takeIf { it.isNotEmpty() } ?: state.plies
    val pgn = state.activeRawPgn
    val whiteElo = state.activeWhiteElo ?: pgn?.let { extractHeaderValue(it, "WhiteElo") }
    val blackElo = state.activeBlackElo ?: pgn?.let { extractHeaderValue(it, "BlackElo") }
    val result = state.activeResult ?: pgn?.let { extractHeaderValue(it, "Result") } ?: "*"

    return GameReviewExporter.exportReviewData(
      whitePlayer = state.activeWhitePlayer,
      whiteElo = whiteElo,
      blackPlayer = state.activeBlackPlayer,
      blackElo = blackElo,
      result = result,
      engineName = summary?.engineName ?: "Stockfish 19",
      searchSettings = preferencesRepository.preferences.value.engineSearchSettings,
      plies = plies,
      reviewSummary = summary,
    )
  }

  private fun extractHeaderValue(pgn: String, header: String): String? {
    val regex = Regex("""\[\s*${header}\s+"([^"]*)"\s*]""")
    return regex.find(pgn)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
  }

  companion object {
    private const val BACKGROUND_SHUTDOWN_DELAY_MS = 15_000L
  }

  class Factory(
    private val preferencesRepository: PreferencesRepository,
    private val savedGamesRepository: SavedGamesRepository,
    private val localChessEngine: LocalChessEngine = LocalChessEngine(),
    private val rewardedAdProvider: RewardedAdProvider = LocalFallbackRewardedAdProvider(),
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return ChessAnalysisViewModel(
        preferencesRepository = preferencesRepository,
        savedGamesRepository = savedGamesRepository,
        localChessEngine = localChessEngine,
        rewardedAdProvider = rewardedAdProvider,
      ) as T
    }
  }
}
