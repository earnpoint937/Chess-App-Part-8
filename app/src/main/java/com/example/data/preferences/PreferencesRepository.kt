package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.assets.BoardThemeOption
import com.example.domain.assets.PieceSetOption
import com.example.domain.engine.AnalysisLimitMode
import com.example.domain.engine.DEFAULT_DEPTH
import com.example.domain.engine.DEFAULT_TIME_SECONDS
import com.example.domain.engine.ENGINE_MAX_DEPTH
import com.example.domain.engine.MAX_TIME_SECONDS
import com.example.domain.engine.MIN_DEPTH
import com.example.domain.engine.MIN_TIME_SECONDS
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EngineTypeOption
import com.example.domain.engine.SearchLimitsPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App theme options required by PRD Section 3:
 * Default must be LIGHT, with working DARK and SYSTEM options that persist across restarts.
 */
enum class AppThemeOption(val storageKey: String) {
  LIGHT("light"),
  DARK("dark"),
  SYSTEM("system");

  companion object {
    fun fromKey(key: String?): AppThemeOption =
      entries.firstOrNull { it.storageKey == key } ?: LIGHT
  }
}

/**
 * Evaluation bar placement options required by PRD Section 3:
 * Default is LEFT_VERTICAL, with TOP_HORIZONTAL option.
 */
enum class EvaluationBarPosition(val storageKey: String) {
  LEFT_VERTICAL("left_vertical"),
  TOP_HORIZONTAL("top_horizontal");

  companion object {
    fun fromKey(key: String?): EvaluationBarPosition =
      entries.firstOrNull { it.storageKey == key } ?: LEFT_VERTICAL
  }
}

data class UserPreferences(
  val appTheme: AppThemeOption = AppThemeOption.LIGHT,
  val evalBarPosition: EvaluationBarPosition = EvaluationBarPosition.LEFT_VERTICAL,
  val boardTheme: BoardThemeOption = BoardThemeOption.TOURNAMENT_GREEN,
  val pieceSet: PieceSetOption = PieceSetOption.MERIDIAN,
  val engineType: EngineTypeOption = EngineTypeOption.STOCKFISH_UCI,
  val engineSearchSettings: EngineSearchSettings = EngineSearchSettings(),
  val searchLimits: SearchLimitsPreset = SearchLimitsPreset.BALANCED,
  val availableCredits: Int = 1,
  val freeAllowanceUsed: Boolean = false,
  val useLimitedEngineForReviewUiTesting: Boolean = false,
)

class PreferencesRepository(context: Context) {
  private val prefs: SharedPreferences =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val _preferences = MutableStateFlow(readCurrentPreferences())
  val preferences: StateFlow<UserPreferences> = _preferences.asStateFlow()

  fun setAppTheme(theme: AppThemeOption) {
    prefs.edit().putString(KEY_APP_THEME, theme.storageKey).apply()
    _preferences.value = _preferences.value.copy(appTheme = theme)
  }

  fun setEvaluationBarPosition(position: EvaluationBarPosition) {
    prefs.edit().putString(KEY_EVAL_BAR_POSITION, position.storageKey).apply()
    _preferences.value = _preferences.value.copy(evalBarPosition = position)
  }

  fun setBoardTheme(boardTheme: BoardThemeOption) {
    prefs.edit().putString(KEY_BOARD_THEME, boardTheme.storageKey).apply()
    _preferences.value = _preferences.value.copy(boardTheme = boardTheme)
  }

  fun setPieceSet(pieceSet: PieceSetOption) {
    prefs.edit().putString(KEY_PIECE_SET, pieceSet.storageKey).apply()
    _preferences.value = _preferences.value.copy(pieceSet = pieceSet)
  }

  fun setEngineType(engineType: EngineTypeOption) {
    prefs.edit().putString(KEY_ENGINE_TYPE, engineType.storageKey).apply()
    _preferences.value = _preferences.value.copy(engineType = engineType)
  }

  fun setEngineSearchSettings(settings: EngineSearchSettings) {
    prefs.edit()
      .putFloat(KEY_TIME_SECONDS, settings.timeSeconds)
      .putInt(KEY_TARGET_DEPTH, settings.targetDepth)
      .apply()
    _preferences.value = _preferences.value.copy(engineSearchSettings = settings)
  }

  fun setSearchLimits(limits: SearchLimitsPreset) {
    prefs.edit().putString(KEY_SEARCH_LIMITS, limits.storageKey).apply()
    _preferences.value = _preferences.value.copy(searchLimits = limits)
  }

  fun setUseLimitedEngineForReviewUiTesting(enabled: Boolean) {
    // No-op: limited engine developer option removed
  }

