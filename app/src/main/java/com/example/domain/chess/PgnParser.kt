package com.example.domain.chess

import com.example.domain.engine.EvaluationScore
import com.example.domain.engine.PvLine
import kotlin.math.roundToInt

data class PlayedPly(
  val plyIndex: Int,
  val moveNumber: Int,
  val color: PieceColor,
  val san: String,
  val move: ChessMove,
  val positionBefore: ChessPosition,
  val positionAfter: ChessPosition,
  val evaluation: EvaluationScore = EvaluationScore.Unavailable,
  val evaluationBefore: EvaluationScore = EvaluationScore.Unavailable,
  val moveQuality: MoveQuality? = null,
  val reviewClassification: ReviewMoveClassification? = null,
  val isBookMove: Boolean = false,
  val isForcedMove: Boolean = false,
  val winPercentBefore: Double? = null,
  val winPercentAfter: Double? = null,
  val winPercentLoss: Double? = null,
  val moveAccuracy: Double? = null,
  val bestAlternativeSan: String? = null,
  val bestAlternativeMove: ChessMove? = null,
  val multiPvLinesBefore: List<PvLine> = emptyList(),
  val punishingReplyMove: ChessMove? = null,
  val punishingReplySan: String? = null,
  val continuationMoves: List<ChessMove> = emptyList(),
) {
  val label: String?
    get() = reviewClassification?.displayName ?: moveQuality?.displayName

  val topLines: List<PvLine>
    get() = multiPvLinesBefore

  val formattedLabel: String
    get() = if (color == PieceColor.WHITE) {
      "$moveNumber. $san"
    } else {
      "$moveNumber... $san"
    }
}

data class ParsedPgnGame(
  val rawPgn: String,
  val whitePlayer: String?,
  val blackPlayer: String?,
  val result: String?,
  val date: String?,
  val opening: String?,
  val event: String?,
  val initialPosition: ChessPosition,
  val plies: List<PlayedPly>,
  val whiteElo: String? = null,
  val blackElo: String? = null,
) {
  fun positionAtPly(plyCount: Int): ChessPosition {
    if (plyCount <= 0 || plies.isEmpty()) return initialPosition
    val index = (plyCount - 1).coerceIn(0, plies.lastIndex)
    return plies[index].positionAfter
  }

  fun plyAt(plyCount: Int): PlayedPly? {
    if (plyCount <= 0 || plies.isEmpty()) return null
    return plies.getOrNull(plyCount - 1)
  }
}

sealed interface PgnParseResult {
  data class Success(val game: ParsedPgnGame) : PgnParseResult
  data class Error(val message: String) : PgnParseResult
}

object PgnParser {
  private val headerRegex = Regex("""\[\s*([A-Za-z0-9_]+)\s+"([^"]*)"\s*]""")
  private val evalCommentRegex = Regex("""\[%eval\s+([+-]?\d+(?:\.\d+)?|#[+-]?\d+)]""")
  private val resultTokens = setOf("1-0", "0-1", "1/2-1/2", "*")

  fun parse(rawInput: String): PgnParseResult {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) {
      return PgnParseResult.Error("Please paste or select a non-empty PGN game.")
    }

    val headers = mutableMapOf<String, String>()
    for (match in headerRegex.findAll(trimmed)) {
      val key = match.groupValues[1]
      val value = match.groupValues[2].trim()
      headers[key] = value
    }

    val withoutHeaders = headerRegex.replace(trimmed, " ")
    val moveTextBuilder = StringBuilder()
    for (line in withoutHeaders.lines()) {
      if (!line.trimStart().startsWith("%")) {
        moveTextBuilder.append(line).append('\n')
      }
    }

    val whitePlayer = cleanMetadataValue(headers["White"])
    val blackPlayer = cleanMetadataValue(headers["Black"])
    val whiteElo = cleanMetadataValue(headers["WhiteElo"])
    val blackElo = cleanMetadataValue(headers["BlackElo"])
    val headerResult = cleanResultValue(headers["Result"])
    val date = cleanDateValue(headers["Date"] ?: headers["UTCDate"])
    val opening = cleanMetadataValue(headers["Opening"] ?: headers["ECO"])
    val event = cleanMetadataValue(headers["Event"])

    val initialPosition = headers["FEN"]?.let { ChessPosition.fromFen(it) }
      ?: ChessPosition.standardStartingPosition()
    var currentPos = initialPosition
    val plies = mutableListOf<PlayedPly>()
    var trailingResult: String? = null

