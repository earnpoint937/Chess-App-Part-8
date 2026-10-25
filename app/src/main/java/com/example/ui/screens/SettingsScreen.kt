package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.RadioButton
import com.example.domain.engine.EngineLog

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.domain.engine.ENGINE_MAX_DEPTH
import com.example.domain.engine.MAX_TIME_SECONDS
import com.example.domain.engine.MIN_DEPTH
import com.example.domain.engine.MIN_TIME_SECONDS
import com.example.domain.engine.TIME_SECONDS_STEP
import kotlin.math.roundToInt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.AppThemeOption
import com.example.data.preferences.EvaluationBarPosition
import com.example.domain.assets.BoardThemeOption
import com.example.domain.assets.ChessAssetCatalog
import com.example.domain.assets.PieceSetOption
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import com.example.domain.engine.AnalysisLimitMode
import com.example.domain.engine.EngineAnalysisResult
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EngineSelfTestResult
import com.example.domain.engine.EngineStatus
import com.example.domain.engine.EngineTypeOption
import com.example.domain.engine.SearchLimitsPreset
import com.example.ui.components.ChessAnalysisIcons
import com.example.ui.components.SegmentedOption
import com.example.ui.components.SegmentedOptionSelector
import com.example.ui.components.SettingsItemRow
import com.example.ui.theme.LocalChessBoardColors
import com.example.ui.theme.MonoFontFamily
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private enum class ActiveSettingsDialog {
  NONE,
  BOARD_THEME,
  PIECE_SET,
  ENGINE_SELECTOR,
  ENGINE_SETTINGS,
  OPEN_SOURCE_LICENSES,
}

