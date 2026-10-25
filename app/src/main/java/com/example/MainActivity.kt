package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.theme.MonoFontFamily

import com.example.data.games.SavedGamesRepository
import com.example.data.preferences.PreferencesRepository
import com.example.domain.engine.LocalChessEngine
import com.example.ui.AppScreen
import com.example.ui.ChessAnalysisViewModel
import com.example.ui.screens.AnalysisScreen
import com.example.ui.screens.CreditsScreen
import com.example.ui.screens.GameReviewScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReviewBoardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ChessAnalysisTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      ChessAnalysisApp()
    }
  }
}

@Composable
fun ChessAnalysisApp(
  preferencesRepository: PreferencesRepository? = null,
  savedGamesRepository: SavedGamesRepository? = null,
  localChessEngine: LocalChessEngine? = null,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val prefsRepo = remember(preferencesRepository, context) {
    preferencesRepository ?: PreferencesRepository(context)
  }
  val gamesRepo = remember(savedGamesRepository, context) {
    savedGamesRepository ?: SavedGamesRepository(context)
  }
  val localEngine = remember(localChessEngine, context) {
    localChessEngine ?: LocalChessEngine(context.applicationContext)
  }
  val viewModel: ChessAnalysisViewModel = viewModel(
    factory = ChessAnalysisViewModel.Factory(
      preferencesRepository = prefsRepo,
      savedGamesRepository = gamesRepo,
      localChessEngine = localEngine,
    ),
  )

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> viewModel.onAppForegrounded()
        Lifecycle.Event.ON_STOP -> viewModel.onAppBackgrounded()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  val userPreferences by viewModel.preferences.collectAsStateWithLifecycle()
  val savedGames by viewModel.savedGames.collectAsStateWithLifecycle()
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  val activeSavedGame = remember(savedGames, uiState.activeSavedGameId) {
    savedGames.firstOrNull { it.id == uiState.activeSavedGameId }
  }

  val clipboardManager = LocalClipboardManager.current
  var crashReportText by remember {
    mutableStateOf(ChessAnalysisApplication.getCrashReport(context))
  }


  ChessAnalysisTheme(
    themeOption = userPreferences.appTheme,
    boardTheme = userPreferences.boardTheme,
  ) {
    if (crashReportText != null) {
      val report = crashReportText!!
      AlertDialog(
        onDismissRequest = {
          ChessAnalysisApplication.deleteCrashReport(context)
          crashReportText = null
        },
        title = {
          Text(
            text = "The app closed unexpectedly",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
        },
        text = {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 340.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "View crash report:",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Surface(
              shape = RoundedCornerShape(8.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = report,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                modifier = Modifier.padding(10.dp),
              )
            }
          }
        },
        confirmButton = {
          Button(
            onClick = {
              clipboardManager.setText(AnnotatedString(report))
              Toast.makeText(context, "Crash report copied to clipboard", Toast.LENGTH_SHORT).show()
              ChessAnalysisApplication.deleteCrashReport(context)
              crashReportText = null
            },
          ) {
            Text("Copy")
          }
        },
        dismissButton = {
          TextButton(
            onClick = {
              ChessAnalysisApplication.deleteCrashReport(context)
              crashReportText = null
            },
          ) {
            Text("Dismiss")
          }
        },
      )
    }

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->

      Crossfade(
        targetState = uiState.currentScreen,
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        label = "screen_transition",
      ) { screen ->
        when (screen) {
          AppScreen.HOME -> {
            HomeScreen(
              availableCredits = uiState.credits.availableCredits,
              savedGames = savedGames,
              savedGamesFilter = uiState.savedGamesFilter,
              gamePendingDelete = uiState.gamePendingDelete,
              pgnEntryMode = uiState.pgnEntryMode,
              pastedPgnText = uiState.pastedPgnText,
              pgnValidationMessage = uiState.pgnValidationMessage,
              onAnalyzeGameClick = viewModel::openAnalyzeGameOptions,
              onStartAnalysisClick = viewModel::startFreshAnalysis,
              onCreditsClick = viewModel::navigateToCredits,
              onSettingsClick = viewModel::navigateToSettings,
              onFilterChanged = viewModel::setSavedGamesFilter,
              onOpenSavedGame = viewModel::openSavedGame,
              onToggleFavoriteGame = viewModel::toggleFavorite,
              onRequestDeleteGame = viewModel::requestDeleteGame,
              onConfirmRemoveFromRecentOnly = viewModel::confirmRemoveFromRecentOnly,
              onConfirmDeleteEverywhere = viewModel::confirmDeleteGameEverywhere,
              onCancelDeleteGame = viewModel::cancelDeleteGame,
              onSelectPastePgn = viewModel::selectPastePgnOption,
              onSelectImportPgnFile = viewModel::selectImportPgnFileOption,
              onUpdatePastedPgn = viewModel::updatePastedPgnText,
              onLoadPgnGame = { viewModel.importPgnText(it) },
              onDismissPgnSheet = viewModel::dismissPgnEntrySheet,
            )
          }

          AppScreen.ANALYSIS -> {
            AnalysisScreen(
              activeSavedGameId = uiState.activeSavedGameId,
              isActiveGameFavorite = activeSavedGame?.isFavorite == true,
              boardPosition = uiState.displayedPosition,
              plies = uiState.plies,
              currentPlyIndex = uiState.currentPlyIndex,
              currentPly = uiState.currentPly,
              currentEvaluation = uiState.currentEvaluation,
              canNavigateBackward = uiState.canNavigateBackward,
              canNavigateForward = uiState.canNavigateForward,
              evalBarPosition = userPreferences.evalBarPosition,
              pieceSet = userPreferences.pieceSet,
              isBoardFlipped = uiState.isBoardFlipped,
              selectedSquare = uiState.selectedSquare,
              pendingPromotion = uiState.pendingPromotion,
              legalDestinationSquares = uiState.legalDestinationsForSelected,
              bestMoveArrow = uiState.bestMoveArrow,
              showBestMoveArrow = uiState.showBestMoveArrow,
              showEngineHint = uiState.showEngineHint,
              engineHintMove = uiState.engineHintMove,
              engineHintSan = uiState.engineHintSan,
              isPlaying = uiState.isPlaying,
              engineStatus = uiState.engineStatus,
              showEngineSetupPrompt = uiState.showEngineSetupPrompt,
              showNoCreditsPrompt = uiState.showNoCreditsPrompt,
              isAnalyzingFullGame = uiState.isAnalyzingFullGame,
              analyzingCompletedPositions = uiState.gameReviewProgress.completedPositions,
              analyzingTotalPositions = uiState.gameReviewProgress.totalPositions,
              analyzingProgressTitle = uiState.gameReviewProgress.titleText,
              analyzingTimeRemaining = uiState.gameReviewProgress.estimatedTimeRemainingText,
              isViewingBestMoveTakeback = uiState.isViewingBestMoveTakeback,
              bestMoveFeedbackMessage = uiState.bestMoveFeedbackMessage,
              showStockfishUnavailableForReviewPrompt = uiState.showStockfishUnavailableForReviewPrompt,
              onBackClick = { viewModel.navigateBack() },
              onToggleFavoriteClick = {
                uiState.activeSavedGameId?.let(viewModel::toggleFavorite)
              },
              onFlipBoardClick = viewModel::toggleBoardFlip,
              onSettingsClick = viewModel::navigateToSettings,
              onOpenCreditsClick = viewModel::navigateToCredits,
              onSquareTap = viewModel::onBoardSquareTapped,
              onMoveDragCommitted = viewModel::onBoardMoveDragged,
              onPromotionPieceSelected = viewModel::onPromotionPieceSelected,
              onCancelPromotion = viewModel::cancelPromotion,
              onFirstMoveClick = viewModel::goToFirstMove,
              onPrevMoveClick = viewModel::goToPreviousMove,
              onPlayPauseClick = viewModel::togglePlayPause,
              onNextMoveClick = viewModel::goToNextMove,
              onLastMoveClick = viewModel::goToLastMove,
              onSelectPly = viewModel::goToPly,
              onShowHintClick = viewModel::toggleEngineHint,
              onBestMoveClick = viewModel::toggleBestMoveArrow,
              onReviewClick = viewModel::navigateToGameReview,
              onCancelFullGameAnalysis = viewModel::cancelFullGameAnalysis,
              onDismissStockfishUnavailablePrompt = viewModel::dismissStockfishUnavailablePrompt,
              onGoToSettingsClick = {
                viewModel.dismissStockfishUnavailablePrompt()
                viewModel.navigateToSettings()
              },
              onRetryEngineClick = viewModel::retryCurrentEngine,
            )
          }

          AppScreen.GAME_REVIEW -> {
            GameReviewScreen(
              whitePlayerName = activeSavedGame?.whitePlayer ?: uiState.activeWhitePlayer,
              blackPlayerName = activeSavedGame?.blackPlayer ?: uiState.activeBlackPlayer,
              gameTitle = activeSavedGame?.displayTitle ?: uiState.activeGameTitle,
              gameOpening = uiState.activeGameOpening,
              summary = uiState.gameReviewSummary,
              plies = uiState.plies,
              gameReviewProgress = uiState.gameReviewProgress,
              onBackClick = { viewModel.navigateBack() },
              onStartReviewClick = viewModel::startReviewBoard,
              onRetryReviewClick = viewModel::runFullGameAnalysisWithOverlay,
            )
          }

          AppScreen.REVIEW_BOARD -> {
            ReviewBoardScreen(
              boardPosition = uiState.displayedPosition,
              plies = uiState.plies,
              currentPlyIndex = uiState.currentPlyIndex,
              currentPly = uiState.currentPly,
              currentEvaluation = uiState.currentEvaluation,
              canNavigateBackward = uiState.canNavigateBackward,
              canNavigateForward = uiState.canNavigateForward,
              evalBarPosition = userPreferences.evalBarPosition,
              pieceSet = userPreferences.pieceSet,
              isBoardFlipped = uiState.isBoardFlipped,
              showEngineHint = uiState.showEngineHint,
              engineHintMove = uiState.engineHintMove,
              engineHintSan = uiState.engineHintSan,
              showBestMoveArrow = uiState.showBestMoveArrow,
              bestMoveArrow = uiState.bestMoveArrow,
              isViewingBestMoveTakeback = uiState.isViewingBestMoveTakeback,
              bestMoveFeedbackMessage = uiState.bestMoveFeedbackMessage,
              isPlaying = uiState.isPlaying,
              onBackClick = { viewModel.navigateBack() },
              onSelectPly = viewModel::goToPly,
              onFirstMoveClick = viewModel::goToFirstMove,
              onPrevMoveClick = viewModel::goToPreviousMove,
              onPlayPauseClick = viewModel::togglePlayPause,
              onNextMoveClick = viewModel::goToNextMove,
              onLastMoveClick = viewModel::goToLastMove,
              onHintClick = viewModel::toggleEngineHint,
              onBestClick = viewModel::toggleBestMoveArrow,
              isApproximateFallback = uiState.gameReviewSummary?.isApproximateFallback == true,
            )
          }

          AppScreen.SETTINGS -> {
            SettingsScreen(
              selectedTheme = userPreferences.appTheme,
              selectedEvalBarPosition = userPreferences.evalBarPosition,
              selectedBoardTheme = userPreferences.boardTheme,
              selectedPieceSet = userPreferences.pieceSet,
              selectedEngineType = userPreferences.engineType,
              selectedSearchSettings = userPreferences.engineSearchSettings,
              selectedSearchLimits = userPreferences.searchLimits,
              availableCredits = uiState.credits.availableCredits,
              onThemeSelected = viewModel::setAppTheme,
              onEvalBarPositionSelected = viewModel::setEvaluationBarPosition,
              onBoardThemeSelected = viewModel::setBoardTheme,
              onPieceSetSelected = viewModel::setPieceSet,
              onEngineTypeSelected = viewModel::setEngineType,
              onEngineSearchSettingsSelected = viewModel::setEngineSearchSettings,
              onSearchLimitsSelected = viewModel::setSearchLimits,
              onOpenCreditsClick = viewModel::navigateToCredits,
              onBackClick = { viewModel.navigateBack() },
              engineStatus = uiState.engineStatus,
              isRunningSelfTest = uiState.isRunningSelfTest,
              selfTestResult = uiState.selfTestResult,
              onRunEngineSelfTest = viewModel::runEngineSelfTest,
              onDismissEngineSelfTest = viewModel::dismissEngineSelfTest,
              onCopyDiagnosticInfo = viewModel::getDiagnosticReport,
            )

          }

          AppScreen.CREDITS -> {
            CreditsScreen(
              creditState = uiState.credits,
              onWatchRewardedAdClick = viewModel::requestRewardedAdCredit,
              onBackClick = { viewModel.navigateBack() },
            )
          }
        }
      }
    }
  }
}
