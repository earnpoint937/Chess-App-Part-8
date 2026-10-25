package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.games.SavedGame
import com.example.data.games.SavedGamesFilter
import com.example.ui.PgnEntryMode
import com.example.ui.components.PrimaryActionButton
import com.example.ui.components.SecondaryActionButton
import com.example.ui.components.SegmentedOption
import com.example.ui.components.SegmentedOptionSelector
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  availableCredits: Int,
  savedGames: List<SavedGame>,
  savedGamesFilter: SavedGamesFilter,
  gamePendingDelete: SavedGame?,
  pgnEntryMode: PgnEntryMode,
  pastedPgnText: String,
  pgnValidationMessage: String?,
  onAnalyzeGameClick: () -> Unit,
  onStartAnalysisClick: () -> Unit,
  onCreditsClick: () -> Unit,
  onSettingsClick: () -> Unit,
  onFilterChanged: (SavedGamesFilter) -> Unit,
  onOpenSavedGame: (SavedGame) -> Unit,
  onToggleFavoriteGame: (String) -> Unit,
  onRequestDeleteGame: (SavedGame) -> Unit,
  onConfirmRemoveFromRecentOnly: (String) -> Unit,
  onConfirmDeleteEverywhere: (String) -> Unit,
  onCancelDeleteGame: () -> Unit,
  onSelectPastePgn: () -> Unit,
  onSelectImportPgnFile: () -> Unit,
  onUpdatePastedPgn: (String) -> Unit,
  onLoadPgnGame: (String) -> Unit,
  onDismissPgnSheet: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val pgnFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      val content = runCatching {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
      }.getOrNull()
      if (!content.isNullOrBlank()) {
        onLoadPgnGame(content)
      } else {
        onLoadPgnGame("")
      }
    }
  }

  val displayedGames = when (savedGamesFilter) {
    SavedGamesFilter.ALL_GAMES -> savedGames.filter { it.inRecentHistory }
    SavedGamesFilter.FAVORITES -> savedGames.filter { it.isFavorite }
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("home_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
      // Top Bar: Compact app title + tappable token/credit pill + Settings icon
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Text(
            text = stringResource(R.string.home_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag("home_app_title"),
          )
          Text(
            text = stringResource(R.string.home_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          // Compact tappable token/credit indicator near the Settings icon (Work Package 2A)
          Surface(
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(20.dp))
              .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(20.dp),
              )
              .clickable(
                role = Role.Button,
                onClick = onCreditsClick,
              )
              .semantics {
                contentDescription = "Analysis credits: $availableCredits"
              }
              .testTag("home_credits_indicator"),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Outlined.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "$availableCredits",
                style = MaterialTheme.typography.labelLarge.copy(
                  fontFamily = MonoFontFamily,
                  fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
              )
            }
          }

          IconButton(
            onClick = onSettingsClick,
            modifier = Modifier
              .minimumInteractiveComponentSize()
              .testTag("home_settings_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Settings,
              contentDescription = stringResource(R.string.settings_title),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(32.dp))

      // Primary and Secondary Actions
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        PrimaryActionButton(
          text = stringResource(R.string.action_analyze_game),
          icon = Icons.Outlined.UploadFile,
          onClick = onAnalyzeGameClick,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("analyze_game_button"),
        )

        SecondaryActionButton(
          text = stringResource(R.string.action_start_analysis),
          icon = Icons.Outlined.GridOn,
          onClick = onStartAnalysisClick,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("start_analysis_button"),
        )
      }

      Spacer(modifier = Modifier.height(36.dp))

      // Recent Games Header & All Games / Favorites Filter
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = stringResource(R.string.recent_games_title),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onBackground,
          modifier = Modifier.testTag("recent_games_header"),
        )

        val filterOptions = listOf(
          SegmentedOption(
            value = SavedGamesFilter.ALL_GAMES,
            label = stringResource(R.string.filter_all_games),
            testTag = "filter_all_games",
          ),
          SegmentedOption(
            value = SavedGamesFilter.FAVORITES,
            label = stringResource(R.string.filter_favorites),
            testTag = "filter_favorites",
          ),
        )

        SegmentedOptionSelector(
          options = filterOptions,
          selectedValue = savedGamesFilter,
          onOptionSelected = onFilterChanged,
          modifier = Modifier.testTag("saved_games_filter_selector"),
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      if (displayedGames.isEmpty()) {
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("recent_games_empty_state"),
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = if (savedGamesFilter == SavedGamesFilter.FAVORITES) {
                Icons.Outlined.FavoriteBorder
              } else {
                Icons.Outlined.History
              },
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
              modifier = Modifier.size(24.dp),
            )
            Text(
              text = if (savedGamesFilter == SavedGamesFilter.FAVORITES) {
                stringResource(R.string.favorites_empty_title)
              } else {
                stringResource(R.string.recent_games_empty_title)
              },
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = if (savedGamesFilter == SavedGamesFilter.FAVORITES) {
                stringResource(R.string.favorites_empty_body)
              } else {
                stringResource(R.string.recent_games_empty_body)
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("recent_games_list"),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          displayedGames.forEach { game ->
            SavedGameListItem(
              game = game,
              onClick = { onOpenSavedGame(game) },
              onToggleFavorite = { onToggleFavoriteGame(game.id) },
              onDeleteClick = { onRequestDeleteGame(game) },
            )
          }
        }
      }
    }

    // Delete Confirmation Dialog
    if (gamePendingDelete != null) {
      val isFavoriteInRecent = gamePendingDelete.isFavorite && gamePendingDelete.inRecentHistory
      val dialogMessage = when {
        isFavoriteInRecent -> stringResource(R.string.delete_game_favorite_in_recent_message)
        gamePendingDelete.isFavorite -> stringResource(R.string.delete_game_favorite_only_message)
        else -> stringResource(R.string.delete_game_standard_message)
      }

      AlertDialog(
        onDismissRequest = onCancelDeleteGame,
        modifier = Modifier.testTag("delete_game_dialog"),
        title = {
          Text(
            text = stringResource(R.string.delete_game_dialog_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = gamePendingDelete.displayTitle,
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = dialogMessage,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        confirmButton = {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isFavoriteInRecent) {
              TextButton(
                onClick = { onConfirmRemoveFromRecentOnly(gamePendingDelete.id) },
                modifier = Modifier.testTag("delete_remove_recent_only_button"),
              ) {
                Text(stringResource(R.string.action_remove_recent_only))
              }
            }
            TextButton(
              onClick = { onConfirmDeleteEverywhere(gamePendingDelete.id) },
              modifier = Modifier.testTag("confirm_delete_game_button"),
            ) {
              Text(
                text = if (isFavoriteInRecent) {
                  stringResource(R.string.action_delete_everywhere)
                } else {
                  stringResource(R.string.action_delete)
                },
                color = MaterialTheme.colorScheme.error,
              )
            }
          }
        },
        dismissButton = {
          TextButton(
            onClick = onCancelDeleteGame,
            modifier = Modifier.testTag("cancel_delete_game_button"),
          ) {
            Text(stringResource(R.string.action_cancel))
          }
        },
      )
    }

    // Analyze a Game Options Modal Bottom Sheet
    if (pgnEntryMode != PgnEntryMode.NONE) {
      val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
      ModalBottomSheet(
        onDismissRequest = onDismissPgnSheet,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("analyze_game_sheet"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(bottom = 28.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = stringResource(R.string.sheet_analyze_game_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = stringResource(R.string.sheet_analyze_game_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          // Two required options: Paste PGN and Import PGN File
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PgnMethodOptionRow(
              title = stringResource(R.string.option_paste_pgn),
              subtitle = stringResource(R.string.option_paste_pgn_desc),
              icon = Icons.Outlined.ContentPaste,
              selected = pgnEntryMode == PgnEntryMode.PASTE_PGN,
              onClick = onSelectPastePgn,
              testTag = "paste_pgn_option",
            )

            PgnMethodOptionRow(
              title = stringResource(R.string.option_import_pgn_file),
              subtitle = stringResource(R.string.option_import_pgn_file_desc),
              icon = Icons.Outlined.FolderOpen,
              selected = pgnEntryMode == PgnEntryMode.IMPORT_FILE,
              onClick = {
                onSelectImportPgnFile()
                pgnFileLauncher.launch(arrayOf("*/*"))
              },
              testTag = "import_pgn_file_option",
            )
          }

          AnimatedVisibility(visible = pgnEntryMode == PgnEntryMode.PASTE_PGN) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              OutlinedTextField(
                value = pastedPgnText,
                onValueChange = onUpdatePastedPgn,
                label = { Text(stringResource(R.string.pgn_input_label)) },
                placeholder = {
                  Text(
                    text = stringResource(R.string.pgn_input_hint),
                    fontFamily = MonoFontFamily,
                  )
                },
                isError = pgnValidationMessage != null,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("paste_pgn_text_field"),
                minLines = 3,
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
              )

              if (pgnValidationMessage != null) {
                Text(
                  text = pgnValidationMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                  modifier = Modifier.testTag("pgn_error_message"),
                )
              }
            }
          }

          AnimatedVisibility(visible = pgnEntryMode == PgnEntryMode.IMPORT_FILE) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              if (pgnValidationMessage != null) {
                Text(
                  text = pgnValidationMessage,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                  modifier = Modifier.testTag("pgn_error_message"),
                )
              }
              SecondaryActionButton(
                text = stringResource(R.string.action_select_pgn_file),
                icon = Icons.Outlined.FolderOpen,
                onClick = { pgnFileLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("choose_pgn_file_button"),
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(
              onClick = onDismissPgnSheet,
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("dismiss_pgn_sheet_button"),
            ) {
              Text(stringResource(R.string.action_cancel))
            }

            if (pgnEntryMode == PgnEntryMode.PASTE_PGN) {
              PrimaryActionButton(
                text = stringResource(R.string.action_load_pgn_game),
                onClick = { onLoadPgnGame(pastedPgnText) },
                modifier = Modifier.testTag("load_pgn_button"),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SavedGameListItem(
  game: SavedGame,
  onClick: () -> Unit,
  onToggleFavorite: () -> Unit,
  onDeleteClick: () -> Unit,
) {
  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clip(MaterialTheme.shapes.medium)
      .clickable(onClick = onClick)
      .testTag("saved_game_item_${game.id}"),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surface,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(3.dp),
      ) {
        Text(
          text = game.displayTitle,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val subtitle = game.displaySubtitle
        if (subtitle != null) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onToggleFavorite,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .semantics { selected = game.isFavorite }
            .testTag("favorite_game_button_${game.id}"),
        ) {
          Icon(
            imageVector = if (game.isFavorite) {
              Icons.Filled.Favorite
            } else {
              Icons.Outlined.FavoriteBorder
            },
            contentDescription = if (game.isFavorite) {
              stringResource(R.string.action_favorite_remove)
            } else {
              stringResource(R.string.action_favorite_add)
            },
            tint = if (game.isFavorite) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
          )
        }

        IconButton(
          onClick = onDeleteClick,
          modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag("delete_game_button_${game.id}"),
        ) {
          Icon(
            imageVector = Icons.Outlined.DeleteOutline,
            contentDescription = stringResource(R.string.action_delete_game),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun PgnMethodOptionRow(
  title: String,
  subtitle: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
) {
  val containerColor = if (selected) {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
  } else {
    MaterialTheme.colorScheme.surfaceContainer
  }

  Surface(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .minimumInteractiveComponentSize()
      .testTag(testTag),
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(22.dp),
      )
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
