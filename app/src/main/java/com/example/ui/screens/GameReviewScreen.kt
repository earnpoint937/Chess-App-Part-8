package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.chess.GameReviewExporter
import kotlinx.coroutines.launch
import com.example.domain.chess.GameReviewSummary
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.PlayedPly
import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.GameReviewProgress
import com.example.domain.engine.GameReviewRunState
import com.example.ui.components.ChessAnalysisIcons
import com.example.ui.components.MoveQualityBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.QualityBest
import com.example.ui.theme.QualityBlunder
import com.example.ui.theme.QualityBook
import com.example.ui.theme.QualityBrilliant
import com.example.ui.theme.QualityExcellent
import com.example.ui.theme.QualityGood
import com.example.ui.theme.QualityGreat
import com.example.ui.theme.QualityInaccuracy
import com.example.ui.theme.QualityMiss
import com.example.ui.theme.QualityMistake
import java.util.Locale
import kotlin.math.exp

/**
 * Section 2: SUMMARY PAGE (match screenshot layout, dark card style).
 * Top to bottom:
 * 1. Header with back navigation.
 * 2. Optional "Limited engine, results approximate" banner if fallback was used.
 * 3. Evaluation graph with key-moment dots.
 * 4. Player row with White and Black names from the PGN, each above a small white pawn icon and a black pawn icon.
 * 5. Accuracy boxes (White vs Black percentage).
 * 6. Counts table with each label's badge between White's and Black's counts
 *    (Brilliant, Great, Best, Excellent, Good, Book, Inaccuracy, Mistake, Miss, Blunder).
 * 7. Opening name from the opening book.
 * 8. A big green "Start Review" button pinned at the bottom.
 */
