package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AppThemeOption
import com.example.domain.assets.BoardThemeOption

private val LightColorScheme = lightColorScheme(
  primary = LightPrimary,
  onPrimary = LightOnPrimary,
  primaryContainer = LightPrimaryContainer,
  onPrimaryContainer = LightOnPrimaryContainer,
  secondary = LightSecondary,
  onSecondary = LightOnSecondary,
  secondaryContainer = LightSecondaryContainer,
  onSecondaryContainer = LightOnSecondaryContainer,
  background = LightBackground,
  onBackground = LightOnBackground,
  surface = LightSurface,
  onSurface = LightOnSurface,
  surfaceVariant = LightSurfaceVariant,
  onSurfaceVariant = LightOnSurfaceVariant,
  surfaceContainer = LightSurfaceContainer,
  outline = LightOutline,
  outlineVariant = LightOutlineVariant,
)

private val DarkColorScheme = darkColorScheme(
  primary = DarkPrimary,
  onPrimary = DarkOnPrimary,
  primaryContainer = DarkPrimaryContainer,
  onPrimaryContainer = DarkOnPrimaryContainer,
  secondary = DarkSecondary,
  onSecondary = DarkOnSecondary,
  secondaryContainer = DarkSecondaryContainer,
  onSecondaryContainer = DarkOnSecondaryContainer,
  background = DarkBackground,
  onBackground = DarkOnBackground,
  surface = DarkSurface,
  onSurface = DarkOnSurface,
  surfaceVariant = DarkSurfaceVariant,
  onSurfaceVariant = DarkOnSurfaceVariant,
  surfaceContainer = DarkSurfaceContainer,
  outline = DarkOutline,
  outlineVariant = DarkOutlineVariant,
)

val AppShapes = Shapes(
  extraSmall = RoundedCornerShape(6.dp),
  small = RoundedCornerShape(8.dp),
  medium = RoundedCornerShape(12.dp),
  large = RoundedCornerShape(16.dp),
  extraLarge = RoundedCornerShape(20.dp),
)

@Immutable
data class ChessBoardColors(
  val lightSquare: Color,
  val darkSquare: Color,
  val highlightLightSquare: Color,
  val highlightDarkSquare: Color,
  val evalWhiteFill: Color,
  val evalBlackFill: Color,
  val legalDotLightSquare: Color,
  val legalDotDarkSquare: Color,
  val captureRingLightSquare: Color,
  val captureRingDarkSquare: Color,
)

val LocalChessBoardColors = staticCompositionLocalOf {
  ChessBoardColors(
    lightSquare = BoardThemeOption.TOURNAMENT_GREEN.lightSquareLightMode,
    darkSquare = BoardThemeOption.TOURNAMENT_GREEN.darkSquareLightMode,
    highlightLightSquare = BoardThemeOption.TOURNAMENT_GREEN.highlightLightSquare,
    highlightDarkSquare = BoardThemeOption.TOURNAMENT_GREEN.highlightDarkSquare,
    evalWhiteFill = EvalWhiteFill,
    evalBlackFill = EvalBlackFill,
    legalDotLightSquare = BoardThemeOption.TOURNAMENT_GREEN.getLegalDotColor(isLightSquare = true, isDarkMode = false),
    legalDotDarkSquare = BoardThemeOption.TOURNAMENT_GREEN.getLegalDotColor(isLightSquare = false, isDarkMode = false),
    captureRingLightSquare = BoardThemeOption.TOURNAMENT_GREEN.getCaptureRingColor(isLightSquare = true, isDarkMode = false),
    captureRingDarkSquare = BoardThemeOption.TOURNAMENT_GREEN.getCaptureRingColor(isLightSquare = false, isDarkMode = false),
  )
}

@Composable
fun ChessAnalysisTheme(
  themeOption: AppThemeOption = AppThemeOption.LIGHT,
  boardTheme: BoardThemeOption = BoardThemeOption.TOURNAMENT_GREEN,
  content: @Composable () -> Unit,
) {
  val useDarkTheme = when (themeOption) {
    AppThemeOption.LIGHT -> false
    AppThemeOption.DARK -> true
    AppThemeOption.SYSTEM -> isSystemInDarkTheme()
  }

  val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme
  val boardColors = if (useDarkTheme) {
    ChessBoardColors(
      lightSquare = boardTheme.lightSquareDarkMode,
      darkSquare = boardTheme.darkSquareDarkMode,
      highlightLightSquare = boardTheme.highlightLightSquare,
      highlightDarkSquare = boardTheme.highlightDarkSquare,
      evalWhiteFill = EvalWhiteFill,
      evalBlackFill = EvalBlackFill,
      legalDotLightSquare = boardTheme.getLegalDotColor(isLightSquare = true, isDarkMode = true),
      legalDotDarkSquare = boardTheme.getLegalDotColor(isLightSquare = false, isDarkMode = true),
      captureRingLightSquare = boardTheme.getCaptureRingColor(isLightSquare = true, isDarkMode = true),
      captureRingDarkSquare = boardTheme.getCaptureRingColor(isLightSquare = false, isDarkMode = true),
    )
  } else {
    ChessBoardColors(
      lightSquare = boardTheme.lightSquareLightMode,
      darkSquare = boardTheme.darkSquareLightMode,
      highlightLightSquare = boardTheme.highlightLightSquare,
      highlightDarkSquare = boardTheme.highlightDarkSquare,
      evalWhiteFill = EvalWhiteFill,
      evalBlackFill = EvalBlackFill,
      legalDotLightSquare = boardTheme.getLegalDotColor(isLightSquare = true, isDarkMode = false),
      legalDotDarkSquare = boardTheme.getLegalDotColor(isLightSquare = false, isDarkMode = false),
      captureRingLightSquare = boardTheme.getCaptureRingColor(isLightSquare = true, isDarkMode = false),
      captureRingDarkSquare = boardTheme.getCaptureRingColor(isLightSquare = false, isDarkMode = false),
    )
  }

  CompositionLocalProvider(LocalChessBoardColors provides boardColors) {
    MaterialTheme(
      colorScheme = colorScheme,
      typography = Typography,
      shapes = AppShapes,
      content = content,
    )
  }
}

// Keep alias for any template preview compatibility
@Composable
fun MyApplicationTheme(
  darkTheme: Boolean = false,
  content: @Composable () -> Unit,
) {
  ChessAnalysisTheme(
    themeOption = if (darkTheme) AppThemeOption.DARK else AppThemeOption.LIGHT,
    content = content,
  )
}
