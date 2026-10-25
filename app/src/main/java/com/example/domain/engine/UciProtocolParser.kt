package com.example.domain.engine

import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.PgnParser
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType

data class ParsedUciInfo(
  val depth: Int,
  val selectiveDepth: Int? = null,
  val multiPv: Int = 1,
  val evaluation: EvaluationScore,
  val wdl: WdlStats? = null,
  val nodes: Long? = null,
  val nps: Long? = null,
  val timeMillis: Long? = null,
  val pvUciMoves: List<String> = emptyList(),
)

/**
 * Pure parser and command builder for the Universal Chess Interface (UCI) protocol.
 *
 * Important UCI specification note:
 * UCI engines (including Stockfish 19) report `score cp <x>`, `score mate <y>`, and `wdl <w> <d> <l>`
 * from the perspective of the side to move (`position.sideToMove`). This parser normalizes all scores
 * and WDL statistics into White's perspective so the entire application uses one consistent convention.
 */
object UciProtocolParser {

  fun buildPositionCommand(fen: String, uciMoves: List<String> = emptyList()): String {
    val base = if (fen == ChessPosition.STANDARD_INITIAL_FEN) {
      "position startpos"
    } else {
      "position fen $fen"
    }
    return if (uciMoves.isEmpty()) {
      base
    } else {
      "$base moves ${uciMoves.joinToString(" ")}"
    }
  }

  fun buildGoCommand(settings: EngineSearchSettings): String {
    return settings.uciGoCommand
  }

  fun buildGoCommand(limits: SearchLimitsPreset): String {
    return "go depth ${limits.targetDepth} movetime ${limits.moveTimeMillis}"
  }

  fun buildSetOptionCommand(name: String, value: Any? = null): String {
    return if (value == null) {
      "setoption name $name"
    } else {
      "setoption name $name value $value"
    }
  }

  fun parseIdName(line: String): String? {
    val trimmed = line.trim()
    if (!trimmed.startsWith("id name ")) return null
    return trimmed.removePrefix("id name ").trim().ifEmpty { null }
  }

  fun parseIdAuthor(line: String): String? {
    val trimmed = line.trim()
    if (!trimmed.startsWith("id author ")) return null
    return trimmed.removePrefix("id author ").trim().ifEmpty { null }
  }

  /**
   * Parses a UCI `option name <name> type <type> [default <val>] [min <min>] [max <max>]` line.
   */
  fun parseOptionLine(line: String): UciOptionDescription? {
    val trimmed = line.trim()
    if (!trimmed.startsWith("option name ")) return null
    val tokens = trimmed.split(Regex("""\s+"""))
    val typeIdx = tokens.indexOf("type")
    if (typeIdx <= 2 || typeIdx + 1 >= tokens.size) return null

    val name = tokens.subList(2, typeIdx).joinToString(" ")
    val type = tokens[typeIdx + 1]

    var defaultValue: String? = null
    var minVal: Int? = null
    var maxVal: Int? = null

    val keywords = setOf("default", "min", "max", "var")
    var i = typeIdx + 2
    while (i < tokens.size) {
      when (tokens[i]) {
        "default" -> {
          val valTokens = mutableListOf<String>()
          var j = i + 1
          while (j < tokens.size && tokens[j] !in keywords) {
            valTokens.add(tokens[j])
            j++
          }
          defaultValue = valTokens.joinToString(" ").ifEmpty { null }
          i = j
        }
        "min" -> {
          minVal = tokens.getOrNull(i + 1)?.toIntOrNull()
          i += 2
        }
        "max" -> {
          maxVal = tokens.getOrNull(i + 1)?.toIntOrNull()
          i += 2
        }
        else -> i++
      }
    }

    return UciOptionDescription(
      name = name,
      type = type,
      defaultValue = defaultValue,
      min = minVal,
      max = maxVal,
    )
  }

