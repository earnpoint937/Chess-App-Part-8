package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Analytics
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.assets.ChessAssetCatalog
import com.example.domain.chess.MoveQuality
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.QualityBest
import com.example.ui.theme.QualityBlunder
import com.example.ui.theme.QualityBrilliant
import com.example.ui.theme.QualityExcellent
import com.example.ui.theme.QualityGood
import com.example.ui.theme.QualityBook
import com.example.ui.theme.QualityGreat
import com.example.ui.theme.QualityInaccuracy
import com.example.ui.theme.QualityMiss
import com.example.ui.theme.QualityMistake

/**
 * Custom original vector icons for chess analysis controls.
 */
object ChessAnalysisIcons {
  val BestMoveArrow: ImageVector by lazy {
    ImageVector.Builder(
      name = "BestMoveArrow",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      // Origin square outline at bottom-left
      path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(4f, 15f)
        lineTo(9f, 15f)
        lineTo(9f, 20f)
        lineTo(4f, 20f)
        close()
      }
      // Diagonal move arrow to top-right
      path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2.0f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(8.5f, 15.5f)
        lineTo(19f, 5f)
        moveTo(13f, 5f)
        lineTo(19f, 5f)
        lineTo(19f, 11f)
      }
    }.build()
  }

  val EngineAnalysis: ImageVector by lazy {
    ImageVector.Builder(
      name = "EngineAnalysis",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      // Outer processor frame
      path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathFillType = PathFillType.NonZero,
      ) {
        moveTo(7f, 5f)
        lineTo(17f, 5f)
        quadTo(19f, 5f, 19f, 7f)
        lineTo(19f, 17f)
        quadTo(19f, 19f, 17f, 19f)
        lineTo(7f, 19f)
        quadTo(5f, 19f, 5f, 17f)
        lineTo(5f, 7f)
        quadTo(5f, 5f, 7f, 5f)
        close()
      }
      // Evaluation wave inside frame
      path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(8f, 14f)
        lineTo(10.5f, 10f)
        lineTo(13.5f, 13.5f)
        lineTo(16f, 9f)
      }
    }.build()
  }

  val Pawn: ImageVector by lazy {
    ImageVector.Builder(
      name = "Pawn",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 104.38f,
      viewportHeight = 122.88f,
    ).apply {
      addPath(
        pathData = PathParser().parsePathString(
          "M35.73,32.57a20.45,20.45,0,1,1,32.91,0Zm35.06,3.88a7.1,7.1,0,0,1,6.17,7h0a7.11,7.11,0,0,1-6.61,7.06H34a7.1,7.1,0,0,1-6.6-7.06h0a7.1,7.1,0,0,1,6.17-7ZM63.33,54.4c.91,14.57,6,26.07,18.75,31.85V91.6H22.3V86.25c12-3.8,17.68-15,18.73-31.85ZM82.39,95.45a14.39,14.39,0,0,1,12.67,14.23v.22H9.32v-.22A14.39,14.39,0,0,1,22,95.45l.31,0H82.08l.31,0ZM94.9,113.77a12,12,0,0,1,9.48,9.11H0a12,12,0,0,1,9.47-9.11Z"
        ).toNodes(),
        fill = SolidColor(Color.Black),
        pathFillType = PathFillType.EvenOdd,
      )
    }.build()
  }

  val PawnInHand: ImageVector by lazy {
    ImageVector.Builder(
      name = "PawnInHand",
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply {
      // Pawn piece
      path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.6f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        // Head
        moveTo(12f, 3f)
        arcTo(2.8f, 2.8f, 0f, true, true, 12f, 8.6f)
        arcTo(2.8f, 2.8f, 0f, true, true, 12f, 3f)
        close()
        // Body
        moveTo(10.5f, 9.5f)
        lineTo(13.5f, 9.5f)
        moveTo(11f, 10.5f)
        quadTo(9.5f, 13f, 8.5f, 15f)
        lineTo(15.5f, 15f)
        quadTo(14.5f, 13f, 13f, 10.5f)
        moveTo(7.5f, 16.5f)
        lineTo(16.5f, 16.5f)
      }
      // Supportive palm/hand cradle underneath
      path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
      ) {
        moveTo(4f, 19f)
        quadTo(8f, 21.5f, 12f, 21.5f)
        quadTo(16f, 21.5f, 20f, 19f)
      }
    }.build()
  }
}