@Composable
fun SettingsScreen(
  selectedTheme: AppThemeOption,
  selectedEvalBarPosition: EvaluationBarPosition,
  selectedBoardTheme: BoardThemeOption,
  selectedPieceSet: PieceSetOption,
  selectedEngineType: EngineTypeOption,
  selectedSearchSettings: EngineSearchSettings,
  selectedSearchLimits: SearchLimitsPreset,
  availableCredits: Int,
  onThemeSelected: (AppThemeOption) -> Unit,
  onEvalBarPositionSelected: (EvaluationBarPosition) -> Unit,
  onBoardThemeSelected: (BoardThemeOption) -> Unit,
  onPieceSetSelected: (PieceSetOption) -> Unit,
  onEngineTypeSelected: (EngineTypeOption) -> Unit,
  onEngineSearchSettingsSelected: (EngineSearchSettings) -> Unit,
  onSearchLimitsSelected: (SearchLimitsPreset) -> Unit,
  onOpenCreditsClick: () -> Unit,
  onBackClick: () -> Unit,
  engineStatus: EngineStatus = EngineStatus.Ready(
    engineName = "Stockfish 19",
    statusLabel = "Stockfish 19 ready",
  ),
  isRunningSelfTest: Boolean = false,
  selfTestResult: EngineSelfTestResult? = null,
  onRunEngineSelfTest: () -> Unit = {},
  onDismissEngineSelfTest: () -> Unit = {},
  onCopyDiagnosticInfo: () -> String = { "" },
  modifier: Modifier = Modifier,
) {

  BackHandler(onBack = onBackClick)

  var activeDialog by remember { mutableStateOf(ActiveSettingsDialog.NONE) }

  val engineStatusValueText = remember(engineStatus) {
    when (engineStatus) {
      is EngineStatus.Preparing -> engineStatus.message
      is EngineStatus.Ready -> {
        if (engineStatus.isFallback) {
          "Limited fallback engine • ${EngineAnalysisResult.LIMITED_FALLBACK_WARNING}"
        } else {
          "${engineStatus.engineName} ready (${engineStatus.threads}T • ${engineStatus.hashMb}MB Hash)"
        }
      }
      is EngineStatus.Searching -> "${engineStatus.engineName} searching..."
      is EngineStatus.Failed -> engineStatus.reason
      EngineStatus.Unconfigured -> "Stockfish 19 ready"
    }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("settings_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
      // Top Bar
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        IconButton(
          onClick = onBackClick,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("settings_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onBackground,
          )
        }
        Text(
          text = stringResource(R.string.settings_title),
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }

      // Appearance Section
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.settings_section_appearance),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Working App Theme Selector: Light (default), Dark, System
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_app_theme),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )

            val themeOptions = listOf(
              SegmentedOption(
                value = AppThemeOption.LIGHT,
                label = stringResource(R.string.theme_light),
                testTag = "theme_option_LIGHT",
              ),
              SegmentedOption(
                value = AppThemeOption.DARK,
                label = stringResource(R.string.theme_dark),
                testTag = "theme_option_DARK",
              ),
              SegmentedOption(
                value = AppThemeOption.SYSTEM,
                label = stringResource(R.string.theme_system),
                testTag = "theme_option_SYSTEM",
              ),
            )

            SegmentedOptionSelector(
              options = themeOptions,
              selectedValue = selectedTheme,
              onOptionSelected = onThemeSelected,
              modifier = Modifier.testTag("theme_selector"),
            )
          }
        }

        // Evaluation Bar Placement: Left vertical or Top horizontal
        Surface(
          modifier = Modifier.fillMaxWidth(),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surface,
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = stringResource(R.string.settings_eval_bar_position),
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )

            val evalBarOptions = listOf(
              SegmentedOption(
                value = EvaluationBarPosition.LEFT_VERTICAL,
                label = stringResource(R.string.eval_bar_left_vertical),
                testTag = "eval_bar_pos_LEFT_VERTICAL",
              ),
              SegmentedOption(
                value = EvaluationBarPosition.TOP_HORIZONTAL,
                label = stringResource(R.string.eval_bar_top_horizontal),
                testTag = "eval_bar_pos_TOP_HORIZONTAL",
              ),
            )

            SegmentedOptionSelector(
              options = evalBarOptions,
              selectedValue = selectedEvalBarPosition,
              onOptionSelected = onEvalBarPositionSelected,
              modifier = Modifier.testTag("eval_bar_position_selector"),
            )
          }
        }

        // Board Theme
        val boardColors = LocalChessBoardColors.current
        SettingsItemRow(
          title = stringResource(R.string.settings_board_theme),
          valueText = selectedBoardTheme.displayName,
          testTag = "settings_board_theme_row",
          onClick = { activeDialog = ActiveSettingsDialog.BOARD_THEME },
          leadingContent = {
            BoardSwatchPreview(
              lightColor = boardColors.lightSquare,
              darkColor = boardColors.darkSquare,
            )
          },
        )

        // Piece Set
        SettingsItemRow(
          title = stringResource(R.string.settings_piece_set),
          valueText = selectedPieceSet.displayName,
          testTag = "settings_piece_set_row",
          onClick = { activeDialog = ActiveSettingsDialog.PIECE_SET },
          leadingContent = {
            Icon(
              imageVector = ChessAnalysisIcons.Pawn,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
          },
        )
      }

      // Chess Engine Section
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = stringResource(R.string.settings_section_engine),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Analysis Engine Selector Row: "Stockfish 19 (native, default)" and "Stockfish 19 Lite (web engine, experimental)"
        SettingsItemRow(
          title = "Analysis engine",
          valueText = selectedEngineType.displayName,
          testTag = "settings_analysis_engine_row",
          onClick = { activeDialog = ActiveSettingsDialog.ENGINE_SELECTOR },
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.Memory,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
          },
        )

        // Engine Status Row
        SettingsItemRow(
          title = stringResource(R.string.settings_engine_select),
          valueText = engineStatusValueText,
          testTag = "settings_engine_select_row",
          onClick = onRunEngineSelfTest,
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
          },
        )


        // Engine Self-Test Button (runs `go depth 12` on starting position)
        SettingsItemRow(
          title = "Engine self-test",
          valueText = if (isRunningSelfTest) {
            "Running depth 12 self-test on starting position..."
          } else {
            "Start engine, run go depth 12 & verify output"
          },
          testTag = "settings_engine_self_test_button",
          onClick = onRunEngineSelfTest,
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.PlayArrow,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(22.dp),
            )
          },
        )

        // Game Analysis Settings (Time / Depth)
        SettingsItemRow(
          title = "Game Analysis Settings",
          valueText = selectedSearchSettings.displaySummary,
          testTag = "settings_engine_limits_row",
          onClick = { activeDialog = ActiveSettingsDialog.ENGINE_SETTINGS },
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.Tune,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
          },
        )

        // Open-source licenses (Stockfish 19 GPLv3 + Piece Set Credits)
        SettingsItemRow(
          title = "Open-source licenses",
          valueText = "Stockfish 19 (GPLv3), source offer & piece set credits",
          testTag = "settings_open_source_licenses_row",
          onClick = { activeDialog = ActiveSettingsDialog.OPEN_SOURCE_LICENSES },
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.Description,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
          },
        )

      }

      // Troubleshooting Section
      val context = LocalContext.current
      val clipboardManager = LocalClipboardManager.current
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Troubleshooting",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Copy Engine Log
        SettingsItemRow(
          title = "Copy engine log",
          valueText = "Copy the last 200 engine event lines to clipboard",
          testTag = "settings_copy_engine_log_row",
          onClick = {
            val logText = EngineLog.getFormattedLog()
            val lineCount = EngineLog.getLineCount()
            clipboardManager.setText(AnnotatedString(logText))
            Toast.makeText(context, "$lineCount engine log lines copied to clipboard", Toast.LENGTH_SHORT).show()
          },
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.ContentCopy,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
          },
        )

        // Copy Diagnostic Info
        SettingsItemRow(
          title = "Copy diagnostic info",
          valueText = "Copy device, WebView, memory and engine telemetry",
          testTag = "settings_copy_diagnostic_info_row",
          onClick = {
            val diagReport = onCopyDiagnosticInfo()
            clipboardManager.setText(AnnotatedString(diagReport))
            Toast.makeText(context, "Diagnostic info copied to clipboard", Toast.LENGTH_SHORT).show()
          },
          leadingContent = {
            Icon(
              imageVector = Icons.Outlined.BugReport,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
          },
        )
      }

      Spacer(modifier = Modifier.height(16.dp))
    }

    // Engine Self-Test Result Dialog
    if (selfTestResult != null) {
      EngineSelfTestDialog(
        result = selfTestResult,
        onDismiss = onDismissEngineSelfTest,
        onRetry = onRunEngineSelfTest,
      )
    }

    // Dialogs
    when (activeDialog) {
      ActiveSettingsDialog.ENGINE_SELECTOR -> {
        EngineSelectorDialog(
          selectedEngineType = selectedEngineType,
          onEngineTypeSelected = {
            onEngineTypeSelected(it)
            activeDialog = ActiveSettingsDialog.NONE
          },
          onDismiss = { activeDialog = ActiveSettingsDialog.NONE },
        )
      }

      ActiveSettingsDialog.BOARD_THEME -> {
        BoardThemePickerDialog(
          selectedTheme = selectedBoardTheme,
          onThemeSelected = {
            onBoardThemeSelected(it)
            activeDialog = ActiveSettingsDialog.NONE
          },
          onDismiss = { activeDialog = ActiveSettingsDialog.NONE },
        )
      }

      ActiveSettingsDialog.PIECE_SET -> {
        PieceSetPickerDialog(
          selectedPieceSet = selectedPieceSet,
          onPieceSetSelected = {
            onPieceSetSelected(it)
            activeDialog = ActiveSettingsDialog.NONE
          },
          onDismiss = { activeDialog = ActiveSettingsDialog.NONE },
        )
      }

      ActiveSettingsDialog.ENGINE_SETTINGS -> {
        EngineAnalysisSettingsDialog(
          currentSettings = selectedSearchSettings,
          onSaveSettings = {
            onEngineSearchSettingsSelected(it)
            activeDialog = ActiveSettingsDialog.NONE
          },
          onDismiss = { activeDialog = ActiveSettingsDialog.NONE },
        )
      }

      ActiveSettingsDialog.OPEN_SOURCE_LICENSES -> {
        OpenSourceLicensesDialog(
          onDismiss = { activeDialog = ActiveSettingsDialog.NONE },
        )
      }


      ActiveSettingsDialog.NONE -> Unit
    }
  }
}

