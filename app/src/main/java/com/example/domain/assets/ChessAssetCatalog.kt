package com.example.domain.assets

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import java.util.concurrent.ConcurrentHashMap

/**
 * 10 researched chessboard color themes modeled on established chess platforms.
 *
 * [TOURNAMENT_GREEN] is the default theme, styled after the classic tournament green & cream
 * board (#EBECD0 light squares, #739552 dark squares, #F5F682 / #B9CA43 yellow-green highlights).
 */
enum class BoardThemeOption(
  val storageKey: String,
  val displayName: String,
  val subtitle: String,
  val lightSquareLightMode: Color,
  val darkSquareLightMode: Color,
  val lightSquareDarkMode: Color,
  val darkSquareDarkMode: Color,
  val highlightLightSquare: Color,
  val highlightDarkSquare: Color,
  val legalDotLightSquareLightMode: Color,
  val legalDotDarkSquareLightMode: Color,
  val legalDotLightSquareDarkMode: Color,
  val legalDotDarkSquareDarkMode: Color,
  val captureRingLightSquareLightMode: Color,
  val captureRingDarkSquareLightMode: Color,
  val captureRingLightSquareDarkMode: Color,
  val captureRingDarkSquareDarkMode: Color,
) {
  TOURNAMENT_GREEN(
    storageKey = "tournament_green",
    displayName = "Tournament Green",
    subtitle = "Classic cream & tournament green (Default)",
    lightSquareLightMode = Color(0xFFEBECD0),
    darkSquareLightMode = Color(0xFF739552),
    lightSquareDarkMode = Color(0xFFDCDDC2),
    darkSquareDarkMode = Color(0xFF5D7B40),
    highlightLightSquare = Color(0xFFF5F682),
    highlightDarkSquare = Color(0xFFB9CA43),
    legalDotLightSquareLightMode = Color(0xB312161A), // 70% alpha #12161A
    legalDotDarkSquareLightMode = Color(0x73081006),  // 45% alpha #081006
    legalDotLightSquareDarkMode = Color(0xA612161A),  // 65% alpha #12161A
    legalDotDarkSquareDarkMode = Color(0x66081006),   // 40% alpha #081006
    captureRingLightSquareLightMode = Color(0xBD101418), // 74% alpha
    captureRingDarkSquareLightMode = Color(0x8C081006),  // 55% alpha
    captureRingLightSquareDarkMode = Color(0xB3101418),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x78081006),   // 47% alpha
  ),
  CLASSIC_BROWN(
    storageKey = "classic_brown",
    displayName = "Classic Maple",
    subtitle = "Traditional Lichess maple & warm sienna",
    lightSquareLightMode = Color(0xFFF0D9B5),
    darkSquareLightMode = Color(0xFFB58863),
    lightSquareDarkMode = Color(0xFFE0C9A6),
    darkSquareDarkMode = Color(0xFF9B714F),
    highlightLightSquare = Color(0xFFCDD26A),
    highlightDarkSquare = Color(0xFFAAA23A),
    legalDotLightSquareLightMode = Color(0xB01A1410), // 69% alpha #1A1410
    legalDotDarkSquareLightMode = Color(0x75180E06),  // 46% alpha #180E06
    legalDotLightSquareDarkMode = Color(0xA61A1410),  // 65% alpha
    legalDotDarkSquareDarkMode = Color(0x68180E06),   // 41% alpha
    captureRingLightSquareLightMode = Color(0xBA1A1410), // 73% alpha
    captureRingDarkSquareLightMode = Color(0x8C180E06),  // 55% alpha
    captureRingLightSquareDarkMode = Color(0xB31A1410),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x7A180E06),   // 48% alpha
  ),
  WARM_WALNUT(
    storageKey = "warm_walnut",
    displayName = "Warm Walnut",
    subtitle = "Dark study walnut & parchment",
    lightSquareLightMode = Color(0xFFEDE0CE),
    darkSquareLightMode = Color(0xFF9B6E4C),
    lightSquareDarkMode = Color(0xFFD8C8B4),
    darkSquareDarkMode = Color(0xFF78563C),
    highlightLightSquare = Color(0xFFEED974),
    highlightDarkSquare = Color(0xFFB89635),
    legalDotLightSquareLightMode = Color(0xB0181410), // 69% alpha #181410
    legalDotDarkSquareLightMode = Color(0x73140D06),  // 45% alpha #140D06
    legalDotLightSquareDarkMode = Color(0xA6181410),  // 65% alpha
    legalDotDarkSquareDarkMode = Color(0x66140D06),   // 40% alpha
    captureRingLightSquareLightMode = Color(0xBA181410), // 73% alpha
    captureRingDarkSquareLightMode = Color(0x8A140D06),  // 54% alpha
    captureRingLightSquareDarkMode = Color(0xB3181410),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x78140D06),   // 47% alpha
  ),
  ICY_SEA(
    storageKey = "icy_sea",
    displayName = "Icy Sea",
    subtitle = "Cool coastal slate & mist",
    lightSquareLightMode = Color(0xFFDEE3E6),
    darkSquareLightMode = Color(0xFF7896A4),
    lightSquareDarkMode = Color(0xFFCDD4D8),
    darkSquareDarkMode = Color(0xFF5A7582),
    highlightLightSquare = Color(0xFFA8D8F0),
    highlightDarkSquare = Color(0xFF64A4C8),
    legalDotLightSquareLightMode = Color(0xAE10161C), // 68% alpha #10161C
    legalDotDarkSquareLightMode = Color(0x73081018),  // 45% alpha #081018
    legalDotLightSquareDarkMode = Color(0xA410161C),  // 64% alpha
    legalDotDarkSquareDarkMode = Color(0x66081018),   // 40% alpha
    captureRingLightSquareLightMode = Color(0xB810161C), // 72% alpha
    captureRingDarkSquareLightMode = Color(0x88081018),  // 53% alpha
    captureRingLightSquareDarkMode = Color(0xB010161C),  // 69% alpha
    captureRingDarkSquareDarkMode = Color(0x78081018),   // 47% alpha
  ),
  CLASSIC_SLATE(
    storageKey = "classic_slate",
    displayName = "Classic Slate",
    subtitle = "Architectural stone & steel",
    lightSquareLightMode = Color(0xFFEBE6DA),
    darkSquareLightMode = Color(0xFF7F909E),
    lightSquareDarkMode = Color(0xFFD0CBC0),
    darkSquareDarkMode = Color(0xFF526170),
    highlightLightSquare = Color(0xFFE4E28C),
    highlightDarkSquare = Color(0xFF9DB058),
    legalDotLightSquareLightMode = Color(0xAF141619), // 69% alpha #141619
    legalDotDarkSquareLightMode = Color(0x730A1016),  // 45% alpha #0A1016
    legalDotLightSquareDarkMode = Color(0xA4141619),  // 64% alpha
    legalDotDarkSquareDarkMode = Color(0x660A1016),   // 40% alpha
    captureRingLightSquareLightMode = Color(0xB8141619), // 72% alpha
    captureRingDarkSquareLightMode = Color(0x880A1016),  // 53% alpha
    captureRingLightSquareDarkMode = Color(0xB0141619),  // 69% alpha
    captureRingDarkSquareDarkMode = Color(0x780A1016),   // 47% alpha
  ),
  TOURNAMENT_SAGE(
    storageKey = "tournament_sage",
    displayName = "Olive Forest",
    subtitle = "Soft botanical sage & ivory",
    lightSquareLightMode = Color(0xFFEEEED5),
    darkSquareLightMode = Color(0xFF6B8753),
    lightSquareDarkMode = Color(0xFFD4D6BE),
    darkSquareDarkMode = Color(0xFF50663C),
    highlightLightSquare = Color(0xFFECEE82),
    highlightDarkSquare = Color(0xFFA7BC48),
    legalDotLightSquareLightMode = Color(0xB3141812), // 70% alpha #141812
    legalDotDarkSquareLightMode = Color(0x75081206),  // 46% alpha #081206
    legalDotLightSquareDarkMode = Color(0xA6141812),  // 65% alpha
    legalDotDarkSquareDarkMode = Color(0x66081206),   // 40% alpha
    captureRingLightSquareLightMode = Color(0xBD141812), // 74% alpha
    captureRingDarkSquareLightMode = Color(0x8C081206),  // 55% alpha
    captureRingLightSquareDarkMode = Color(0xB3141812),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x78081206),   // 47% alpha
  ),
  CORAL_SAND(
    storageKey = "coral_sand",
    displayName = "Coral Terracotta",
    subtitle = "Mediterranean clay & warm limestone",
    lightSquareLightMode = Color(0xFFF5EBE1),
    darkSquareLightMode = Color(0xFFC07662),
    lightSquareDarkMode = Color(0xFFE3D5C8),
    darkSquareDarkMode = Color(0xFF9C5B49),
    highlightLightSquare = Color(0xFFF5DA7E),
    highlightDarkSquare = Color(0xFFD1994B),
    legalDotLightSquareLightMode = Color(0xAF1A1210), // 69% alpha #1A1210
    legalDotDarkSquareLightMode = Color(0x761E0A06),  // 46% alpha #1E0A06
    legalDotLightSquareDarkMode = Color(0xA61A1210),  // 65% alpha
    legalDotDarkSquareDarkMode = Color(0x681E0A06),   // 41% alpha
    captureRingLightSquareLightMode = Color(0xBA1A1210), // 73% alpha
    captureRingDarkSquareLightMode = Color(0x8C1E0A06),  // 55% alpha
    captureRingLightSquareDarkMode = Color(0xB31A1210),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x7A1E0A06),   // 48% alpha
  ),
  NORDIC_ICE(
    storageKey = "nordic_ice",
    displayName = "Nordic Ice",
    subtitle = "Scandinavian glacier blue & snow",
    lightSquareLightMode = Color(0xFFEAF0F6),
    darkSquareLightMode = Color(0xFF6689AC),
    lightSquareDarkMode = Color(0xFFCBD4DC),
    darkSquareDarkMode = Color(0xFF4B6376),
    highlightLightSquare = Color(0xFFAED9F8),
    highlightDarkSquare = Color(0xFF5D9BD3),
    legalDotLightSquareLightMode = Color(0xAF0E1620), // 69% alpha #0E1620
    legalDotDarkSquareLightMode = Color(0x7006101C),  // 44% alpha #06101C
    legalDotLightSquareDarkMode = Color(0xA40E1620),  // 64% alpha
    legalDotDarkSquareDarkMode = Color(0x6406101C),   // 39% alpha
    captureRingLightSquareLightMode = Color(0xB80E1620), // 72% alpha
    captureRingDarkSquareLightMode = Color(0x8806101C),  // 53% alpha
    captureRingLightSquareDarkMode = Color(0xB00E1620),  // 69% alpha
    captureRingDarkSquareDarkMode = Color(0x7606101C),   // 46% alpha
  ),
  PURPLE_DUSK(
    storageKey = "purple_dusk",
    displayName = "Amethyst Dusk",
    subtitle = "Muted twilight plum & lavender",
    lightSquareLightMode = Color(0xFFEEEAF4),
    darkSquareLightMode = Color(0xFF7E6B9F),
    lightSquareDarkMode = Color(0xFFD8D2E2),
    darkSquareDarkMode = Color(0xFF5D4D7A),
    highlightLightSquare = Color(0xFFDCC2F8),
    highlightDarkSquare = Color(0xFF9D77CE),
    legalDotLightSquareLightMode = Color(0xB014101A), // 69% alpha #14101A
    legalDotDarkSquareLightMode = Color(0x7210081C),  // 45% alpha #10081C
    legalDotLightSquareDarkMode = Color(0xA614101A),  // 65% alpha
    legalDotDarkSquareDarkMode = Color(0x6610081C),   // 40% alpha
    captureRingLightSquareLightMode = Color(0xBA14101A), // 73% alpha
    captureRingDarkSquareLightMode = Color(0x8A10081C),  // 54% alpha
    captureRingLightSquareDarkMode = Color(0xB314101A),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x7810081C),   // 47% alpha
  ),
  TOURNAMENT_MARBLE(
    storageKey = "tournament_marble",
    displayName = "Carrara Marble",
    subtitle = "Monochrome gallery marble & graphite",
    lightSquareLightMode = Color(0xFFF2F1EC),
    darkSquareLightMode = Color(0xFF85898E),
    lightSquareDarkMode = Color(0xFFDAD9D4),
    darkSquareDarkMode = Color(0xFF5E6267),
    highlightLightSquare = Color(0xFFEBE386),
    highlightDarkSquare = Color(0xFFADA44E),
    legalDotLightSquareLightMode = Color(0xB2121416), // 70% alpha #121416
    legalDotDarkSquareLightMode = Color(0x740B0D0F),  // 45% alpha #0B0D0F
    legalDotLightSquareDarkMode = Color(0xA6121416),  // 65% alpha
    legalDotDarkSquareDarkMode = Color(0x660B0D0F),   // 40% alpha
    captureRingLightSquareLightMode = Color(0xBC121416), // 74% alpha
    captureRingDarkSquareLightMode = Color(0x8A0B0D0F),  // 54% alpha
    captureRingLightSquareDarkMode = Color(0xB3121416),  // 70% alpha
    captureRingDarkSquareDarkMode = Color(0x780B0D0F),   // 47% alpha
  );

  fun getLegalDotColor(isLightSquare: Boolean, isDarkMode: Boolean): Color {
    return if (isDarkMode) {
      if (isLightSquare) legalDotLightSquareDarkMode else legalDotDarkSquareDarkMode
    } else {
      if (isLightSquare) legalDotLightSquareLightMode else legalDotDarkSquareLightMode
    }
  }

  fun getCaptureRingColor(isLightSquare: Boolean, isDarkMode: Boolean): Color {
    return if (isDarkMode) {
      if (isLightSquare) captureRingLightSquareDarkMode else captureRingDarkSquareDarkMode
    } else {
      if (isLightSquare) captureRingLightSquareLightMode else captureRingDarkSquareLightMode
    }
  }

  companion object {
    fun fromKey(key: String?): BoardThemeOption =
      entries.firstOrNull { it.storageKey == key } ?: TOURNAMENT_GREEN
  }
}