@Composable
fun PrimaryActionButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  enabled: Boolean = true,
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.heightIn(min = 50.dp),
    shape = MaterialTheme.shapes.medium,
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
    ),
    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(10.dp))
    }
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
fun SecondaryActionButton(
  text: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  icon: ImageVector? = null,
  enabled: Boolean = true,
) {
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.heightIn(min = 50.dp),
    shape = MaterialTheme.shapes.medium,
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    border = ButtonDefaults.outlinedButtonBorder(enabled).copy(
      width = 1.dp,
      brush = SolidColor(MaterialTheme.colorScheme.outline),
    ),
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = MaterialTheme.colorScheme.surface,
      contentColor = MaterialTheme.colorScheme.onSurface,
    ),
  ) {
    if (icon != null) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.width(10.dp))
    }
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Medium,
    )
  }
}

data class SegmentedOption<T>(
  val value: T,
  val label: String,
  val testTag: String,
)

@Composable
fun <T> SegmentedOptionSelector(
  options: List<SegmentedOption<T>>,
  selectedValue: T?,
  onOptionSelected: (T) -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      options.forEach { option ->
        val isSelected = option.value == selectedValue
        val containerColor = if (isSelected) {
          MaterialTheme.colorScheme.surface
        } else {
          Color.Transparent
        }
        val contentColor = if (isSelected) {
          MaterialTheme.colorScheme.onSurface
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(containerColor)
            .semantics { selected = isSelected }
            .clickable(
              role = Role.RadioButton,
              onClick = { onOptionSelected(option.value) },
            )
            .testTag(option.testTag)
            .padding(horizontal = 8.dp, vertical = 10.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = option.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

/**
 * Compact icon-first control button for the Analysis screen (Show Best Move & Engine Analysis).
 */
@Composable
fun AnalysisControlButton(
  label: String,
  icon: ImageVector,
  isActive: Boolean,
  enabled: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val containerColor = if (isActive) {
    MaterialTheme.colorScheme.primaryContainer
  } else {
    MaterialTheme.colorScheme.surface
  }
  val contentColor = if (isActive) {
    MaterialTheme.colorScheme.onPrimaryContainer
  } else {
    MaterialTheme.colorScheme.onSurface
  }
  val borderColor = if (isActive) {
    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
  } else {
    MaterialTheme.colorScheme.outlineVariant
  }

  Surface(
    modifier = modifier
      .heightIn(min = 48.dp)
      .clip(MaterialTheme.shapes.medium)
      .border(1.dp, borderColor, MaterialTheme.shapes.medium)
      .semantics { selected = isActive }
      .clickable(
        enabled = enabled,
        role = Role.Button,
        onClick = onClick,
      )
      .alpha(if (enabled) 1f else 0.5f)
      .testTag(testTag),
    color = containerColor,
    shape = MaterialTheme.shapes.medium,
  ) {
    Row(
      modifier = Modifier
        .padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = contentColor,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
fun SettingsItemRow(
  title: String,
  valueText: String,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  leadingContent: (@Composable () -> Unit)? = null,
) {
  Surface(
    modifier = modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onClick)
      .minimumInteractiveComponentSize()
      .testTag(testTag),
    color = MaterialTheme.colorScheme.surface,
    shape = MaterialTheme.shapes.medium,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (leadingContent != null) {
        leadingContent()
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = valueText,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
fun MoveQualityBadge(
  quality: MoveQuality,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val badgeBitmap = remember(context, quality) {
    ChessAssetCatalog.loadBadgeBitmap(context, quality)
  }

  if (badgeBitmap != null) {
    androidx.compose.foundation.Image(
      bitmap = badgeBitmap,
      contentDescription = quality.displayName,
      modifier = modifier.size(24.dp),
    )
  } else {
    val accentColor = when (quality) {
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

    Box(
      modifier = modifier
        .size(24.dp)
        .clip(CircleShape)
        .background(accentColor),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = quality.badgeSymbol,
        style = MaterialTheme.typography.labelSmall.copy(
          fontFamily = MonoFontFamily,
          fontWeight = FontWeight.Bold,
        ),
        color = Color.White,
      )
    }
  }
}

/**
 * Action Row: exactly 25% / 25% / 50% one-line layout.
 * - Hint / Hide (25%): finds engine's best move for side to move, shows blue arrow. Reads "Hide" when active.
 * - Best (25%): disabled at start position. Shows engine's best move for previous position.
 * - Review (50%): filled button. Opens full Game Review summary page.
 */
@Composable
fun AnalysisActionRow(
  isHintActive: Boolean,
  isBestActive: Boolean,
  isBestEnabled: Boolean,
  isAnalyzing: Boolean,
  onHintClick: () -> Unit,
  onBestClick: () -> Unit,
  onReviewClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .testTag("action_controls_row"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Hint / Hide (25%)
    OutlinedButton(
      onClick = onHintClick,
      modifier = Modifier
        .weight(0.25f)
        .heightIn(min = 46.dp)
        .testTag("action_show_button"),
      contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
      shape = RoundedCornerShape(8.dp),
      border = ButtonDefaults.outlinedButtonBorder.copy(
        brush = SolidColor(if (isHintActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        width = if (isHintActive) 1.5.dp else 1.dp,
      ),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = if (isHintActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (isHintActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
      ),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        if (isAnalyzing) {
          CircularProgressIndicator(
            modifier = Modifier.size(14.dp),
            strokeWidth = 1.5.dp,
            color = MaterialTheme.colorScheme.primary,
          )
          Spacer(modifier = Modifier.width(4.dp))
        } else {
          Icon(
            imageVector = if (isHintActive) Icons.Outlined.VisibilityOff else ChessAnalysisIcons.PawnInHand,
            contentDescription = if (isHintActive) "Hide hint" else "Show hint",
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
        }
        Text(
          text = if (isHintActive) "Hide" else "Hint",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = if (isHintActive) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1,
        )
      }
    }

    // Best (25%) - DISABLED at starting position
    OutlinedButton(
      onClick = onBestClick,
      enabled = isBestEnabled,
      modifier = Modifier
        .weight(0.25f)
        .heightIn(min = 46.dp)
        .testTag("action_best_button"),
      contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
      shape = RoundedCornerShape(8.dp),
      border = ButtonDefaults.outlinedButtonBorder.copy(
        brush = SolidColor(
          if (!isBestEnabled) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
          else if (isBestActive) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant
        ),
        width = if (isBestActive) 1.5.dp else 1.dp,
      ),
      colors = ButtonDefaults.outlinedButtonColors(
        containerColor = if (isBestActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (isBestActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
      ),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = Icons.Filled.Star,
          contentDescription = "Best move arrow",
          modifier = Modifier.size(16.dp),
          tint = if (!isBestEnabled) {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
          } else if (isBestActive) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.onSurfaceVariant
          },
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = "Best",
          style = MaterialTheme.typography.labelSmall,
          fontWeight = if (isBestActive) FontWeight.Bold else FontWeight.Medium,
          maxLines = 1,
        )
      }
    }

    // Review (50%) - a real filled button
    Button(
      onClick = onReviewClick,
      modifier = Modifier
        .weight(0.50f)
        .heightIn(min = 46.dp)
        .testTag("action_review_button"),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
      shape = RoundedCornerShape(8.dp),
      colors = ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
      ),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Analytics,
          contentDescription = "Game Review",
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = "Review",
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
        )
      }
    }
  }
}