    val tokensWithComments = tokenizeMoveText(moveTextBuilder.toString())
    for (token in tokensWithComments) {
      if (token.startsWith("{") && token.endsWith("}")) {
        val evalMatch = evalCommentRegex.find(token)
        if (evalMatch != null && plies.isNotEmpty()) {
          val parsedEval = parseEvalToken(evalMatch.groupValues[1])
          if (parsedEval != EvaluationScore.Unavailable) {
            val lastIdx = plies.lastIndex
            plies[lastIdx] = plies[lastIdx].copy(evaluation = parsedEval)
          }
        }
        continue
      }

      if (token in resultTokens) {
        if (token != "*") trailingResult = token
        continue
      }

      val withoutMoveNumber = token.replace(Regex("""^\d+\.+"""), "").trim()
      if (withoutMoveNumber.isEmpty()) continue
      if (withoutMoveNumber in resultTokens) {
        if (withoutMoveNumber != "*") trailingResult = withoutMoveNumber
        continue
      }
      if (withoutMoveNumber.startsWith("$")) continue

      val cleanSanInput = withoutMoveNumber
        .replace(Regex("""[!?]+$"""), "")
        .trim()
      if (cleanSanInput.isEmpty()) continue

      val resolvedMove = resolveSanMove(currentPos, cleanSanInput)
        ?: return PgnParseResult.Error("Unrecognized or illegal move \"$cleanSanInput\" in PGN.")

      val formattedSan = formatMoveToSan(currentPos, resolvedMove)
      val nextPos = currentPos.applyMove(resolvedMove)
      val plyNumber = plies.size + 1
      val moveNumber = (plyNumber + 1) / 2
      plies.add(
        PlayedPly(
          plyIndex = plyNumber,
          moveNumber = moveNumber,
          color = currentPos.sideToMove,
          san = formattedSan,
          move = resolvedMove,
          positionBefore = currentPos,
          positionAfter = nextPos,
        )
      )
      currentPos = nextPos
    }

    if (plies.isEmpty()) {
      return PgnParseResult.Error("No valid chess moves found in the provided PGN.")
    }