@Composable
private fun EngineSelfTestDialog(
  result: EngineSelfTestResult,
  onDismiss: () -> Unit,
  onRetry: () -> Unit = {},
) {
  val clipboardManager = LocalClipboardManager.current
  val numberFormat = remember { NumberFormat.getIntegerInstance(Locale.US) }
  var copiedFeedback by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("engine_self_test_dialog"),
    title = {
      Text(
        text = "Engine Self-Test Result",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = if (result.success) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
          } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = if (result.success) {
                "${result.engineName} ready"
              } else if (result.isLiteEngine) {
                "Stockfish 19 Lite could not start"
              } else {
                EngineAnalysisResult.LIMITED_FALLBACK_WARNING
              },
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = if (result.success) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onErrorContainer
              },
              modifier = Modifier.testTag("self_test_status_headline"),
            )
            if (result.fallbackReason != null) {
              val errorLabel = if (result.isLiteEngine) "Stockfish 19 Lite error" else "Native binary error"
              Text(
                text = "$errorLabel: ${result.fallbackReason}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.testTag("self_test_error_reason"),
              )
            }
          }
        }

        if (copiedFeedback) {
          Text(
            text = "Diagnostic info copied to clipboard",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("self_test_copied_confirmation"),
          )
        }

        SelfTestMetricRow(
          label = "Engine Name / Version",
          value = result.engineName,
          testTag = "self_test_engine_name",
        )
        SelfTestMetricRow(
          label = "Best Move (depth 12)",
          value = buildString {
            append(result.bestMoveUci ?: "—")
            if (!result.bestMoveSan.isNullOrBlank()) {
              append(" (${result.bestMoveSan})")
            }
          },
          testTag = "self_test_best_move",
        )
        SelfTestMetricRow(
          label = "Score (White perspective)",
          value = result.evaluation.formattedDisplay(),
          testTag = "self_test_score",
        )
        if (result.wdl != null) {
          SelfTestMetricRow(
            label = "WDL (White)",
            value = result.wdl.formattedSummary(),
            testTag = "self_test_wdl",
          )
        }
        SelfTestMetricRow(
          label = "Depth Reached",
          value = if (result.selectiveDepthReached != null) {
            "${result.depthReached} / ${result.selectiveDepthReached} ply"
          } else {
            "${result.depthReached} ply"
          },
          testTag = "self_test_depth",
        )
        SelfTestMetricRow(
          label = "Speed (nodes/s)",
          value = "${numberFormat.format(result.nodesPerSecond ?: 0L)} nps",
          testTag = "self_test_nps",
        )
        SelfTestMetricRow(
          label = "NNUE Evaluation",
          value = if (result.isNnueEnabled) "Enabled (${result.nnueStatusText})" else "Disabled",
          testTag = "self_test_nnue_status",
        )
        SelfTestMetricRow(
          label = "Device ABI List",
          value = result.cpuAbis.ifBlank { "unknown" },
          testTag = "self_test_device_abis",
        )
        SelfTestMetricRow(
          label = "nativeLibraryDir",
          value = result.nativeLibraryDirPath.ifBlank { "N/A" },
          testTag = "self_test_native_lib_dir",
        )
        SelfTestMetricRow(
          label = "Binary Used",
          value = result.libStockfishUsed.ifBlank { "N/A" },
          testTag = "self_test_binary_used",
        )
        SelfTestMetricRow(
          label = "Brain File",
          value = "${result.brainFilePath} (${numberFormat.format(result.brainFileSizeBytes)} bytes)",
          testTag = "self_test_brain_file",
        )
        SelfTestMetricRow(
          label = "Search Command",
          value = "go depth 12 (startpos)",
        )
        SelfTestMetricRow(
          label = "Nodes Searched",
          value = result.nodesSearched?.let { numberFormat.format(it) } ?: "—",
          testTag = "self_test_nodes",
        )
        if (result.isNativeStockfish) {
          SelfTestMetricRow(
            label = "UCI Options",
            value = "${result.configuredThreads} threads • ${result.configuredHashMb} MB Hash (${result.reportedOptionsCount} options)",
          )
        }

        HorizontalDivider()

        // Full Diagnostic Block (tried path, exists/executable, CPU ABI list, Android version, exception, exit code, stderr)
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("self_test_diagnostics_box"),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = "Diagnostic Info",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = result.buildDiagnosticReport(),
              style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("self_test_diagnostic_text"),
            )
          }
        }
      }
    },
    dismissButton = {
      TextButton(
        onClick = {
          clipboardManager.setText(AnnotatedString(result.buildDiagnosticReport()))
          copiedFeedback = true
        },
        modifier = Modifier.testTag("copy_diagnostic_info_button"),
      ) {
        Text("Copy diagnostic info")
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!result.success) {
          Button(
            onClick = {
              onDismiss()
              onRetry()
            },
            modifier = Modifier.testTag("self_test_retry_button"),
          ) {
            Text("Retry")
          }
        }
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("self_test_close_button"),
        ) {
          Text("Close")
        }
      }
    },
  )
}

