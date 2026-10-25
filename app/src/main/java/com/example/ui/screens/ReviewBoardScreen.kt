package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.outlined.Help
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FirstPage
import androidx.compose.material.icons.outlined.LastPage
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.EvaluationBarPosition
import com.example.domain.assets.PieceSetOption
import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PlayedPly
import com.example.domain.engine.EvaluationScore
import com.example.ui.components.BoardArrow
import com.example.ui.components.BoardWithEvaluationBar
import com.example.ui.components.ChessAnalysisIcons
import com.example.ui.components.MoveQualityBadge
import com.example.ui.theme.ArrowBlue
import com.example.ui.theme.ArrowContinuationLight
import com.example.ui.theme.ArrowOrange
import com.example.ui.theme.MonoFontFamily

/**
 * Section 3: REVIEW BOARD (opens from Start Review).
 * - Header "Game Review".
 * - Above the board: one message card with the badge, "Nf3 is a blunder", eval chip (+0.69),
 *   and one short factual line (no mascot, no jokes).
 * - The played move's from and to squares are tinted by quality.
 * - The label badge sits on destination square over top-right corner (~40% width), above piece.
 * - Arrows explain the move (no paragraphs):
 *   * Inaccuracy, Mistake, Miss, Blunder: BLUE arrow for engine's better move.
 *   * Blunder or Mistake: thin ORANGE arrow for opponent's punishing reply.
 *   * Brilliant, Great, Best: lighter blue arrows for continuation (next 2 moves).
 *   * Arrow style: semi-transparent blue (#4AA3DF) and orange (#F5A623), rounded, with arrowheads. No green arrows.
 * - Move list shows the badge next to each move.
 * - Bottom row: Hint, Best, green "Next", plus playback/step controls.
 */