  fun parseInfoLine(line: String, sideToMove: PieceColor): ParsedUciInfo? {
    val tokens = line.trim().split(Regex("""\s+"""))
    if (tokens.firstOrNull() != "info") return null

    var depth = 0
    var selDepth: Int? = null
    var multiPv = 1
    var rawScoreType: String? = null
    var rawScoreValue: Int? = null
    var wdlStats: WdlStats? = null
    var nodes: Long? = null
    var nps: Long? = null
    var timeMillis: Long? = null
    val pvMoves = mutableListOf<String>()

    var i = 1
    while (i < tokens.size) {
      when (tokens[i]) {
        "depth" -> {
          depth = tokens.getOrNull(i + 1)?.toIntOrNull() ?: depth
          i += 2
        }
        "seldepth" -> {
          selDepth = tokens.getOrNull(i + 1)?.toIntOrNull() ?: selDepth
          i += 2
        }
        "multipv" -> {
          multiPv = (tokens.getOrNull(i + 1)?.toIntOrNull() ?: 1).coerceAtLeast(1)
          i += 2
        }
        "score" -> {
          val kind = tokens.getOrNull(i + 1)
          val value = tokens.getOrNull(i + 2)?.toIntOrNull()
          if (kind in listOf("cp", "mate") && value != null) {
            rawScoreType = kind
            rawScoreValue = value
            i += 3
            if (tokens.getOrNull(i) in listOf("lowerbound", "upperbound")) {
              i++
            }
          } else {
            i++
          }
        }
        "wdl" -> {
          val w = tokens.getOrNull(i + 1)?.toIntOrNull()
          val d = tokens.getOrNull(i + 2)?.toIntOrNull()
          val l = tokens.getOrNull(i + 3)?.toIntOrNull()
          if (w != null && d != null && l != null) {
            wdlStats = if (sideToMove == PieceColor.WHITE) {
              WdlStats(whiteWinPerMille = w, drawPerMille = d, blackWinPerMille = l)
            } else {
              WdlStats(whiteWinPerMille = l, drawPerMille = d, blackWinPerMille = w)
            }
            i += 4
          } else {
            i++
          }
        }
        "nodes" -> {
          nodes = tokens.getOrNull(i + 1)?.toLongOrNull() ?: nodes
          i += 2
        }
        "nps" -> {
          nps = tokens.getOrNull(i + 1)?.toLongOrNull() ?: nps
          i += 2
        }
        "time" -> {
          timeMillis = tokens.getOrNull(i + 1)?.toLongOrNull() ?: timeMillis
          i += 2
        }
        "pv" -> {
          for (j in (i + 1) until tokens.size) {
            pvMoves.add(tokens[j])
          }
          break
        }
        "string" -> {
          // `info string ...` carries human-readable commentary to end of line
          break
        }
        else -> i++
      }
    }

    val scoreValue = rawScoreValue ?: return null
    val signMultiplier = if (sideToMove == PieceColor.WHITE) 1 else -1
    val normalizedEval = when (rawScoreType) {
      "cp" -> EvaluationScore.Centipawns(scoreValue * signMultiplier)
      "mate" -> {
        if (scoreValue == 0) {
          // Side to move is checkmated on the board: if White is to move, Black won (-1); if Black is to move, White won (+1)
          EvaluationScore.MateIn(if (sideToMove == PieceColor.WHITE) -1 else 1)
        } else {
          EvaluationScore.MateIn(scoreValue * signMultiplier)
        }
      }
      else -> return null
    }

    return ParsedUciInfo(
      depth = depth,
      selectiveDepth = selDepth,
      multiPv = multiPv,
      evaluation = normalizedEval,
      wdl = wdlStats,
      nodes = nodes,
      nps = nps,
      timeMillis = timeMillis,
      pvUciMoves = pvMoves,
    )
  }

  fun parseBestMoveLine(line: String): String? {
    val tokens = line.trim().split(Regex("""\s+"""))
    if (tokens.firstOrNull() != "bestmove") return null
    val moveToken = tokens.getOrNull(1)?.trim() ?: return null
    if (moveToken == "(none)" || moveToken == "0000" || moveToken.length < 4) return null
    return moveToken
  }

  fun resolveUciMove(position: ChessPosition, uciMove: String): ChessMove? {
    val clean = uciMove.trim().lowercase()
    if (clean.length < 4) return null
    val from = BoardSquare.fromAlgebraic(clean.substring(0, 2)) ?: return null
    val to = BoardSquare.fromAlgebraic(clean.substring(2, 4)) ?: return null
    val promoChar = clean.getOrNull(4)
    val promoType = promoChar?.let { PieceType.fromSymbol(it) }

    return position.legalMoves().firstOrNull { candidate ->
      candidate.from == from &&
        candidate.to == to &&
        candidate.promotion == promoType
    }
  }

  /**
   * Walks a sequence of UCI moves from [initialPosition], converting each into a validated legal
   * [ChessMove] and SAN string. Stops immediately and rejects any illegal move.
   */
  fun resolvePrincipalVariation(
    initialPosition: ChessPosition,
    pvUciMoves: List<String>,
  ): Pair<List<ChessMove>, List<String>> {
    val legalMoves = mutableListOf<ChessMove>()
    val sanMoves = mutableListOf<String>()
    var currentPos = initialPosition

    for (uci in pvUciMoves) {
      val resolved = resolveUciMove(currentPos, uci) ?: break
      val san = PgnParser.formatMoveToSan(currentPos, resolved)
      legalMoves.add(resolved)
      sanMoves.add(san)
      currentPos = currentPos.applyMove(resolved)
    }
    return legalMoves to sanMoves
  }

  /**
   * Builds a validated [PvLine] from a [ParsedUciInfo] and starting [ChessPosition].
   */
  fun toValidatedPvLine(
    position: ChessPosition,
    info: ParsedUciInfo,
  ): PvLine {
    val (legalMoves, sanMoves) = resolvePrincipalVariation(position, info.pvUciMoves)
    val validatedUciMoves = legalMoves.map { it.toUciString() }
    return PvLine(
      multiPvIndex = info.multiPv,
      depth = info.depth,
      selectiveDepth = info.selectiveDepth,
      evaluation = info.evaluation,
      wdl = info.wdl,
      nodes = info.nodes,
      nps = info.nps,
      uciMoves = validatedUciMoves,
      legalMoves = legalMoves,
      sanMoves = sanMoves,
    )
  }
}