@Composable
private fun SelfTestMetricRow(
  label: String,
  value: String,
  testTag: String? = null,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodySmall.copy(
        fontFamily = MonoFontFamily,
        fontWeight = FontWeight.SemiBold,
      ),
      color = MaterialTheme.colorScheme.onSurface,
      modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier,
    )
  }
}

@Composable
private fun OpenSourceLicensesDialog(
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  var showFullGplText by remember { mutableStateOf(false) }
  var showFullStockfishJsText by remember { mutableStateOf(false) }
  val gplLicenseText = remember(context, showFullGplText) {
    if (!showFullGplText) {
      null
    } else {
      runCatching {
        context.assets.open("licenses/STOCKFISH_GPLv3.txt").bufferedReader().use { it.readText() }
      }.getOrDefault("GNU General Public License v3.0 — see https://www.gnu.org/licenses/gpl-3.0.html")
    }
  }
  val stockfishJsLicenseText = remember(context, showFullStockfishJsText) {
    if (!showFullStockfishJsText) {
      null
    } else {
      runCatching {
        context.assets.open("licenses/STOCKFISH_JS_GPLv3.txt").bufferedReader().use { it.readText() }
      }.getOrDefault("GNU General Public License v3.0 — see https://www.gnu.org/licenses/gpl-3.0.html")
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("open_source_licenses_dialog"),
    title = {
      Text(
        text = "Open-Source Licenses & Credits",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Stockfish 19 GPLv3 Section
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Stockfish 19 Chess Engine (GPLv3)",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "This application builds the Stockfish 19 chess engine from the official Stockfish 19 source (tag sf_19, GPLv3, https://github.com/official-stockfish/Stockfish/tree/sf_19) with the official neural network nn-1a298aa575a0.nnue, copyright © Tord Romstad, Marco Costalba, Joona Kiiski, Gary Linscott, and the Stockfish developers.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Stockfish is free software distributed under the GNU General Public License version 3 (GPLv3). Under GPLv3, you are free to copy, modify, and redistribute Stockfish.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Official Stockfish Source:\nhttps://github.com/official-stockfish/Stockfish",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.testTag("license_stockfish_source_url"),
            )
            Text(
              text = "Application Source & GPLv3 Source Offer:\nComplete corresponding machine-readable source code for this application and the bundled Stockfish 19 engine is included in the project repository (CREDITS.md & app/src/main/assets/licenses/STOCKFISH_GPLv3.txt) and provided under GPLv3 Section 6.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("license_source_offer_text"),
            )
            TextButton(
              onClick = { showFullGplText = !showFullGplText },
              modifier = Modifier.testTag("toggle_full_gpl_text_button"),
            ) {
              Text(if (showFullGplText) "Hide Full GPLv3 License Text" else "View Full GPLv3 License Text")
            }
            if (showFullGplText && gplLicenseText != null) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = gplLicenseText,
                  style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier
                    .padding(10.dp)
                    .testTag("full_gpl_license_text"),
                )
              }
            }
          }
        }

        // Stockfish.js Section
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.surfaceContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Stockfish 19 Lite — Stockfish.js (GPLv3)",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Stockfish.js is copyright © Chess.com LLC and Nathan Rugg. Distributed under the GNU General Public License version 3 (GPLv3).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Official Repository:\nhttps://github.com/nmrugg/stockfish.js",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.testTag("license_stockfish_js_source_url"),
            )
            TextButton(
              onClick = { showFullStockfishJsText = !showFullStockfishJsText },
              modifier = Modifier.testTag("toggle_stockfish_js_license_button"),
            ) {
              Text(if (showFullStockfishJsText) "Hide Full Stockfish.js License Text" else "View Full Stockfish.js License Text")
            }
            if (showFullStockfishJsText && stockfishJsLicenseText != null) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = stockfishJsLicenseText,
                  style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier
                    .padding(10.dp)
                    .testTag("stockfish_js_license_text"),
                )
              }
            }
          }
        }

        HorizontalDivider()


        // Piece-set credits from CREDITS.md
        Text(
          text = "Bundled Chess Piece Sets (CREDITS.md)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )

        val pieceCredits = listOf(
          Triple("Cburnett Classic", "Colin M.L. Burnett", "GPLv2+ / CC BY-SA 3.0"),
          Triple("Merida Print", "Armando Hernandez Marroquin", "GPLv2+ / CC BY-SA compatible"),
          Triple("Alpha Classic", "Eric Bentzen / Lichess", "GPLv2+ / CC BY-SA compatible"),
          Triple("Gioco Wood", "Sad Knight / Lichess open assets", "Open-source Vector Assets"),
          Triple("Companion Club", "Companion (Lichess piece set)", "CC BY-SA 3.0 / GPLv2+"),
          Triple("Kosal Modern", "Kosal Sen / Lichess", "GPLv3 / CC BY-SA 3.0"),
          Triple("Leipzig Diagram", "Armando Hernandez Marroquin", "Freeware / Open Font License"),
          Triple("MPChess Precision", "Maxime Chupin", "GNU GPLv3+"),
        )

        pieceCredits.forEach { (name, author, license) ->
          Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = name,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Author: $author • License: $license",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("close_licenses_dialog_button"),
      ) {
        Text("Done")
      }
    },
  )
}

