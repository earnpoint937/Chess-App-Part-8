package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MonoFontFamily

data class PieceSetAttribution(
  val name: String,
  val directory: String,
  val author: String,
  val license: String,
)

private val bundledPieceSetAttributions = listOf(
  PieceSetAttribution(
    name = "Meridian & Meridian Shaded (Default)",
    directory = "assets/pieces/meridian/ & meridian_shaded/",
    author = "kmar • https://github.com/kmar/chess_svg_piece_sets",
    license = "CC0 / Public Domain",
  ),
  PieceSetAttribution(
    name = "Cburnett Classic",
    directory = "assets/pieces/cburnett/",
    author = "Colin M.L. Burnett",
    license = "GPLv2+ / CC BY-SA 3.0",
  ),
  PieceSetAttribution(
    name = "Merida Print",
    directory = "assets/pieces/merida/",
    author = "Armando Hernandez Marroquin",
    license = "GPLv2+ / CC BY-SA compatible",
  ),
  PieceSetAttribution(
    name = "Alpha Classic",
    directory = "assets/pieces/alpha/",
    author = "Eric Bentzen / Lichess",
    license = "GPLv2+ / CC BY-SA compatible",
  ),
  PieceSetAttribution(
    name = "Gioco Wood",
    directory = "assets/pieces/gioco/",
    author = "Sad Knight / Lichess open assets",
    license = "Open-source Vector Assets",
  ),
  PieceSetAttribution(
    name = "Companion Club",
    directory = "assets/pieces/companion/",
    author = "Companion (Lichess piece set)",
    license = "CC-BY-SA 3.0 / GPLv2+ compatible",
  ),
  PieceSetAttribution(
    name = "Kosal Modern",
    directory = "assets/pieces/kosal/",
    author = "Kosal Sen / Lichess",
    license = "GPLv3 / CC BY-SA 3.0",
  ),
  PieceSetAttribution(
    name = "Leipzig Diagram",
    directory = "assets/pieces/leipzig/",
    author = "Armando Hernandez Marroquin",
    license = "Freeware / Open Font License",
  ),
  PieceSetAttribution(
    name = "MPChess Precision",
    directory = "assets/pieces/mpchess/",
    author = "Maxime Chupin",
    license = "GNU General Public License v3.0 or later (GPLv3+)",
  ),
)

const val STOCKFISH_SOURCE_TAG_URL = "https://github.com/official-stockfish/Stockfish/tree/sf_19"

@Composable
fun OpenSourceLicensesScreen(
  onBackClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  BackHandler(onBack = onBackClick)

  val context = LocalContext.current
  val uriHandler = LocalUriHandler.current

  val gplv3FullText = remember(context) {
    runCatching {
      context.assets.open("licenses/STOCKFISH_COPYING.txt").bufferedReader().use { it.readText() }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: FALLBACK_GPLV3_TEXT
  }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .testTag("open_source_licenses_screen"),
    contentAlignment = Alignment.TopCenter,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .widthIn(max = 560.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 14.dp),
      verticalArrangement = Arrangement.spacedBy(18.dp),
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
            .testTag("licenses_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
            contentDescription = "Back",
            tint = MaterialTheme.colorScheme.onBackground,
          )
        }
        Text(
          text = "Open-source licenses",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }

      // 1. Stockfish 19 Credit, Source Link & Full GPLv3 License
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("stockfish_license_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = "Stockfish 19 Chess Engine",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )

          Text(
            text = "Thank you to the Stockfish developers — Tord Romstad, Marco Costalba, Joona Kiiski, Gary Linscott, and the entire Fishtest open-source community — for creating and maintaining the Stockfish chess engine.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("stockfish_thank_you_credit"),
          )

          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Official Source Code Tag (Stockfish 19):",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable {
                  runCatching { uriHandler.openUri(STOCKFISH_SOURCE_TAG_URL) }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .testTag("stockfish_source_url"),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = STOCKFISH_SOURCE_TAG_URL,
                style = MaterialTheme.typography.labelSmall.copy(
                  fontFamily = MonoFontFamily,
                  textDecoration = TextDecoration.Underline,
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
              )
              Icon(
                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                contentDescription = "Open Stockfish 19 source repository",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          }

          Text(
            text = "License: GNU General Public License v3.0 (GPLv3)",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )

          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(8.dp),
              ),
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
          ) {
            Text(
              text = gplv3FullText,
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("stockfish_gplv3_full_text"),
            )
          }
        }
      }

      // 2. Piece Sets & Visual Assets Attributions (CREDITS.md)
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .testTag("piece_sets_license_card"),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(18.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = "Open-Source Chess Piece Sets",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text = "All 10 bundled SVG chess piece sets are distributed under open-source licenses permitting use on Android:",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          bundledPieceSetAttributions.forEachIndexed { index, item ->
            if (index > 0) {
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = item.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Author / Origin: ${item.author}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = "License: ${item.license} • ${item.directory}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      Spacer(modifier = Modifier.height(16.dp))
    }
  }
}

private const val FALLBACK_GPLV3_TEXT = """GNU GENERAL PUBLIC LICENSE
Version 3, 29 June 2007

Copyright (C) 2007 Free Software Foundation, Inc. <https://fsf.org/>
Everyone is permitted to copy and distribute verbatim copies
of this license document, but changing it is not allowed.

Stockfish is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

Stockfish is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
GNU General Public License for more details."""