@Composable
fun GameReviewScreen(
  whitePlayerName: String?,
  blackPlayerName: String?,
  gameTitle: String?,
  gameOpening: String?,
  summary: GameReviewSummary?,
  plies: List<PlayedPly>,
  gameReviewProgress: GameReviewProgress = GameReviewProgress(),
  onBackClick: () -> Unit,
  onStartReviewClick: () -> Unit,
  onRetryReviewClick: (() -> Unit)? = null,
  onCopyReviewDataClick: (() -> String)? = null,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBackClick)

  val snackbarHostState = remember { SnackbarHostState() }
  val coroutineScope = rememberCoroutineScope()
  val clipboardManager = LocalClipboardManager.current

  val resolvedWhiteName = whitePlayerName?.takeIf { it.isNotBlank() } ?: "White"
  val resolvedBlackName = blackPlayerName?.takeIf { it.isNotBlank() } ?: "Black"
  val resolvedOpening = summary?.openingName ?: gameOpening ?: "Standard Chess Game"

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("game_review_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Top Bar: Back navigation + Title + Copy review data button
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        IconButton(
          onClick = onBackClick,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("game_review_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onBackground,
          )
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Game Review",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
          )
          if (!gameTitle.isNullOrBlank()) {
            Text(
              text = gameTitle,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        TextButton(
          onClick = {
            val text = onCopyReviewDataClick?.invoke() ?: GameReviewExporter.exportReviewData(
              whitePlayer = whitePlayerName,
              whiteElo = null,
              blackPlayer = blackPlayerName,
              blackElo = null,
              result = "*",
              engineName = summary?.engineName ?: "Stockfish 19",
              searchSettings = null,
              plies = summary?.analyzedPlies ?: plies,
              reviewSummary = summary,
            )
            clipboardManager.setText(AnnotatedString(text))
            coroutineScope.launch {
              snackbarHostState.showSnackbar("Copied")
            }
          },
          modifier = Modifier.testTag("copy_review_data_button"),
        ) {
          Text(
            text = "Copy review data",
            style = MaterialTheme.typography.labelMedium,
          )
        }
      }

      if (summary == null) {
        if (gameReviewProgress.state == GameReviewRunState.FAILED) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("game_review_error_card"),
          ) {
            Column(
              modifier = Modifier.padding(14.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "Game review failed",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.testTag("game_review_error_headline"),
              )
              Text(
                text = gameReviewProgress.errorMessage ?: "Engine analysis failed",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.testTag("game_review_error_reason"),
              )
              if (onRetryReviewClick != null) {
                Button(
                  onClick = onRetryReviewClick,
                  modifier = Modifier.testTag("game_review_retry_button"),
                ) {
                  Text("Try again")
                }
              }
            }
          }
        } else {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "No Game Review Available",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Load a game or tap Review from Analysis to generate complete accuracy and move evaluation.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else {
        // Section 0 requirement: Permanent banner for limited engine / UI testing fallback
        if (summary.isApproximateFallback) {
          Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("limited_engine_approximate_banner"),
          ) {
            Row(
              modifier = Modifier.padding(14.dp),
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.Help,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(22.dp),
              )
              Text(
                text = "Limited engine, results approximate",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }

        // 1. EVALUATION GRAPH WITH KEY-MOMENT DOTS (Top of summary)
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("evaluation_graph_card"),
        ) {
          Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "EVALUATION GRAPH",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "${plies.size} moves",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            EvaluationGraphCanvas(
              plies = plies,
              keyMoments = summary.keyMoments,
              modifier = Modifier
                .fillMaxWidth()
                .height(130.dp),
            )
          }
        }

        // 2. PLAYERS AND ACCURACY SECTION (Matching screenshot layout)
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("game_review_player_card"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            // Row: Players
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Players",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(90.dp),
              )

              Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                // White Player
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Text(
                    text = resolvedWhiteName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("player_white_name"),
                  )
                  // Square Pawn Card with subtle highlight
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF81B64C)),
                    modifier = Modifier.size(68.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = ChessAnalysisIcons.PawnInHand,
                        contentDescription = "White pawn",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp),
                      )
                    }
                  }
                }

                // Black Player
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                  modifier = Modifier.weight(1f),
                ) {
                  Text(
                    text = resolvedBlackName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("player_black_name"),
                  )
                  // Square Pawn Card
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(68.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = ChessAnalysisIcons.PawnInHand,
                        contentDescription = "Black pawn",
                        tint = Color(0xFF757575),
                        modifier = Modifier.size(38.dp),
                      )
                    }
                  }
                }
              }
            }

            // Row: Accuracy
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Accuracy",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(90.dp),
              )

              Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                // White Accuracy Box
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = Color.White,
                  modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .height(48.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = String.format(Locale.US, "%.1f", summary.whiteAccuracy),
                      style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                      ),
                      color = Color(0xFF1E1E1E),
                      modifier = Modifier.testTag("white_accuracy_text"),
                    )
                  }
                }

                // Black Accuracy Box
                Surface(
                  shape = RoundedCornerShape(8.dp),
                  color = Color(0xFFE8E8E8),
                  modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
                    .height(48.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = String.format(Locale.US, "%.1f", summary.blackAccuracy),
                      style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                      ),
                      color = Color(0xFF1E1E1E),
                      modifier = Modifier.testTag("black_accuracy_text"),
                    )
                  }
                }
              }
            }
          }
        }

        // 3. COUNTS TABLE (Badge between White's and Black's counts)
        val orderedQualities = listOf(
          MoveQuality.BRILLIANT,
          MoveQuality.GREAT,
          MoveQuality.BEST,
          MoveQuality.EXCELLENT,
          MoveQuality.GOOD,
          MoveQuality.BOOK,
          MoveQuality.INACCURACY,
          MoveQuality.MISTAKE,
          MoveQuality.MISS,
          MoveQuality.BLUNDER,
        )

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("move_quality_counts_card"),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            orderedQualities.forEach { quality ->
              val whiteCount = summary.whiteCounts[quality] ?: 0
              val blackCount = summary.blackCounts[quality] ?: 0
              val qualityColor = when (quality) {
                MoveQuality.BRILLIANT -> QualityBrilliant
                MoveQuality.GREAT -> QualityGreat
                MoveQuality.BEST -> QualityBest
                MoveQuality.EXCELLENT -> QualityExcellent
                MoveQuality.GOOD -> QualityGood
                MoveQuality.BOOK -> QualityBook
                MoveQuality.INACCURACY -> QualityInaccuracy
                MoveQuality.MISTAKE -> QualityMistake
                MoveQuality.MISS -> QualityMiss
                MoveQuality.BLUNDER -> QualityBlunder
              }

              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                // Quality Name on left
                Text(
                  text = quality.displayName,
                  style = MaterialTheme.typography.bodyLarge,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.weight(1f),
                )

                // White count (colored by quality)
                Text(
                  text = "$whiteCount",
                  style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                  ),
                  color = qualityColor,
                  modifier = Modifier.width(44.dp),
                  textAlign = TextAlign.Center,
                )

                // Badge in the center
                Box(
                  modifier = Modifier.width(44.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  MoveQualityBadge(
                    quality = quality,
                    modifier = Modifier.size(26.dp),
                  )
                }

                // Black count (colored by quality)
                Text(
                  text = "$blackCount",
                  style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                  ),
                  color = qualityColor,
                  modifier = Modifier.width(44.dp),
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        }

        // 5. OPENING NAME FROM THE OPENING BOOK
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("game_review_opening_card"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.MenuBook,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(24.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "OPENING",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = resolvedOpening,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("game_review_opening_text"),
              )
            }
          }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // 6. BIG GREEN "START REVIEW" BUTTON PINNED AT THE BOTTOM
        Button(
          onClick = onStartReviewClick,
          modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("start_review_button"),
          shape = RoundedCornerShape(10.dp),
          colors = ButtonDefaults.buttonColors(
            containerColor = Color(0xFF81B64C),
            contentColor = Color.White,
          ),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.PlayArrow,
              contentDescription = null,
              tint = Color.White,
              modifier = Modifier.size(22.dp),
            )
            Text(
              text = "Start Review",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = Color.White,
            )
          }
        }

        Spacer(modifier = Modifier.height(16.dp))
      }
    }

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .padding(bottom = 16.dp),
    )
  }
}

