package com.example.domain.chess

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader

/**
 * Single entry from the bundled Lichess chess-openings dataset
 * (`github.com/lichess-org/chess-openings`, CC0 1.0 Public Domain Dedication).
 */
data class OpeningEntry(
  val eco: String,
  val name: String,
  val pgn: String,
  val uciMoves: List<String>,
  val epd: String,
) {
  val fullDisplayName: String
    get() = if (eco.isNotBlank()) "$eco $name" else name
}

/**
 * Result of matching a game's move sequence against the bundled Lichess opening book.
 */
data class GameOpeningAnalysis(
  val detectedOpening: OpeningEntry?,
  val bookPlyIndices: Set<Int>,
  val openingByPlyIndex: Map<Int, OpeningEntry>,
)

/**
 * Bundled Lichess Opening Book (`app/src/main/assets/openings/lichess_openings.tsv`).
 *
 * Source: https://github.com/lichess-org/chess-openings (volumes A, B, C, D, E; 3,865 entries).
 * License: CC0 1.0 Universal Public Domain Dedication.
 */
object OpeningBook {
  const val ASSET_PATH = "openings/lichess_openings.tsv"
  private const val MAX_TRANSPOSITION_BOOK_PLY = 30

  private data class LoadedBook(
    val entries: List<OpeningEntry>,
    val byUciSequence: Map<String, OpeningEntry>,
    val byEpd: Map<String, OpeningEntry>,
    val bookUciPrefixes: Set<String>,
    val bookTranspositionPrefixes: Set<String>,
  )

  @Volatile
  private var cachedBook: LoadedBook? = null

  fun entryCount(context: Context? = null): Int = ensureLoaded(context).entries.size

  /**
   * Computes the 4-field Extended Position Description (EPD) of [position] following the
   * `lichess-org/chess-openings` convention:
   * `<piecePlacement> <activeColor> <castlingRights> <legalEnPassantSquareOrDash>`.
   */
  fun toEpd(position: ChessPosition): String {
    val fenParts = position.toFen().split(' ')
    val boardPart = fenParts.getOrElse(0) { "" }
    val turnPart = fenParts.getOrElse(1) { "w" }
    val castlingPart = fenParts.getOrElse(2) { "-" }
    val epTarget = position.enPassantTarget
    val hasLegalEpCapture = epTarget != null && position.legalMoves().any { it.isEnPassant }
    val epPart = if (hasLegalEpCapture && epTarget != null) epTarget.algebraic else "-"
    return "$boardPart $turnPart $castlingPart $epPart"
  }

  fun lookupByEpd(position: ChessPosition, context: Context? = null): OpeningEntry? {
    val book = ensureLoaded(context)
    return book.byEpd[toEpd(position)]
  }

  fun lookupByUciMoves(uciMoves: List<String>, context: Context? = null): OpeningEntry? {
    if (uciMoves.isEmpty()) return null
    val book = ensureLoaded(context)
    return book.byUciSequence[uciMoves.joinToString(" ")]
  }

  /**
   * Analyzes a game's plies against the Lichess opening book:
   * - Identifies all book plies (`bookPlyIndices`, 1-based `PlayedPly.plyIndex`).
   * - Plays moves backwards (as recommended by `lichess-org/chess-openings`) to find the longest
   *   named opening (`detectedOpening`).
   */
  fun analyzeGameOpenings(
    initialPosition: ChessPosition,
    plies: List<PlayedPly>,
    context: Context? = null,
  ): GameOpeningAnalysis {
    if (plies.isEmpty() || initialPosition.toFen() != ChessPosition.STANDARD_INITIAL_FEN) {
      return GameOpeningAnalysis(
        detectedOpening = null,
        bookPlyIndices = emptySet(),
        openingByPlyIndex = emptyMap(),
      )
    }

    val book = ensureLoaded(context)
    val uciHistory = mutableListOf<String>()
    val whiteUciMoves = mutableListOf<String>()
    val blackUciMoves = mutableListOf<String>()

    val bookPlyIndices = linkedSetOf<Int>()
    val openingByPlyIndex = linkedMapOf<Int, OpeningEntry>()
    var longestNamedPlyIdx = -1

    for ((idx, ply) in plies.withIndex()) {
      val uci = ply.move.toUciString()
      uciHistory.add(uci)
      if (ply.color == PieceColor.WHITE) {
        whiteUciMoves.add(uci)
      } else {
        blackUciMoves.add(uci)
      }

      val uciKey = uciHistory.joinToString(" ")
      val epdKey = toEpd(ply.positionAfter)
      val exactEntry = book.byUciSequence[uciKey] ?: book.byEpd[epdKey]
      if (exactEntry != null) {
        openingByPlyIndex[ply.plyIndex] = exactEntry
        longestNamedPlyIdx = idx
      }

      val isPrefixMatch = uciKey in book.bookUciPrefixes
      val isTranspositionPrefix = idx < MAX_TRANSPOSITION_BOOK_PLY &&
        transpositionKey(whiteUciMoves, blackUciMoves) in book.bookTranspositionPrefixes

      if (exactEntry != null || isPrefixMatch || isTranspositionPrefix) {
        // Ensure book continuity: either the previous ply was in book or we transposed into a known EPD/prefix
        if (idx == 0 || plies[idx - 1].plyIndex in bookPlyIndices || exactEntry != null) {
          bookPlyIndices.add(ply.plyIndex)
          if (exactEntry != null) {
            // Backfill any earlier plies that transposed into this named openingposition
            for (prevIdx in 0 until idx) {
              bookPlyIndices.add(plies[prevIdx].plyIndex)
            }
          }
        }
      }
    }

    val detectedOpening = if (longestNamedPlyIdx >= 0) {
      openingByPlyIndex[plies[longestNamedPlyIdx].plyIndex]
    } else {
      null
    }

    return GameOpeningAnalysis(
      detectedOpening = detectedOpening,
      bookPlyIndices = bookPlyIndices,
      openingByPlyIndex = openingByPlyIndex,
    )
  }