/**
 * Bundled open-source SVG chess piece sets (`app/src/main/assets/pieces/<subfolder>/`).
 *
 * Final order (exactly 8 piece sets):
 * 1. CBURNETT (Cburnett Classic, Default) [B]
 * 2. MERIDA (Merida Print) [C]
 * 3. ALPHA (Alpha Classic, Restored) [D]
 * 4. GIOCO (Gioco Wood) [E]
 * 5. COMPANION (Companion Club) [F]
 * 6. KOSAL (Kosal Modern, Restored) [G]
 * 7. LEIPZIG (Leipzig Diagram) [H]
 * 8. MPCHESS (MPChess Precision) [I]
 */
enum class PieceSetOption(
  val storageKey: String,
  val displayName: String,
  val description: String,
  val assetSubfolder: String?,
) {
  MERIDIAN(
    storageKey = "meridian",
    displayName = "Meridian",
    description = "Clean vintage 1952 newspaper tournament vector pieces (Default)",
    assetSubfolder = "meridian",
  ),
  MERIDIAN_SHADED(
    storageKey = "meridian_shaded",
    displayName = "Meridian Shaded",
    description = "Vintage 1952 newspaper tournament pieces with smooth linear shading",
    assetSubfolder = "meridian_shaded",
  ),
  CBURNETT(
    storageKey = "cburnett",
    displayName = "Cburnett Classic",
    description = "Colin M.L. Burnett's classic Lichess tournament vector set",
    assetSubfolder = "cburnett",
  ),
  MERIDA(
    storageKey = "merida",
    displayName = "Merida Print",
    description = "Classic shaded European tournament & book diagram pieces",
    assetSubfolder = "merida",
  ),
  ALPHA(
    storageKey = "alpha",
    displayName = "Alpha Classic",
    description = "Eric Bentzen's classic European study vector pieces with bold cross",
    assetSubfolder = "alpha",
  ),
  GIOCO(
    storageKey = "gioco",
    displayName = "Gioco Wood",
    description = "Warm modern contoured pieces with subtle wood highlights",
    assetSubfolder = "gioco",
  ),
  COMPANION(
    storageKey = "companion",
    displayName = "Companion Club",
    description = "Traditional rounded European club proportions with curled base",
    assetSubfolder = "companion",
  ),
  KOSAL(
    storageKey = "kosal",
    displayName = "Kosal Modern",
    description = "Kosal Sen's minimalist contemporary tall vector tournament pieces",
    assetSubfolder = "kosal",
  ),
  LEIPZIG(
    storageKey = "leipzig",
    displayName = "Leipzig Diagram",
    description = "Classic European algebraic print & study pieces with mitre crown",
    assetSubfolder = "leipzig",
  ),
  MPCHESS(
    storageKey = "mpchess",
    displayName = "MPChess Precision",
    description = "Clean high-precision vector pieces with crisp collars",
    assetSubfolder = "mpchess",
  );

  companion object {
    val pickerOptions: List<PieceSetOption> = listOf(
      MERIDIAN,
      MERIDIAN_SHADED,
      CBURNETT,
      MERIDA,
      ALPHA,
      GIOCO,
      COMPANION,
      KOSAL,
      LEIPZIG,
      MPCHESS,
    )

    fun fromKey(key: String?): PieceSetOption {
      if (key == null || key == "neo" || key == "chessnut" || key == "standard_minimal") {
        return MERIDIAN
      }
      return entries.firstOrNull { it.storageKey == key } ?: MERIDIAN
    }
  }
}

