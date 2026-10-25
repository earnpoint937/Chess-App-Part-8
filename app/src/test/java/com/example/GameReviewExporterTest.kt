package com.example

import com.example.domain.chess.GameReviewExporter
import com.example.domain.chess.PgnParseResult
import com.example.domain.chess.PgnParser
import com.example.domain.chess.ReviewMoveClassification
import com.example.domain.engine.EngineSearchSettings
import com.example.domain.engine.EvaluationScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameReviewExporterTest {

  @Test
  fun `exportReviewData has header lines, exactly one line per ply, and 17 tab separated columns`() {
    val pgn = """
      [Event "World Championship"]
      [Site "London"]
      [Date "2018.11.09"]
      [White "Caruana, Fabiano"]
      [Black "Carlsen, Magnus"]
      [Result "1/2-1/2"]
      [WhiteElo "2832"]
      [BlackElo "2835"]

      1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 1/2-1/2
    """.trimIndent()

    val parsed = (PgnParser.parse(pgn) as PgnParseResult.Success).game
    assertEquals(6, parsed.plies.size)

    val searchSettings = EngineSearchSettings(
      timeSeconds = 1.0f,
      targetDepth = 15,
    )

    val exported = GameReviewExporter.exportReviewData(
      whitePlayer = parsed.whitePlayer,
      whiteElo = parsed.whiteElo,
      blackPlayer = parsed.blackPlayer,
      blackElo = parsed.blackElo,
      result = parsed.result,
      engineName = "Stockfish 19",
      searchSettings = searchSettings,
      plies = parsed.plies,
      reviewSummary = null,
    )

    // Verify compact text with no blank lines
    val lines = exported.lines()
    assertFalse("Export should not contain blank lines", lines.any { it.isBlank() })

    // Verify header lines
    assertTrue(lines[0].startsWith("White: Caruana, Fabiano (2832)"))
    assertTrue(lines[1].startsWith("Black: Carlsen, Magnus (2835)"))
    assertEquals("Result: 1/2-1/2", lines[2])
    assertEquals("Engine: Stockfish 19", lines[3])
    assertEquals("Settings: time per move 1.0s, depth 15, MultiPV 3", lines[4])

    val headerCount = 5
    val plyLines = lines.drop(headerCount)

    // Exactly one line per ply
    assertEquals(parsed.plies.size, plyLines.size)

    val validReasonCodes = setOf(
      "BEST_MATCH",
      "LOSS_BAND",
      "MISS_RULE",
      "BRILLIANT_RULE",
      "GREAT_RULE",
      "BOOK",
      "FORCED",
    )

    // Exactly 17 tab-separated columns per ply
    plyLines.forEachIndexed { index, line ->
      val cols = line.split("\t")
      assertEquals("Line $index must have exactly 17 columns", 17, cols.size)

      // Column 0: ply number (1-based)
      assertEquals((index + 1).toString(), cols[0])
      // Column 1: side (W/B)
      assertEquals(if (index % 2 == 0) "W" else "B", cols[1])
      // Column 2: SAN of the played move
      assertEquals(parsed.plies[index].san, cols[2])
      // Column 4: label reason code
      assertTrue("Reason code ${cols[4]} must be in $validReasonCodes", cols[4] in validReasonCodes)
      // Column 16: forced-mate-available flag (yes/no)
      assertTrue("Forced mate flag must be yes or no", cols[16] in setOf("yes", "no"))
    }
  }
}