  private fun transpositionKey(whiteMoves: List<String>, blackMoves: List<String>): String {
    return "${whiteMoves.sorted().joinToString(",")}|${blackMoves.sorted().joinToString(",")}"
  }

  private fun ensureLoaded(context: Context?): LoadedBook {
    cachedBook?.let { return it }
    synchronized(this) {
      cachedBook?.let { return it }
      val loaded = loadFromSource(context)
      cachedBook = loaded
      return loaded
    }
  }

  private fun loadFromSource(context: Context?): LoadedBook {
    val lines = readRawLines(context)
    val entries = ArrayList<OpeningEntry>(3900)
    val byUci = HashMap<String, OpeningEntry>(4096)
    val byEpd = HashMap<String, OpeningEntry>(4096)
    val uciPrefixes = HashSet<String>(9500)
    val transpositionPrefixes = HashSet<String>(9500)

    for (line in lines) {
      if (line.isBlank() || line.startsWith("eco\t")) continue
      val parts = line.split('\t')
      if (parts.size < 5) continue
      val eco = parts[0].trim()
      val name = parts[1].trim()
      val pgn = parts[2].trim()
      val uciStr = parts[3].trim()
      val epd = parts[4].trim()
      if (uciStr.isEmpty()) continue

      val uciMoves = uciStr.split(' ').filter { it.isNotBlank() }
      val entry = OpeningEntry(
        eco = eco,
        name = name,
        pgn = pgn,
        uciMoves = uciMoves,
        epd = epd,
      )
      entries.add(entry)
      byUci[uciStr] = entry

      // Prefer shortest line when multiple lines transpose to the same EPD
      val existingEpd = byEpd[epd]
      if (existingEpd == null || uciMoves.size < existingEpd.uciMoves.size) {
        byEpd[epd] = entry
      }

      val prefixBuilder = StringBuilder()
      val whitePrefix = ArrayList<String>((uciMoves.size + 1) / 2)
      val blackPrefix = ArrayList<String>(uciMoves.size / 2)
      for ((i, moveUci) in uciMoves.withIndex()) {
        if (i > 0) prefixBuilder.append(' ')
        prefixBuilder.append(moveUci)
        uciPrefixes.add(prefixBuilder.toString())
        if (i % 2 == 0) {
          whitePrefix.add(moveUci)
        } else {
          blackPrefix.add(moveUci)
        }
        transpositionPrefixes.add(transpositionKey(whitePrefix, blackPrefix))
      }
    }

    return LoadedBook(
      entries = entries,
      byUciSequence = byUci,
      byEpd = byEpd,
      bookUciPrefixes = uciPrefixes,
      bookTranspositionPrefixes = transpositionPrefixes,
    )
  }

  private fun readRawLines(context: Context?): List<String> {
    if (context != null) {
      runCatching {
        context.assets.open(ASSET_PATH).use { stream ->
          BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readLines()
        }
      }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
    }

    val candidatePaths = listOf(
      File("app/src/main/assets/$ASSET_PATH"),
      File("src/main/assets/$ASSET_PATH"),
      File("../app/src/main/assets/$ASSET_PATH"),
    )
    for (file in candidatePaths) {
      if (file.exists() && file.isFile) {
        runCatching {
          file.readLines(Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
      }
    }

    return FALLBACK_CORE_TSV.lines()
  }

  private val FALLBACK_CORE_TSV = """
    eco	name	pgn	uci	epd
    B00	King's Pawn Game	1. e4	e2e4	rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -
    C20	King's Pawn Game	1. e4 e5	e2e4 e7e5	rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -
    C40	King's Knight Opening	1. e4 e5 2. Nf3	e2e4 e7e5 g1f3	rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq -
    C44	King's Pawn Game: Tayler Opening	1. e4 e5 2. Nf3 Nc6	e2e4 e7e5 g1f3 b8c6	r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq -
    C50	Italian Game	1. e4 e5 2. Nf3 Nc6 3. Bc4	e2e4 e7e5 g1f3 b8c6 f1c4	r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq -
    C60	Ruy Lopez	1. e4 e5 2. Nf3 Nc6 3. Bb5	e2e4 e7e5 g1f3 b8c6 f1b5	r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq -
    C65	Ruy Lopez: Berlin Defense	1. e4 e5 2. Nf3 Nc6 3. Bb5 Nf6	e2e4 e7e5 g1f3 b8c6 f1b5 g8f6	r1bqkb1r/pppp1ppp/2n2n2/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R w KQkq -
    B20	Sicilian Defense	1. e4 c5	e2e4 c7c5	rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -
    C00	French Defense	1. e4 e6	e2e4 e7e6	rnbqkbnr/pppp1ppp/4p3/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -
    B10	Caro-Kann Defense	1. e4 c6	e2e4 c7c6	rnbqkbnr/pp1ppppp/2p5/8/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -
    D00	Queen's Pawn Game	1. d4 d5	d2d4 d7d5	rnbqkbnr/ppp1pppp/8/3p4/3P4/8/PPP1PPPP/RNBQKBNR w KQkq -
    D06	Queen's Gambit	1. d4 d5 2. c4	d2d4 d7d5 c2c4	rnbqkbnr/ppp1pppp/8/3p4/2PP4/8/PP2PPPP/RNBQKBNR b KQkq -
  """.trimIndent()
}
