package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.preferences.EvaluationBarPosition
import com.example.domain.assets.PieceSetOption
import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import com.example.domain.chess.PlayedPly
import com.example.domain.engine.EngineStatus
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.GameReviewProgress
import com.example.ui.PendingPromotion
import com.example.ui.components.AnalysisActionRow
import com.example.ui.components.BoardWithEvaluationBar
import com.example.ui.components.ChessAnalysisIcons
import com.example.ui.theme.MonoFontFamily

/**
 * Analysis Screen:
 * - Empty header with back button and icons.
 * - Board with evaluation bar.
 * - Move list directly under board.
 * - Navigation bar (First, Prev, Play/Pause, Next, Last).
 * - Action Row: Hint (25%) | Best (25%, disabled at start) | Review (50% filled button).
 * - Section 1 Loading flow overlay when whole game analysis is running in background.
 */
@Composable
fun AnalysisScreen(
  activeSavedGameId: String?,
  isActiveGameFavorite: Boolean,
  boardPosition: ChessPosition,
  plies: List<PlayedPly>,
  currentPlyIndex: Int,
  currentPly: PlayedPly?,
  currentEvaluation: EvaluationScore,
  canNavigateBackward: Boolean,
  canNavigateForward: Boolean,
  evalBarPosition: EvaluationBarPosition,
  pieceSet: PieceSetOption,
  isBoardFlipped: Boolean,
  selectedSquare: BoardSquare?,
  pendingPromotion: PendingPromotion?,
  legalDestinationSquares: Set<BoardSquare>,
  bestMoveArrow: ChessMove?,
  showBestMoveArrow: Boolean,
  showEngineHint: Boolean,
  engineHintMove: ChessMove?,
  engineHintSan: String?,
  isPlaying: Boolean,
  engineStatus: EngineStatus,
  showEngineSetupPrompt: Boolean,
  showNoCreditsPrompt: Boolean,
  isAnalyzingFullGame: Boolean = false,
  analyzingCompletedPositions: Int = 0,
  analyzingTotalPositions: Int = 0,
  analyzingProgressTitle: String = "",
  analyzingTimeRemaining: String = "",
  isViewingBestMoveTakeback: Boolean = false,
  bestMoveFeedbackMessage: String? = null,
  showStockfishUnavailableForReviewPrompt: Boolean = false,
  onBackClick: () -> Unit,
  onToggleFavoriteClick: () -> Unit,
  onFlipBoardClick: () -> Unit,
  onSettingsClick: () -> Unit,
  onOpenCreditsClick: () -> Unit,
  onSquareTap: (BoardSquare) -> Unit,
  onMoveDragCommitted: (BoardSquare, BoardSquare) -> Unit,
  onPromotionPieceSelected: (PieceType) -> Unit,
  onCancelPromotion: () -> Unit,
  onFirstMoveClick: () -> Unit,
  onPrevMoveClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onNextMoveClick: () -> Unit,
  onLastMoveClick: () -> Unit,
  onSelectPly: (Int) -> Unit,
  onShowHintClick: () -> Unit,
  onBestMoveClick: () -> Unit,
  onReviewClick: () -> Unit,
  onCancelFullGameAnalysis: () -> Unit = {},
  onDismissStockfishUnavailablePrompt: () -> Unit = {},
  onGoToSettingsClick: () -> Unit = {},
  onRetryEngineClick: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBackClick)

  val context = LocalContext.current
  DisposableEffect(isAnalyzingFullGame) {
    val activity = context as? Activity
      ?: (context as? ContextWrapper)?.baseContext as? Activity
    if (isAnalyzingFullGame) {
      activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    } else {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    onDispose {
      activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("analysis_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .then(if (isAnalyzingFullGame) Modifier.blur(10.dp) else Modifier)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // 1. HEADER: Back arrow, empty header area, right action icons
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onBackClick,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("analysis_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onBackground,
          )
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(verticalAlignment = Alignment.CenterVertically) {
          if (activeSavedGameId != null) {
            IconButton(
              onClick = onToggleFavoriteClick,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .semantics { selected = isActiveGameFavorite }
                .testTag("analysis_favorite_button"),
            ) {
              Icon(
                imageVector = if (isActiveGameFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (isActiveGameFavorite) {
                  stringResource(R.string.action_favorite_remove)
                } else {
                  stringResource(R.string.action_favorite_add)
                },
                tint = if (isActiveGameFavorite) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
              )
            }
          }

          IconButton(
            onClick = onFlipBoardClick,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("flip_board_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.SwapVert,
              contentDescription = stringResource(R.string.flip_board_desc),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          IconButton(
            onClick = onSettingsClick,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("analysis_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Settings,
              contentDescription = stringResource(R.string.settings_title),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // Board & Evaluation Bar
      BoardWithEvaluationBar(
        position = boardPosition,
        evaluation = currentEvaluation,
        evalBarPosition = evalBarPosition,
        selectedSquare = selectedSquare,
        legalDestinationSquares = legalDestinationSquares,
        bestMoveArrow = bestMoveArrow,
        showBestMoveArrow = showBestMoveArrow,
        engineHintMove = engineHintMove,
        showEngineHint = showEngineHint,
        pieceSet = pieceSet,
        isBoardFlipped = isBoardFlipped,
        currentMoveQuality = currentPly?.moveQuality,
        onSquareTap = onSquareTap,
        onMoveDragCommitted = onMoveDragCommitted,
        modifier = Modifier.fillMaxWidth(),
      )

      // Move List directly under the board
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("move_list_area"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
      ) {
        if (plies.isEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.move_list_empty),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("move_list_empty_text"),
            )
          }
        } else {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            plies.forEach { ply ->
              val isSelectedPly = ply.plyIndex == currentPlyIndex
              if (ply.color == PieceColor.WHITE) {
                Text(
                  text = "${ply.moveNumber}.",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(start = 4.dp),
                )
              }
              Row(
                modifier = Modifier
                  .clip(RoundedCornerShape(6.dp))
                  .background(
                    if (isSelectedPly) {
                      MaterialTheme.colorScheme.primaryContainer
                    } else {
                      Color.Transparent
                    }
                  )
                  .clickable { onSelectPly(ply.plyIndex) }
                  .padding(horizontal = 8.dp, vertical = 4.dp)
                  .testTag("move_ply_${ply.plyIndex}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = ply.san,
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = if (isSelectedPly) FontWeight.Bold else FontWeight.Medium,
                  ),
                  color = if (isSelectedPly) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                  } else {
                    MaterialTheme.colorScheme.onSurface
                  },
                )
              }
            }
          }
        }
      }

      // NAVIGATION BAR: 1.5x size bar with First, Prev, Play/Pause, Next, Last
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("move_navigation_bar"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          // 1. First
          IconButton(
            onClick = onFirstMoveClick,
            enabled = canNavigateBackward,
            modifier = Modifier
              .size(52.dp)
              .testTag("move_nav_first"),
          ) {
            Icon(
              imageVector = Icons.Outlined.FirstPage,
              contentDescription = stringResource(R.string.nav_first_desc),
              modifier = Modifier.size(28.dp),
              tint = if (canNavigateBackward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
          }

          // 2. Previous
          IconButton(
            onClick = onPrevMoveClick,
            enabled = canNavigateBackward,
            modifier = Modifier
              .size(52.dp)
              .testTag("move_nav_prev"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
              contentDescription = stringResource(R.string.nav_prev_desc),
              modifier = Modifier.size(28.dp),
              tint = if (canNavigateBackward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
          }

          // 3. Play / Pause (Centered)
          IconButton(
            onClick = onPlayPauseClick,
            enabled = plies.isNotEmpty(),
            modifier = Modifier
              .size(54.dp)
              .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), CircleShape)
              .testTag("move_nav_play_pause"),
          ) {
            Icon(
              imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
              contentDescription = if (isPlaying) "Pause" else "Play",
              modifier = Modifier.size(30.dp),
              tint = MaterialTheme.colorScheme.primary,
            )
          }

          // 4. Next
          IconButton(
            onClick = onNextMoveClick,
            enabled = canNavigateForward,
            modifier = Modifier
              .size(52.dp)
              .testTag("move_nav_next"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
              contentDescription = stringResource(R.string.nav_next_desc),
              modifier = Modifier.size(28.dp),
              tint = if (canNavigateForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
          }

          // 5. Last
          IconButton(
            onClick = onLastMoveClick,
            enabled = canNavigateForward,
            modifier = Modifier
              .size(52.dp)
              .testTag("move_nav_last"),
          ) {
            Icon(
              imageVector = Icons.Outlined.LastPage,
              contentDescription = stringResource(R.string.nav_last_desc),
              modifier = Modifier.size(28.dp),
              tint = if (canNavigateForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
          }
        }
      }

      // ACTION ROW (Section 4): Hint (25%) | Best (25%) | Review (50%)
      val isEngineSearching = engineStatus is EngineStatus.Searching
      val isBestEnabled = currentPlyIndex > 0
      AnalysisActionRow(
        isHintActive = showEngineHint,
        isBestActive = showBestMoveArrow || isViewingBestMoveTakeback,
        isBestEnabled = isBestEnabled,
        isAnalyzing = isEngineSearching,
        onHintClick = onShowHintClick,
        onBestClick = onBestMoveClick,
        onReviewClick = onReviewClick,
        modifier = Modifier.fillMaxWidth(),
      )

      // Best Move feedback message ("You played the best move")
      if (!bestMoveFeedbackMessage.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.testTag("best_move_feedback_chip"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = ChessAnalysisIcons.PawnInHand,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = bestMoveFeedbackMessage,
              style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
              ),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      }

      // Engine Hint Chip displayed when Hint is active
      if (showEngineHint && !engineHintSan.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.testTag("engine_hint_chip"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = ChessAnalysisIcons.PawnInHand,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "Hint: $engineHintSan",
              style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold,
              ),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      }

      // Preparing engine notice (first run only)
      if (engineStatus is EngineStatus.Preparing) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("engine_preparing_notice"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(14.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = engineStatus.message,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      }

      // Failed engine error notice
      if (engineStatus is EngineStatus.Failed) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("engine_error_card"),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Engine failed",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.testTag("engine_error_headline"),
            )
            Text(
              text = engineStatus.reason,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.testTag("engine_error_reason"),
            )
            if (onRetryEngineClick != null) {
              Button(
                onClick = onRetryEngineClick,
                modifier = Modifier.testTag("engine_retry_button"),
              ) {
                Text("Try again")
              }
            }
          }
        }
      }

      // Fallback engine notice if applicable
      val readyFallbackStatus = engineStatus as? EngineStatus.Ready
      if (readyFallbackStatus?.isFallback == true) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("fallback_engine_notice"),
        ) {
          Text(
            text = com.example.domain.engine.EngineAnalysisResult.LIMITED_FALLBACK_WARNING,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
      }

      // Engine setup prompt when needed
      AnimatedVisibility(visible = showEngineSetupPrompt && engineStatus is EngineStatus.Unconfigured) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("engine_setup_prompt_banner"),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Select a chess engine to activate live analysis.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onSettingsClick,
              modifier = Modifier.testTag("engine_setup_action_button"),
            ) {
              Text("Settings")
            }
          }
        }
      }

      // No credits prompt
      AnimatedVisibility(visible = showNoCreditsPrompt) {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("no_credits_prompt_banner"),
        ) {
          Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "No analysis credits remaining.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = onOpenCreditsClick,
              modifier = Modifier.testTag("get_credits_action_button"),
            ) {
              Text("Get Credits", color = MaterialTheme.colorScheme.onErrorContainer)
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(24.dp))
    }

    // SECTION 1: Centered Loading Overlay (Board locked and blurred)
    if (isAnalyzingFullGame) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.52f))
          .pointerInput(Unit) { /* intercept all taps/drags to lock board */ }
          .testTag("analyzing_overlay"),
        contentAlignment = Alignment.Center,
      ) {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 8.dp,
          modifier = Modifier
            .widthIn(max = 340.dp)
            .padding(24.dp)
            .testTag("analyzing_overlay_card"),
        ) {
          Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            val progressText = analyzingProgressTitle.ifEmpty { "Analyzing $analyzingCompletedPositions of $analyzingTotalPositions" }
            Text(
              text = progressText,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.testTag("analyzing_progress_text"),
            )
            if (analyzingTimeRemaining.isNotEmpty()) {
              Text(
                text = analyzingTimeRemaining,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("analyzing_time_remaining_text"),
              )
            }
            val progressFraction = if (analyzingTotalPositions > 0) {
              analyzingCompletedPositions.toFloat() / analyzingTotalPositions.toFloat()
            } else {
              0f
            }
            LinearProgressIndicator(
              progress = { progressFraction.coerceIn(0f, 1f) },
              modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .testTag("analyzing_progress_bar"),
              color = MaterialTheme.colorScheme.primary,
            )
            OutlinedButton(
              onClick = onCancelFullGameAnalysis,
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.testTag("analyzing_cancel_button"),
            ) {
              Text("Cancel")
            }
          }
        }
      }
    }

    // SECTION 0: Clear message dialog when Stockfish is unavailable and UI testing switch is OFF
    if (showStockfishUnavailableForReviewPrompt) {
      AlertDialog(
        onDismissRequest = onDismissStockfishUnavailablePrompt,
        modifier = Modifier.testTag("stockfish_unavailable_dialog"),
        title = {
          Text("Stockfish 19 Unavailable", fontWeight = FontWeight.Bold)
        },
        text = {
          Text(
            "Game review, move quality classification, and engine analysis require Stockfish 19. If Stockfish 19 native binary is not available on this device, analysis cannot proceed. In debug builds, you can enable 'Use limited engine (UI testing only)' in Settings."
          )
        },
        confirmButton = {
          Button(
            onClick = onGoToSettingsClick,
            modifier = Modifier.testTag("go_to_settings_button"),
          ) {
            Text("Settings")
          }
        },
        dismissButton = {
          TextButton(
            onClick = onDismissStockfishUnavailablePrompt,
            modifier = Modifier.testTag("dismiss_stockfish_prompt_button"),
          ) {
            Text("Dismiss")
          }
        },
      )
    }
  }
}