@Composable
private fun EngineSelectorDialog(
  selectedEngineType: EngineTypeOption,
  onEngineTypeSelected: (EngineTypeOption) -> Unit,
  onDismiss: () -> Unit,
) {
  val engineOptions = listOf(
    Triple(
      EngineTypeOption.STOCKFISH_UCI,
      "Stockfish 19 (native, default)",
      "Full strength, multi-threaded NNUE",
    ),
    Triple(
      EngineTypeOption.STOCKFISH_LITE,
      "Stockfish 19 Lite (web engine, experimental)",
      "Single-threaded WASM, no NNUE file needed, slower",
    ),
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("engine_selector_dialog"),
    title = {
      Text(
        text = "Analysis engine",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        engineOptions.forEach { (option, title, description) ->
          val isSelected = option == selectedEngineType
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isSelected) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
            } else {
              MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
            },
            border = if (isSelected) {
              BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
            } else null,
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                onEngineTypeSelected(option)
                onDismiss()
              }
              .testTag("engine_option_${option.storageKey}"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              RadioButton(
                selected = isSelected,
                onClick = {
                  onEngineTypeSelected(option)
                  onDismiss()
                },
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = title,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = description,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.testTag("close_engine_selector_dialog_button"),
      ) {
        Text("Done")
      }
    },
  )
}