data class CustomAssetStatus(
  val bundledPieceSetsCount: Int = 10,
  val availablePieceAssetsCount: Int,
  val totalExpectedPieceAssets: Int = 12,
  val availableBadgeAssetsCount: Int,
  val totalExpectedBadgeAssets: Int = MoveQuality.entries.size,
) {
  val hasCompleteCustomPieceSet: Boolean
    get() = availablePieceAssetsCount == totalExpectedPieceAssets

  val summaryText: String
    get() = "$bundledPieceSetsCount bundled SVG piece sets ($availablePieceAssetsCount/12 pieces) • $availableBadgeAssetsCount/9 quality badges active"
}

/**
 * Manages lookup, SVG rendering, and caching of piece sets (`assets/pieces/<set>/<piece>.svg`) and
 * move-quality badges (`assets/badges/<badge>.svg`).
 */
object ChessAssetCatalog {
  const val PIECES_ASSET_DIR = "pieces"
  const val BADGES_ASSET_DIR = "badges"

  private val pieceBitmapCache = ConcurrentHashMap<String, ImageBitmap>()
  private val badgeBitmapCache = ConcurrentHashMap<MoveQuality, ImageBitmap>()

  fun expectedPieceFilenames(): List<String> = PieceType.entries.flatMap {
    listOf(it.whiteAssetName, it.blackAssetName)
  }