/**
 * Visual Evaluation Graph with key-moment colored dots on the curve.
 */
@Composable
fun EvaluationGraphCanvas(
  plies: List<PlayedPly>,
  keyMoments: List<PlayedPly> = emptyList(),
  modifier: Modifier = Modifier,
) {
  val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
  val lineColor = MaterialTheme.colorScheme.primary

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .background(MaterialTheme.colorScheme.surfaceContainer)
      .border(1.dp, outlineColor, RoundedCornerShape(8.dp)),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height
      val midY = h / 2f

      // Baseline at 0.0 equilibrium
      drawLine(
        color = outlineColor,
        start = Offset(0f, midY),
        end = Offset(w, midY),
        strokeWidth = 1.dp.toPx(),
      )

      if (plies.isEmpty()) return@Canvas

      val count = plies.size
      val points = plies.mapIndexed { index, ply ->
        val x = (index.toFloat() / (count - 1).coerceAtLeast(1)) * w
        val winProb = when (val ev = ply.evaluation) {
          EvaluationScore.Unavailable -> 0.5f
          is EvaluationScore.Centipawns -> {
            (1.0 / (1.0 + exp(-0.0035 * ev.whitePerspectiveCp.toDouble()))).toFloat()
          }
          is EvaluationScore.MateIn -> if (ev.whitePerspectiveMoves >= 0) 0.98f else 0.02f
        }
        val y = (h - (winProb * h)).coerceIn(6f, h - 6f)
        Offset(x, y) to ply
      }

      // Draw evaluation smooth line
      val path = Path()
      points.forEachIndexed { i, (pt, _) ->
        if (i == 0) path.moveTo(pt.x, pt.y)
        else path.lineTo(pt.x, pt.y)
      }

      drawPath(
        path = path,
        color = lineColor,
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
      )

      // Key-moment dots on the curve
      points.forEach { (pt, ply) ->
        val quality = ply.moveQuality
        if (quality != null && (quality != MoveQuality.GOOD && quality != MoveQuality.BOOK)) {
          val dotColor = when (quality) {
            MoveQuality.BRILLIANT -> QualityBrilliant
            MoveQuality.GREAT -> QualityGreat
            MoveQuality.BEST -> QualityBest
            MoveQuality.EXCELLENT -> QualityExcellent
            MoveQuality.GOOD -> QualityGood
            MoveQuality.BOOK -> QualityBook
            MoveQuality.INACCURACY -> QualityInaccuracy
            MoveQuality.MISTAKE -> QualityMistake
            MoveQuality.MISS -> QualityMiss
            MoveQuality.BLUNDER -> QualityBlunder
          }
          // White halo
          drawCircle(
            color = Color.White,
            radius = 4.5.dp.toPx(),
            center = pt,
          )
          // Colored dot
          drawCircle(
            color = dotColor,
            radius = 3.5.dp.toPx(),
            center = pt,
          )
        }
      }
    }
  }
}