  fun updateCredits(availableCredits: Int, freeAllowanceUsed: Boolean) {
    val clamped = availableCredits.coerceAtLeast(0)
    prefs.edit()
      .putInt(KEY_AVAILABLE_CREDITS, clamped)
      .putBoolean(KEY_FREE_ALLOWANCE_USED, freeAllowanceUsed)
      .apply()
    _preferences.value = _preferences.value.copy(
      availableCredits = clamped,
      freeAllowanceUsed = freeAllowanceUsed,
    )
  }

  private fun readCurrentPreferences(): UserPreferences {
    val themeKey = prefs.getString(KEY_APP_THEME, AppThemeOption.LIGHT.storageKey)
    val evalPosKey =
      prefs.getString(KEY_EVAL_BAR_POSITION, EvaluationBarPosition.LEFT_VERTICAL.storageKey)
    val boardThemeKey =
      prefs.getString(KEY_BOARD_THEME, BoardThemeOption.TOURNAMENT_GREEN.storageKey)
    val pieceSetKey =
      prefs.getString(KEY_PIECE_SET, PieceSetOption.MERIDIAN.storageKey)
    val resolvedPieceSet = PieceSetOption.fromKey(pieceSetKey)
    if (pieceSetKey == null || pieceSetKey == "neo" || pieceSetKey == "chessnut" || pieceSetKey == "standard_minimal" || pieceSetKey != resolvedPieceSet.storageKey) {
      prefs.edit().putString(KEY_PIECE_SET, resolvedPieceSet.storageKey).apply()
    }
    val engineTypeKey =
      prefs.getString(KEY_ENGINE_TYPE, EngineTypeOption.STOCKFISH_UCI.storageKey)
    val resolvedEngineType = EngineTypeOption.fromKey(engineTypeKey)
    if (engineTypeKey == null || engineTypeKey == EngineTypeOption.UNCONFIGURED.storageKey) {
      prefs.edit().putString(KEY_ENGINE_TYPE, resolvedEngineType.storageKey).apply()
    }
    val timeSeconds = prefs.getFloat(KEY_TIME_SECONDS, DEFAULT_TIME_SECONDS).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
    val targetDepth = prefs.getInt(KEY_TARGET_DEPTH, DEFAULT_DEPTH).coerceIn(MIN_DEPTH, ENGINE_MAX_DEPTH)
    val searchLimitsKey =
      prefs.getString(KEY_SEARCH_LIMITS, SearchLimitsPreset.BALANCED.storageKey)
    val credits = prefs.getInt(KEY_AVAILABLE_CREDITS, 1).coerceAtLeast(0)
    val freeUsed = prefs.getBoolean(KEY_FREE_ALLOWANCE_USED, false)
    if (prefs.contains(KEY_USE_LIMITED_ENGINE_REVIEW)) {
      prefs.edit().remove(KEY_USE_LIMITED_ENGINE_REVIEW).apply()
    }

    val searchSettings = EngineSearchSettings(
      timeSeconds = timeSeconds,
      targetDepth = targetDepth,
    )

    return UserPreferences(
      appTheme = AppThemeOption.fromKey(themeKey),
      evalBarPosition = EvaluationBarPosition.fromKey(evalPosKey),
      boardTheme = BoardThemeOption.fromKey(boardThemeKey),
      pieceSet = resolvedPieceSet,
      engineType = EngineTypeOption.fromKey(engineTypeKey),
      engineSearchSettings = searchSettings,
      searchLimits = SearchLimitsPreset.fromKey(searchLimitsKey),
      availableCredits = credits,
      freeAllowanceUsed = freeUsed,
      useLimitedEngineForReviewUiTesting = false,
    )
  }

  companion object {
    const val PREFS_NAME = "chess_analysis_preferences"
    private const val KEY_APP_THEME = "app_theme"
    private const val KEY_EVAL_BAR_POSITION = "eval_bar_position"
    private const val KEY_BOARD_THEME = "board_theme"
    private const val KEY_PIECE_SET = "piece_set"
    private const val KEY_ENGINE_TYPE = "engine_type"
    private const val KEY_TIME_SECONDS = "time_seconds"
    private const val KEY_TARGET_DEPTH = "target_depth"
    private const val KEY_SEARCH_LIMITS = "search_limits"
    private const val KEY_AVAILABLE_CREDITS = "available_credits"
    private const val KEY_FREE_ALLOWANCE_USED = "free_allowance_used"
    private const val KEY_USE_LIMITED_ENGINE_REVIEW = "use_limited_engine_review"
  }
}