  fun expectedBadgeFilenames(): List<String> = MoveQuality.entries.map { it.assetFilename }

  fun inspectAssetStatus(
    context: Context,
    pieceSet: PieceSetOption = PieceSetOption.MERIDIAN,
  ): CustomAssetStatus {
    val subfolder = pieceSet.assetSubfolder ?: "meridian"
    val pieceDir = "$PIECES_ASSET_DIR/$subfolder"
    val rootPieceFiles = runCatching {
      context.assets.list(PIECES_ASSET_DIR)?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    val setPieceFiles = runCatching {
      context.assets.list(pieceDir)?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    val badgeFiles = runCatching {
      context.assets.list(BADGES_ASSET_DIR)?.toSet() ?: emptySet()
    }.getOrDefault(emptySet())

    val combinedPieceFiles = setPieceFiles + rootPieceFiles
    val matchedPieces = PieceType.entries.sumOf { type ->
      val hasWhite = hasMatchingAsset(combinedPieceFiles, type.whiteAssetName)
      val hasBlack = hasMatchingAsset(combinedPieceFiles, type.blackAssetName)
      (if (hasWhite) 1 else 0) + (if (hasBlack) 1 else 0)
    }

    val matchedBadges = MoveQuality.entries.count { quality ->
      hasMatchingAsset(badgeFiles, quality.assetFilename)
    }

    val bundledSubfoldersCount = PieceSetOption.entries
      .mapNotNull { it.assetSubfolder }
      .distinct()
      .count { folder ->
        runCatching {
          !context.assets.list("$PIECES_ASSET_DIR/$folder").isNullOrEmpty()
        }.getOrDefault(false)
      }
      .coerceAtLeast(1)

    return CustomAssetStatus(
      bundledPieceSetsCount = bundledSubfoldersCount,
      availablePieceAssetsCount = matchedPieces,
      availableBadgeAssetsCount = matchedBadges,
    )
  }

  fun loadPieceBitmap(
    context: Context,
    type: PieceType,
    color: PieceColor,
    pieceSet: PieceSetOption = PieceSetOption.MERIDIAN,
  ): ImageBitmap? {
    val subfolder = pieceSet.assetSubfolder ?: PieceSetOption.MERIDIAN.assetSubfolder ?: "meridian"
    val cacheKey = "${subfolder}_${color.name}_${type.name}"
    pieceBitmapCache[cacheKey]?.let { return it }

    val baseName = if (color == PieceColor.WHITE) type.whiteAssetName else type.blackAssetName
    val loaded = loadAssetBitmapWithFallbackExtensions(
      context = context,
      folder = "$PIECES_ASSET_DIR/$subfolder",
      canonicalWebpName = baseName,
      targetSizePx = 192,
    ) ?: loadAssetBitmapWithFallbackExtensions(
      context = context,
      folder = "$PIECES_ASSET_DIR/meridian",
      canonicalWebpName = baseName,
      targetSizePx = 192,
    ) ?: loadAssetBitmapWithFallbackExtensions(
      context = context,
      folder = "$PIECES_ASSET_DIR/cburnett",
      canonicalWebpName = baseName,
      targetSizePx = 192,
    ) ?: loadAssetBitmapWithFallbackExtensions(
      context = context,
      folder = PIECES_ASSET_DIR,
      canonicalWebpName = baseName,
      targetSizePx = 192,
    )

    if (loaded != null) {
      pieceBitmapCache[cacheKey] = loaded
    }
    return loaded
  }

  fun loadBadgeBitmap(
    context: Context,
    quality: MoveQuality,
  ): ImageBitmap? {
    badgeBitmapCache[quality]?.let { return it }
    val loaded = loadAssetBitmapWithFallbackExtensions(
      context = context,
      folder = BADGES_ASSET_DIR,
      canonicalWebpName = quality.assetFilename,
      targetSizePx = 96,
    )
    if (loaded != null) {
      badgeBitmapCache[quality] = loaded
    }
    return loaded
  }

  private fun hasMatchingAsset(existingFiles: Set<String>, canonicalWebpName: String): Boolean {
    val stem = canonicalWebpName.substringBeforeLast('.')
    return existingFiles.any {
      it.equals(canonicalWebpName, ignoreCase = true) ||
        it.equals("$stem.png", ignoreCase = true) ||
        it.equals("$stem.svg", ignoreCase = true)
    }
  }

  private fun loadAssetBitmapWithFallbackExtensions(
    context: Context,
    folder: String,
    canonicalWebpName: String,
    targetSizePx: Int,
  ): ImageBitmap? {
    val stem = canonicalWebpName.substringBeforeLast('.')
    val rasterCandidates = listOf(canonicalWebpName, "$stem.png")
    for (candidate in rasterCandidates) {
      val bitmap = runCatching {
        context.assets.open("$folder/$candidate").use { stream ->
          BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
      }.getOrNull()
      if (bitmap != null) return bitmap
    }

    val svgCandidate = "$folder/$stem.svg"
    return runCatching {
      context.assets.open(svgCandidate).use { stream ->
        SvgAssetRenderer.renderSvgToImageBitmap(stream, targetSizePx = targetSizePx)
      }
    }.getOrNull()
  }
}