/**
 * Item 5: Piece Set Picker
 * - Grid of cards.
 * - Each card shows ONLY that set's real bishop asset, large (54dp) and consistently sized.
 * - No long text names.
 * - Mark the selected card clearly (border and check badge).
 * - Tapping applies the full set to every board screen and persists.
 */
@Composable
private fun PieceSetPickerDialog(
  selectedPieceSet: PieceSetOption,
  onPieceSetSelected: (PieceSetOption) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val pieceOptions = PieceSetOption.pickerOptions

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("piece_set_dialog"),
    title = {
      Text(
        text = "Piece Set",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Render 2 rows of 5 cards (5 columns)
        pieceOptions.chunked(5).forEach { rowOptions ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            rowOptions.forEach { option ->
              val isSelected = option == selectedPieceSet
              val bishopBitmap = remember(option, context) {
                ChessAssetCatalog.loadPieceBitmap(
                  context = context,
                  type = PieceType.BISHOP,
                  color = PieceColor.WHITE,
                  pieceSet = option,
                )
              }

              Card(
                modifier = Modifier
                  .weight(1f)
                  .aspectRatio(1f)
                  .testTag("piece_set_option_${option.name}")
                  .clickable { onPieceSetSelected(option) },
                shape = RoundedCornerShape(10.dp),
                border = if (isSelected) {
                  androidx.compose.foundation.BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                  androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                colors = CardDefaults.cardColors(
                  containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                  } else {
                    MaterialTheme.colorScheme.surfaceContainer
                  },
                ),
              ) {
                Box(
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  if (bishopBitmap != null) {
                    Image(
                      bitmap = bishopBitmap,
                      contentDescription = option.displayName,
                      modifier = Modifier.fillMaxSize(0.85f),
                    )
                  } else {
                    Icon(
                      imageVector = ChessAnalysisIcons.Pawn,
                      contentDescription = option.displayName,
                      modifier = Modifier.fillMaxSize(0.7f),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  if (isSelected) {
                    Box(
                      modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                      contentAlignment = Alignment.Center,
                    ) {
                      Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        modifier = Modifier.size(10.dp),
                        tint = MaterialTheme.colorScheme.onPrimary,
                      )
                    }
                  }
                }
              }
            }
            repeat(5 - rowOptions.size) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Done")
      }
    },
  )
}

/**
 * Item 6: Board Theme Picker
 * - Cards with real miniature boards using each theme's actual colors.
 * - Selected state clear (2.5dp primary border and checkmark).
 * - Applies immediately and persists. Default stays tournament green.
 */
@Composable
private fun BoardThemePickerDialog(
  selectedTheme: BoardThemeOption,
  onThemeSelected: (BoardThemeOption) -> Unit,
  onDismiss: () -> Unit,
) {
  val themes = BoardThemeOption.entries

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("board_theme_dialog"),
    title = {
      Text(
        text = "Board Theme",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        themes.chunked(2).forEach { rowThemes ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            rowThemes.forEach { theme ->
              val isSelected = theme == selectedTheme

              Card(
                modifier = Modifier
                  .weight(1f)
                  .testTag("board_theme_option_${theme.name}")
                  .clickable { onThemeSelected(theme) },
                shape = RoundedCornerShape(12.dp),
                border = if (isSelected) {
                  androidx.compose.foundation.BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                  androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                colors = CardDefaults.cardColors(
                  containerColor = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                  } else {
                    MaterialTheme.colorScheme.surface
                  },
                ),
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Box(contentAlignment = Alignment.TopEnd) {
                    MiniCheckerboardPreview(
                      lightColor = theme.lightSquareLightMode,
                      darkColor = theme.darkSquareLightMode,
                      modifier = Modifier.size(56.dp),
                    )
                    if (isSelected) {
                      Box(
                        modifier = Modifier
                          .size(16.dp)
                          .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                      ) {
                        Icon(
                          imageVector = Icons.Filled.Check,
                          contentDescription = "Selected",
                          modifier = Modifier.size(10.dp),
                          tint = MaterialTheme.colorScheme.onPrimary,
                        )
                      }
                    }
                  }
                  Text(
                    text = theme.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
            if (rowThemes.size == 1) {
              Spacer(modifier = Modifier.weight(1f))
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text("Done")
      }
    },
  )
}

/**
 * Game Analysis Settings Dialog
 * - Time: user-editable seconds (0.5 to 5.0 s, step 0.5, default 1.0 s).
 * - Depth: user-editable depth (6 to 30 ply, default 15 ply).
 * - Both always active; search sends "go depth D movetime T".
 */
@Composable
private fun EngineAnalysisSettingsDialog(
  currentSettings: EngineSearchSettings,
  onSaveSettings: (EngineSearchSettings) -> Unit,
  onDismiss: () -> Unit,
) {
  var timeSeconds by remember { mutableFloatStateOf(currentSettings.timeSeconds) }
  var targetDepth by remember { mutableIntStateOf(currentSettings.targetDepth) }

  AlertDialog(
    onDismissRequest = onDismiss,
    modifier = Modifier.testTag("engine_analysis_settings_dialog"),
    title = {
      Text(
        text = "Game Analysis Settings",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("uniform_analysis_section"),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          // Time Control Section (snapping slider & -/+ stepper, steps 0.5s)
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("time_control_section"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Time Limit",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = String.format(Locale.US, "%.1f s", timeSeconds),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("time_seconds_display"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              FilledTonalIconButton(
                onClick = {
                  if (timeSeconds > MIN_TIME_SECONDS + 0.05f) {
                    val next = (timeSeconds - TIME_SECONDS_STEP).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
                    timeSeconds = (next * 2f).roundToInt() / 2f
                  }
                },
                enabled = timeSeconds > MIN_TIME_SECONDS + 0.05f,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("time_stepper_decrease"),
              ) {
                Text("-", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
              }

              Slider(
                value = timeSeconds.coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS),
                onValueChange = {
                  val snapped = ((it * 2f).roundToInt() / 2f).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
                  timeSeconds = snapped
                },
                valueRange = MIN_TIME_SECONDS..MAX_TIME_SECONDS,
                steps = 8,
                enabled = true,
                modifier = Modifier
                  .weight(1f)
                  .testTag("time_seconds_slider"),
              )

              FilledTonalIconButton(
                onClick = {
                  if (timeSeconds < MAX_TIME_SECONDS - 0.05f) {
                    val next = (timeSeconds + TIME_SECONDS_STEP).coerceIn(MIN_TIME_SECONDS, MAX_TIME_SECONDS)
                    timeSeconds = (next * 2f).roundToInt() / 2f
                  }
                },
                enabled = timeSeconds < MAX_TIME_SECONDS - 0.05f,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("time_stepper_increase"),
              ) {
                Text("+", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("0.5s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text("1.0s (Default)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text("5.0s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }

          // Depth Control Section (15 default, range 6..30)
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("depth_control_section"),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column {
                Text(
                  text = "Target Depth",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Max 30 ply",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.testTag("depth_safety_cap_label"),
                )
              }
              Text(
                text = "$targetDepth ply",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("target_depth_display"),
              )
            }

            Slider(
              value = targetDepth.toFloat(),
              onValueChange = {
                targetDepth = it.roundToInt().coerceIn(MIN_DEPTH, ENGINE_MAX_DEPTH)
              },
              valueRange = 6f..30f,
              steps = 23,
              enabled = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("target_depth_slider"),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text("6 ply", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text("15 ply (Default)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text("30 ply", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSaveSettings(
            EngineSearchSettings(
              timeSeconds = timeSeconds,
              targetDepth = targetDepth,
            )
          )
        },
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = Modifier.testTag("save_engine_settings_button"),
      ) {
        Text("Save")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancel")
      }
    },
  )
}

@Composable
private fun MiniCheckerboardPreview(
  lightColor: Color,
  darkColor: Color,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
  ) {
    for (row in 0..3) {
      Row(modifier = Modifier.weight(1f)) {
        for (col in 0..3) {
          val isLight = (row + col) % 2 == 0
          Box(
            modifier = Modifier
              .weight(1f)
              .fillMaxSize()
              .background(if (isLight) lightColor else darkColor),
          )
        }
      }
    }
  }
}

@Composable
private fun BoardSwatchPreview(
  lightColor: Color,
  darkColor: Color,
) {
  Column(
    modifier = Modifier
      .size(28.dp)
      .clip(RoundedCornerShape(4.dp))
      .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(4.dp)),
  ) {
    Row(modifier = Modifier.weight(1f)) {
      Box(modifier = Modifier.weight(1f).fillMaxSize().background(lightColor))
      Box(modifier = Modifier.weight(1f).fillMaxSize().background(darkColor))
    }
    Row(modifier = Modifier.weight(1f)) {
      Box(modifier = Modifier.weight(1f).fillMaxSize().background(darkColor))
      Box(modifier = Modifier.weight(1f).fillMaxSize().background(lightColor))
    }
  }
}