@Composable
fun ReviewBoardScreen(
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
  showEngineHint: Boolean,
  engineHintMove: ChessMove?,
  engineHintSan: String?,
  showBestMoveArrow: Boolean,
  bestMoveArrow: ChessMove?,
  isViewingBestMoveTakeback: Boolean,
  bestMoveFeedbackMessage: String?,
  isPlaying: Boolean,
  onBackClick: () -> Unit,
  onSelectPly: (Int) -> Unit,
  onFirstMoveClick: () -> Unit,
  onPrevMoveClick: () -> Unit,
  onPlayPauseClick: () -> Unit,
  onNextMoveClick: () -> Unit,
  onLastMoveClick: () -> Unit,
  onHintClick: () -> Unit,
  onBestClick: () -> Unit,
  isApproximateFallback: Boolean = false,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBackClick)

  // Compute Review arrows explaining the move based on Section 3 rules
  val reviewArrows = mutableListOf<BoardArrow>()
  val plyQuality = currentPly?.moveQuality

  if (!isViewingBestMoveTakeback && !showEngineHint && currentPly != null && plyQuality != null) {
    when (plyQuality) {
      MoveQuality.INACCURACY,
      MoveQuality.MISTAKE,
      MoveQuality.MISS,
      MoveQuality.BLUNDER -> {
        // BLUE arrow for engine's better move
        currentPly.bestAlternativeMove?.let { alt ->
          reviewArrows.add(
            BoardArrow(
              from = alt.from,
              to = alt.to,
              color = ArrowBlue,
              isThin = false,
            )
          )
        }
        // Blunder or Mistake: thin orange arrow for opponent's punishing reply
        if (plyQuality == MoveQuality.BLUNDER || plyQuality == MoveQuality.MISTAKE) {
          currentPly.punishingReplyMove?.let { punish ->
            reviewArrows.add(
              BoardArrow(
                from = punish.from,
                to = punish.to,
                color = ArrowOrange,
                isThin = true,
              )
            )
          }
        }
      }

      MoveQuality.BRILLIANT,
      MoveQuality.GREAT,
      MoveQuality.BEST -> {
        // Lighter blue arrows for continuation (next 2 engine moves)
        currentPly.continuationMoves.take(2).forEach { contMove ->
          reviewArrows.add(
            BoardArrow(
              from = contMove.from,
              to = contMove.to,
              color = ArrowContinuationLight,
              isThin = false,
            )
          )
        }
      }

      MoveQuality.EXCELLENT,
      MoveQuality.GOOD,
      MoveQuality.BOOK -> {
        // No extra error arrows needed for sound moves
      }
    }
  }

  // Factual text generation (strictly factual, zero mascots, zero jokes)
  val messageCardTitle = when {
    currentPly == null -> "Starting position"
    plyQuality != null -> "${currentPly.san} is a ${plyQuality.displayName.lowercase()}"
    else -> currentPly.formattedLabel
  }

  val factualExplanation = when (plyQuality) {
    MoveQuality.BLUNDER -> {
      val betterSan = currentPly?.bestAlternativeSan
      if (!betterSan.isNullOrBlank()) "$betterSan was best. Gives away the evaluation."
      else "A serious mistake that turns the evaluation."
    }
    MoveQuality.MISTAKE -> {
      val betterSan = currentPly?.bestAlternativeSan
      if (!betterSan.isNullOrBlank()) "The best move was $betterSan."
      else "Gives up part of the advantage."
    }
    MoveQuality.INACCURACY -> {
      val betterSan = currentPly?.bestAlternativeSan
      if (!betterSan.isNullOrBlank()) "Better was $betterSan."
      else "Suboptimal move leaving easier play for opponent."
    }
    MoveQuality.MISS -> "Misses a tactical opportunity to gain an advantage."
    MoveQuality.BRILLIANT -> "A piece sacrifice leading to a decisive tactical attack."
    MoveQuality.GREAT -> "A critical move finding the only winning continuation."
    MoveQuality.BEST -> "The best move found by engine search."
    MoveQuality.EXCELLENT -> "An excellent move maintaining the initiative."
    MoveQuality.GOOD -> "A solid, standard move."
    MoveQuality.BOOK -> "A book move following established opening theory."
    null -> "Standard starting position before moves."
  }

  val evalFormatted = currentEvaluation.formattedDisplay()

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("review_board_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // 1. Header "Game Review"
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        IconButton(
          onClick = onBackClick,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("review_board_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back to summary",
            tint = MaterialTheme.colorScheme.onBackground,
          )
        }
        Text(
          text = "Game Review",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.testTag("review_board_title"),
        )
      }

      // Permanent banner for limited engine fallback
      if (isApproximateFallback) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("review_board_limited_engine_banner"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Help,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(18.dp),
            )
            Text(
              text = "Limited engine, results approximate",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      }

      // 2. Message Card above the board
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("review_message_card"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          // Badge
          if (plyQuality != null) {
            MoveQualityBadge(quality = plyQuality, modifier = Modifier.size(34.dp))
          } else {
            Surface(
              shape = CircleShape,
              color = MaterialTheme.colorScheme.primaryContainer,
              modifier = Modifier.size(34.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = ChessAnalysisIcons.PawnInHand,
                  contentDescription = null,
                  modifier = Modifier.size(18.dp),
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
            }
          }

          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = messageCardTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("review_message_title"),
              )
              // Eval chip (+0.69)
              Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.testTag("review_eval_chip"),
              ) {
                Text(
                  text = evalFormatted,
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
              val reachedDepth = currentPly?.multiPvLinesBefore?.firstOrNull()?.depth
              if (reachedDepth != null && reachedDepth > 0) {
                Surface(
                  shape = RoundedCornerShape(6.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerHighest,
                  modifier = Modifier.testTag("review_depth_chip"),
                ) {
                  Text(
                    text = "d$reachedDepth",
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontFamily = MonoFontFamily,
                      fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
            }

            Text(
              text = bestMoveFeedbackMessage ?: factualExplanation,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("review_message_explanation"),
            )
          }
        }
      }

      // 3. Board with evaluation bar
      BoardWithEvaluationBar(
        position = boardPosition,
        evaluation = currentEvaluation,
        evalBarPosition = evalBarPosition,
        selectedSquare = null,
        legalDestinationSquares = emptySet(),
        bestMoveArrow = bestMoveArrow,
        showBestMoveArrow = showBestMoveArrow,
        engineHintMove = engineHintMove,
        showEngineHint = showEngineHint,
        pieceSet = pieceSet,
        isBoardFlipped = isBoardFlipped,
        currentMoveQuality = if (isViewingBestMoveTakeback) null else plyQuality,
        arrows = reviewArrows,
        onSquareTap = { /* locked review taps */ },
        onMoveDragCommitted = null,
        modifier = Modifier.fillMaxWidth(),
      )

      // 4. Move list showing badge next to each move
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("review_move_list_area"),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          plies.forEach { ply ->
            val isSelected = ply.plyIndex == currentPlyIndex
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
                  if (isSelected) MaterialTheme.colorScheme.primaryContainer
                  else Color.Transparent
                )
                .clickable { onSelectPly(ply.plyIndex) }
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("review_ply_${ply.plyIndex}"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = ply.san,
                style = MaterialTheme.typography.labelSmall.copy(
                  fontFamily = MonoFontFamily,
                  fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
              )
              ply.moveQuality?.let { q ->
                MoveQualityBadge(quality = q, modifier = Modifier.size(16.dp))
              }
            }
          }
        }
      }

      // 5. Playback and navigation controls (Stay)
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("review_navigation_bar"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceEvenly,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onFirstMoveClick,
            enabled = canNavigateBackward,
            modifier = Modifier.size(46.dp).testTag("review_nav_first"),
          ) {
            Icon(
              imageVector = Icons.Outlined.FirstPage,
              contentDescription = "First move",
              modifier = Modifier.size(24.dp),
            )
          }

          IconButton(
            onClick = onPrevMoveClick,
            enabled = canNavigateBackward,
            modifier = Modifier.size(46.dp).testTag("review_nav_prev"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
              contentDescription = "Previous move",
              modifier = Modifier.size(24.dp),
            )
          }

          IconButton(
            onClick = onPlayPauseClick,
            enabled = plies.isNotEmpty(),
            modifier = Modifier
              .size(48.dp)
              .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f), CircleShape)
              .testTag("review_nav_play_pause"),
          ) {
            Icon(
              imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
              contentDescription = if (isPlaying) "Pause" else "Play",
              modifier = Modifier.size(26.dp),
              tint = MaterialTheme.colorScheme.primary,
            )
          }

          IconButton(
            onClick = onNextMoveClick,
            enabled = canNavigateForward,
            modifier = Modifier.size(46.dp).testTag("review_nav_next"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
              contentDescription = "Next move",
              modifier = Modifier.size(24.dp),
            )
          }

          IconButton(
            onClick = onLastMoveClick,
            enabled = canNavigateForward,
            modifier = Modifier.size(46.dp).testTag("review_nav_last"),
          ) {
            Icon(
              imageVector = Icons.Outlined.LastPage,
              contentDescription = "Last move",
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }

      // 6. Bottom action row: Hint, Best, green "Next"
      val isBestEnabled = currentPlyIndex > 0
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("review_bottom_action_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Hint / Hide
        OutlinedButton(
          onClick = onHintClick,
          modifier = Modifier
            .weight(0.28f)
            .height(48.dp)
            .testTag("review_hint_button"),
          shape = RoundedCornerShape(8.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Icon(
              imageVector = if (showEngineHint) Icons.Outlined.VisibilityOff else ChessAnalysisIcons.PawnInHand,
              contentDescription = if (showEngineHint) "Hide hint" else "Show hint",
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = if (showEngineHint) "Hide" else "Hint",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (showEngineHint) FontWeight.Bold else FontWeight.Medium,
            )
          }
        }

        // Best
        OutlinedButton(
          onClick = onBestClick,
          enabled = isBestEnabled,
          modifier = Modifier
            .weight(0.28f)
            .height(48.dp)
            .testTag("review_best_button"),
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = "Best",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (showBestMoveArrow) FontWeight.Bold else FontWeight.Medium,
          )
        }

        // Green "Next" Button
        Button(
          onClick = onNextMoveClick,
          enabled = canNavigateForward,
          modifier = Modifier
            .weight(0.44f)
            .height(48.dp)
            .testTag("review_next_button"),
          shape = RoundedCornerShape(8.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF81B64C),
            contentColor = Color.White,
            disabledContainerColor = Color(0xFF81B64C).copy(alpha = 0.4f),
            disabledContentColor = Color.White.copy(alpha = 0.6f),
          ),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Text(
              text = "Next",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}