    return PgnParseResult.Success(
      ParsedPgnGame(
        rawPgn = trimmed,
        whitePlayer = whitePlayer,
        blackPlayer = blackPlayer,
        result = headerResult ?: trailingResult,
        date = date,
        opening = opening,
        event = event,
        initialPosition = initialPosition,
        plies = plies,
        whiteElo = whiteElo,
        blackElo = blackElo,
      )
    )
  }

  fun exportToPgn(
    plies: List<PlayedPly>,
    whitePlayer: String? = null,
    blackPlayer: String? = null,
    result: String? = null,
  ): String {
    val sb = StringBuilder()
    if (!whitePlayer.isNullOrBlank()) sb.append("[White \"").append(whitePlayer).append("\"]\n")
    if (!blackPlayer.isNullOrBlank()) sb.append("[Black \"").append(blackPlayer).append("\"]\n")
    if (!result.isNullOrBlank()) sb.append("[Result \"").append(result).append("\"]\n")
    if (sb.isNotEmpty()) sb.append('\n')

    val movesPart = plies.joinToString(" ") { ply ->
      if (ply.color == PieceColor.WHITE) {
        "${ply.moveNumber}. ${ply.san}"
      } else {
        ply.san
      }
    }
    sb.append(movesPart)
    if (!result.isNullOrBlank()) {
      if (movesPart.isNotEmpty()) sb.append(' ')
      sb.append(result)
    }
    return sb.toString().trim()
  }

  fun resolveSanMove(position: ChessPosition, rawSan: String): ChessMove? {
    val san = rawSan
      .replace("0-0-0", "O-O-O")
      .replace("0-0", "O-O")
      .trimEnd('+', '#', '!', '?')

    val legalMoves = position.legalMoves()
    if (san == "O-O") {
      return legalMoves.firstOrNull { it.isCastlingKingside }
    }
    if (san == "O-O-O") {
      return legalMoves.firstOrNull { it.isCastlingQueenside }
    }

    var working = san
    var promotionType: PieceType? = null
    val promoIdx = working.indexOf('=')
    if (promoIdx != -1 && promoIdx + 1 < working.length) {
      promotionType = PieceType.fromSymbol(working[promoIdx + 1])
      working = working.substring(0, promoIdx)
    } else if (
      working.length >= 3 &&
      working.last() in listOf('Q', 'R', 'B', 'N') &&
      working[working.length - 2].isDigit()
    ) {
      promotionType = PieceType.fromSymbol(working.last())
      working = working.dropLast(1)
    }

    if (working.length < 2) return null
    val destStr = working.takeLast(2)
    val destSquare = BoardSquare.fromAlgebraic(destStr) ?: return null
    val prefix = working.dropLast(2).replace("x", "")

    val pieceType: PieceType
    val disambig: String
    if (prefix.isNotEmpty() && prefix[0].isUpperCase()) {
      pieceType = PieceType.fromSymbol(prefix[0]) ?: return null
      disambig = prefix.substring(1)
    } else {
      pieceType = PieceType.PAWN
      disambig = prefix
    }

    var disambigFile: Int? = null
    var disambigRank: Int? = null
    for (ch in disambig) {
      if (ch in 'a'..'h') disambigFile = ch - 'a'
      if (ch in '1'..'8') disambigRank = ch - '1'
    }

    return legalMoves.firstOrNull { candidate ->
      val piece = position.pieceAt(candidate.from) ?: return@firstOrNull false
      piece.type == pieceType &&
        candidate.to == destSquare &&
        candidate.promotion == promotionType &&
        (disambigFile == null || candidate.from.file == disambigFile) &&
        (disambigRank == null || candidate.from.rank == disambigRank)
    }
  }

  fun formatMoveToSan(position: ChessPosition, move: ChessMove): String {
    val baseSan = if (move.isCastlingKingside) {
      "O-O"
    } else if (move.isCastlingQueenside) {
      "O-O-O"
    } else {
      val piece = position.pieceAt(move.from) ?: return move.to.algebraic
      val isCapture = position.pieceAt(move.to) != null || move.isEnPassant

      val sb = StringBuilder()
      if (piece.type == PieceType.PAWN) {
        if (isCapture) {
          sb.append('a' + move.from.file)
          sb.append('x')
        }
        sb.append(move.to.algebraic)
        if (move.promotion != null) {
          sb.append('=').append(move.promotion.algebraicSymbol)
        }
      } else {
        sb.append(piece.type.algebraicSymbol)
        val ambiguous = position.legalMoves().filter {
          it != move &&
            it.to == move.to &&
            position.pieceAt(it.from)?.type == piece.type
        }
        if (ambiguous.isNotEmpty()) {
          val sameFile = ambiguous.any { it.from.file == move.from.file }
          val sameRank = ambiguous.any { it.from.rank == move.from.rank }
          if (!sameFile) {
            sb.append('a' + move.from.file)
          } else if (!sameRank) {
            sb.append(move.from.rank + 1)
          } else {
            sb.append(move.from.algebraic)
          }
        }
        if (isCapture) sb.append('x')
        sb.append(move.to.algebraic)
      }
      sb.toString()
    }

    val afterPos = position.applyMove(move)
    val suffix = when (afterPos.gameStatus()) {
      GameStatus.CHECKMATE -> "#"
      GameStatus.CHECK -> "+"
      else -> ""
    }
    return "$baseSan$suffix"
  }

  private fun parseEvalToken(raw: String): EvaluationScore {
    return if (raw.startsWith("#")) {
      val mateMoves = raw.removePrefix("#").toIntOrNull()
      if (mateMoves != null) EvaluationScore.MateIn(mateMoves) else EvaluationScore.Unavailable
    } else {
      val pawns = raw.toDoubleOrNull()
      if (pawns != null) {
        EvaluationScore.Centipawns((pawns * 100.0).roundToInt())
      } else {
        EvaluationScore.Unavailable
      }
    }
  }

  private fun tokenizeMoveText(text: String): List<String> {
    val tokens = mutableListOf<String>()
    var i = 0
    val n = text.length
    var parenDepth = 0

    while (i < n) {
      val c = text[i]
      if (c == ';') {
        while (i < n && text[i] != '\n') i++
        continue
      }
      if (c == '(') {
        parenDepth++
        i++
        continue
      }
      if (c == ')') {
        if (parenDepth > 0) parenDepth--
        i++
        continue
      }
      if (parenDepth > 0) {
        i++
        continue
      }
      if (c == '{') {
        val start = i
        while (i < n && text[i] != '}') i++
        if (i < n) i++
        tokens.add(text.substring(start, i))
        continue
      }
      if (c.isWhitespace()) {
        i++
        continue
      }
      val start = i
      while (i < n && !text[i].isWhitespace() && text[i] !in listOf('{', '}', '(', ')', ';')) {
        i++
      }
      tokens.add(text.substring(start, i))
    }
    return tokens
  }

  private fun cleanMetadataValue(value: String?): String? {
    val v = value?.trim() ?: return null
    if (v.isEmpty() || v == "?" || v == "??" || v == "-" || v.equals("Unknown", ignoreCase = true)) {
      return null
    }
    return v
  }

  private fun cleanResultValue(value: String?): String? {
    val v = value?.trim() ?: return null
    return if (v in setOf("1-0", "0-1", "1/2-1/2")) v else null
  }

  private fun cleanDateValue(value: String?): String? {
    val v = value?.trim() ?: return null
    if (v.isEmpty() || v.contains('?')) return null
    return v
  }
}
