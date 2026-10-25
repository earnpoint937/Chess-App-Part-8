package com.example.domain.chess

import kotlin.math.abs
import kotlin.math.sign

enum class PieceColor {
  WHITE,
  BLACK;

  val opposite: PieceColor
    get() = if (this == WHITE) BLACK else WHITE
}

enum class PieceType(
  val algebraicSymbol: String,
  val fenCharWhite: Char,
  val fenCharBlack: Char,
  val centipawnValue: Int,
  val whiteAssetName: String,
  val blackAssetName: String,
) {
  KING("K", 'K', 'k', 20000, "white_king.webp", "black_king.webp"),
  QUEEN("Q", 'Q', 'q', 900, "white_queen.webp", "black_queen.webp"),
  ROOK("R", 'R', 'r', 500, "white_rook.webp", "black_rook.webp"),
  BISHOP("B", 'B', 'b', 330, "white_bishop.webp", "black_bishop.webp"),
  KNIGHT("N", 'N', 'n', 320, "white_knight.webp", "black_knight.webp"),
  PAWN("", 'P', 'p', 100, "white_pawn.webp", "black_pawn.webp");

  companion object {
    fun fromSymbol(char: Char): PieceType? = when (char.uppercaseChar()) {
      'K' -> KING
      'Q' -> QUEEN
      'R' -> ROOK
      'B' -> BISHOP
      'N' -> KNIGHT
      'P' -> PAWN
      else -> null
    }
  }
}

data class ChessPiece(
  val type: PieceType,
  val color: PieceColor,
) {
  val fenChar: Char
    get() = if (color == PieceColor.WHITE) type.fenCharWhite else type.fenCharBlack
}

/**
 * Zero-indexed board square where file is 0..7 (a..h) and rank is 0..7 (1..8, from White's bottom rank).
 */
data class BoardSquare(
  val file: Int,
  val rank: Int,
) {
  val isValid: Boolean
    get() = file in 0..7 && rank in 0..7

  val algebraic: String
    get() = "${('a' + file)}${rank + 1}"

  companion object {
    fun fromAlgebraic(coord: String): BoardSquare? {
      if (coord.length != 2) return null
      val file = coord[0] - 'a'
      val rank = coord[1] - '1'
      val sq = BoardSquare(file, rank)
      return if (sq.isValid) sq else null
    }
  }
}

data class CastlingRights(
  val whiteKingside: Boolean = true,
  val whiteQueenside: Boolean = true,
  val blackKingside: Boolean = true,
  val blackQueenside: Boolean = true,
) {
  fun toFenString(): String {
    val sb = StringBuilder()
    if (whiteKingside) sb.append('K')
    if (whiteQueenside) sb.append('Q')
    if (blackKingside) sb.append('k')
    if (blackQueenside) sb.append('q')
    return if (sb.isEmpty()) "-" else sb.toString()
  }
}

data class ChessMove(
  val from: BoardSquare,
  val to: BoardSquare,
  val promotion: PieceType? = null,
  val isCastlingKingside: Boolean = false,
  val isCastlingQueenside: Boolean = false,
  val isEnPassant: Boolean = false,
) {
  fun toUciString(): String {
    val promoSuffix = promotion?.fenCharBlack?.toString() ?: ""
    return "${from.algebraic}${to.algebraic}$promoSuffix"
  }
}

enum class GameStatus {
  ONGOING,
  CHECK,
  CHECKMATE,
  STALEMATE,
  DRAW_FIFTY_MOVE,
  DRAW_INSUFFICIENT_MATERIAL,
}

/**
 * Immutable chess position implementing full FIDE legal move rules:
 * - Legal moves, turn tracking, check, checkmate, stalemate, insufficient material
 * - Castling (including check and transit-square attack restrictions)
 * - En passant (including discovered-check pin verification)
 * - Pawn promotion (Queen, Rook, Bishop, Knight)
 * - Full FEN import and export
 */
data class ChessPosition(
  val pieces: Map<BoardSquare, ChessPiece>,
  val sideToMove: PieceColor = PieceColor.WHITE,
  val castlingRights: CastlingRights = CastlingRights(),
  val enPassantTarget: BoardSquare? = null,
  val halfMoveClock: Int = 0,
  val fullMoveNumber: Int = 1,
  val lastMove: ChessMove? = null,
) {
  fun pieceAt(square: BoardSquare): ChessPiece? = pieces[square]

  fun isInCheck(color: PieceColor = sideToMove): Boolean = isKingAttacked(color)

  fun gameStatus(): GameStatus {
    val legal = legalMoves()
    val inCheck = isInCheck(sideToMove)
    if (legal.isEmpty()) {
      return if (inCheck) GameStatus.CHECKMATE else GameStatus.STALEMATE
    }
    if (halfMoveClock >= 100) return GameStatus.DRAW_FIFTY_MOVE
    if (isInsufficientMaterial()) return GameStatus.DRAW_INSUFFICIENT_MATERIAL
    return if (inCheck) GameStatus.CHECK else GameStatus.ONGOING
  }

  private fun isInsufficientMaterial(): Boolean {
    val nonKings = pieces.values.filter { it.type != PieceType.KING }
    if (nonKings.isEmpty()) return true
    if (nonKings.size == 1) {
      val sole = nonKings.first().type
      if (sole == PieceType.BISHOP || sole == PieceType.KNIGHT) return true
    }
    return false
  }

  fun legalMoves(): List<ChessMove> {
    val pseudoMoves = mutableListOf<ChessMove>()
    for ((from, piece) in pieces) {
      if (piece.color != sideToMove) continue
      pseudoMoves.addAll(generatePseudoLegalMovesForSquare(from, piece))
    }
    return pseudoMoves.filter { move ->
      if (move.isCastlingKingside || move.isCastlingQueenside) {
        if (isKingAttacked(sideToMove)) return@filter false
        val transitFile = if (move.isCastlingKingside) 5 else 3
        val transitSquare = BoardSquare(transitFile, move.from.rank)
        if (isSquareAttackedBy(transitSquare, sideToMove.opposite)) return@filter false
      }
      val nextPos = applyMoveUnchecked(move)
      !nextPos.isKingAttacked(sideToMove)
    }
  }

  fun legalMovesFrom(square: BoardSquare): List<ChessMove> {
    val piece = pieces[square] ?: return emptyList()
    if (piece.color != sideToMove) return emptyList()
    return legalMoves().filter { it.from == square }
  }

  fun applyMove(move: ChessMove): ChessPosition = applyMoveUnchecked(move)

  private fun applyMoveUnchecked(move: ChessMove): ChessPosition {
    val movingPiece = pieces[move.from] ?: return this
    val capturedTarget = pieces[move.to]
    val nextPieces = pieces.toMutableMap()
    nextPieces.remove(move.from)

    if (move.isEnPassant) {
      val capturedPawnSquare = BoardSquare(move.to.file, move.from.rank)
      nextPieces.remove(capturedPawnSquare)
    }

    if (move.isCastlingKingside) {
      val rank = move.from.rank
      val rook = nextPieces.remove(BoardSquare(7, rank))
      if (rook != null) {
        nextPieces[BoardSquare(5, rank)] = rook
      }
    } else if (move.isCastlingQueenside) {
      val rank = move.from.rank
      val rook = nextPieces.remove(BoardSquare(0, rank))
      if (rook != null) {
        nextPieces[BoardSquare(3, rank)] = rook
      }
    }

    val placedPiece = if (move.promotion != null) {
      ChessPiece(move.promotion, movingPiece.color)
    } else {
      movingPiece
    }
    nextPieces[move.to] = placedPiece

    val nextEnPassant = if (
      movingPiece.type == PieceType.PAWN &&
      abs(move.to.rank - move.from.rank) == 2
    ) {
      BoardSquare(move.from.file, (move.from.rank + move.to.rank) / 2)
    } else {
      null
    }

    val nextCastling = updateCastlingRights(move, movingPiece)
    val isCapture = capturedTarget != null || move.isEnPassant
    val nextHalfMove = if (movingPiece.type == PieceType.PAWN || isCapture) 0 else halfMoveClock + 1
    val nextFullMove = if (sideToMove == PieceColor.BLACK) fullMoveNumber + 1 else fullMoveNumber

    return ChessPosition(
      pieces = nextPieces,
      sideToMove = sideToMove.opposite,
      castlingRights = nextCastling,
      enPassantTarget = nextEnPassant,
      halfMoveClock = nextHalfMove,
      fullMoveNumber = nextFullMove,
      lastMove = move,
    )
  }

  private fun updateCastlingRights(move: ChessMove, movingPiece: ChessPiece): CastlingRights {
    var wk = castlingRights.whiteKingside
    var wq = castlingRights.whiteQueenside
    var bk = castlingRights.blackKingside
    var bq = castlingRights.blackQueenside

    if (movingPiece.type == PieceType.KING) {
      if (movingPiece.color == PieceColor.WHITE) {
        wk = false
        wq = false
      } else {
        bk = false
        bq = false
      }
    }

    if (move.from == BoardSquare(0, 0) || move.to == BoardSquare(0, 0)) wq = false
    if (move.from == BoardSquare(7, 0) || move.to == BoardSquare(7, 0)) wk = false
    if (move.from == BoardSquare(0, 7) || move.to == BoardSquare(0, 7)) bq = false
    if (move.from == BoardSquare(7, 7) || move.to == BoardSquare(7, 7)) bk = false

    return CastlingRights(
      whiteKingside = wk,
      whiteQueenside = wq,
      blackKingside = bk,
      blackQueenside = bq,
    )
  }

  fun toFen(): String {
    val sb = StringBuilder()
    for (rank in 7 downTo 0) {
      var emptyCount = 0
      for (file in 0..7) {
        val piece = pieces[BoardSquare(file, rank)]
        if (piece == null) {
          emptyCount++
        } else {
          if (emptyCount > 0) {
            sb.append(emptyCount)
            emptyCount = 0
          }
          sb.append(piece.fenChar)
        }
      }
      if (emptyCount > 0) sb.append(emptyCount)
      if (rank > 0) sb.append('/')
    }

    sb.append(' ')
    sb.append(if (sideToMove == PieceColor.WHITE) 'w' else 'b')
    sb.append(' ')
    sb.append(castlingRights.toFenString())
    sb.append(' ')
    sb.append(enPassantTarget?.algebraic ?: "-")
    sb.append(' ')
    sb.append(halfMoveClock)
    sb.append(' ')
    sb.append(fullMoveNumber)
    return sb.toString()
  }

  private fun isKingAttacked(kingColor: PieceColor): Boolean {
    val kingSquare = pieces.entries.firstOrNull {
      it.value.color == kingColor && it.value.type == PieceType.KING
    }?.key ?: return false
    return isSquareAttackedBy(kingSquare, kingColor.opposite)
  }

  fun isSquareAttackedBy(target: BoardSquare, attackerColor: PieceColor): Boolean {
    for ((from, piece) in pieces) {
      if (piece.color != attackerColor) continue
      if (canPieceAttackSquare(from, piece, target)) {
        return true
      }
    }
    return false
  }

  private fun canPieceAttackSquare(
    from: BoardSquare,
    piece: ChessPiece,
    target: BoardSquare,
  ): Boolean {
    val df = target.file - from.file
    val dr = target.rank - from.rank
    return when (piece.type) {
      PieceType.PAWN -> {
        val forward = if (piece.color == PieceColor.WHITE) 1 else -1
        dr == forward && abs(df) == 1
      }
      PieceType.KNIGHT -> {
        (abs(df) == 1 && abs(dr) == 2) || (abs(df) == 2 && abs(dr) == 1)
      }
      PieceType.KING -> {
        abs(df) <= 1 && abs(dr) <= 1 && (df != 0 || dr != 0)
      }
      PieceType.BISHOP -> {
        abs(df) == abs(dr) && df != 0 && isPathClear(from, target)
      }
      PieceType.ROOK -> {
        (df == 0 || dr == 0) && (df != 0 || dr != 0) && isPathClear(from, target)
      }
      PieceType.QUEEN -> {
        ((abs(df) == abs(dr)) || df == 0 || dr == 0) &&
          (df != 0 || dr != 0) &&
          isPathClear(from, target)
      }
    }
  }

  private fun isPathClear(from: BoardSquare, to: BoardSquare): Boolean {
    val stepFile = (to.file - from.file).sign
    val stepRank = (to.rank - from.rank).sign
    var curFile = from.file + stepFile
    var curRank = from.rank + stepRank
    while (curFile != to.file || curRank != to.rank) {
      if (pieces.containsKey(BoardSquare(curFile, curRank))) return false
      curFile += stepFile
      curRank += stepRank
    }
    return true
  }

  private fun generatePseudoLegalMovesForSquare(
    from: BoardSquare,
    piece: ChessPiece,
  ): List<ChessMove> {
    val result = mutableListOf<ChessMove>()
    when (piece.type) {
      PieceType.PAWN -> {
        val forward = if (piece.color == PieceColor.WHITE) 1 else -1
        val startRank = if (piece.color == PieceColor.WHITE) 1 else 6
        val promoRank = if (piece.color == PieceColor.WHITE) 7 else 0

        val oneStep = BoardSquare(from.file, from.rank + forward)
        if (oneStep.isValid && !pieces.containsKey(oneStep)) {
          if (oneStep.rank == promoRank) {
            listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT).forEach {
              result.add(ChessMove(from, oneStep, promotion = it))
            }
          } else {
            result.add(ChessMove(from, oneStep))
            val twoStep = BoardSquare(from.file, from.rank + forward * 2)
            if (from.rank == startRank && !pieces.containsKey(twoStep)) {
              result.add(ChessMove(from, twoStep))
            }
          }
        }

        for (df in listOf(-1, 1)) {
          val capSq = BoardSquare(from.file + df, from.rank + forward)
          if (!capSq.isValid) continue
          val targetPiece = pieces[capSq]
          if (targetPiece != null && targetPiece.color != piece.color) {
            if (capSq.rank == promoRank) {
              listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT).forEach {
                result.add(ChessMove(from, capSq, promotion = it))
              }
            } else {
              result.add(ChessMove(from, capSq))
            }
          } else if (enPassantTarget == capSq) {
            result.add(ChessMove(from, capSq, isEnPassant = true))
          }
        }
      }

      PieceType.KNIGHT -> {
        val jumps = listOf(
          -2 to -1, -2 to 1, -1 to -2, -1 to 2,
          1 to -2, 1 to 2, 2 to -1, 2 to 1,
        )
        for ((df, dr) in jumps) {
          val to = BoardSquare(from.file + df, from.rank + dr)
          if (!to.isValid) continue
          val occupant = pieces[to]
          if (occupant == null || occupant.color != piece.color) {
            result.add(ChessMove(from, to))
          }
        }
      }

      PieceType.BISHOP -> {
        val dirs = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        addSlidingMoves(from, piece.color, dirs, result)
      }

      PieceType.ROOK -> {
        val dirs = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        addSlidingMoves(from, piece.color, dirs, result)
      }

      PieceType.QUEEN -> {
        val dirs = listOf(
          -1 to -1, -1 to 1, 1 to -1, 1 to 1,
          -1 to 0, 1 to 0, 0 to -1, 0 to 1,
        )
        addSlidingMoves(from, piece.color, dirs, result)
      }

      PieceType.KING -> {
        for (df in -1..1) {
          for (dr in -1..1) {
            if (df == 0 && dr == 0) continue
            val to = BoardSquare(from.file + df, from.rank + dr)
            if (!to.isValid) continue
            val occupant = pieces[to]
            if (occupant == null || occupant.color != piece.color) {
              result.add(ChessMove(from, to))
            }
          }
        }
        val homeRank = if (piece.color == PieceColor.WHITE) 0 else 7
        val canKingside = if (piece.color == PieceColor.WHITE) {
          castlingRights.whiteKingside
        } else {
          castlingRights.blackKingside
        }
        val canQueenside = if (piece.color == PieceColor.WHITE) {
          castlingRights.whiteQueenside
        } else {
          castlingRights.blackQueenside
        }

        if (from == BoardSquare(4, homeRank)) {
          val kingsideRook = pieces[BoardSquare(7, homeRank)]
          if (
            canKingside &&
            kingsideRook?.type == PieceType.ROOK &&
            kingsideRook.color == piece.color &&
            !pieces.containsKey(BoardSquare(5, homeRank)) &&
            !pieces.containsKey(BoardSquare(6, homeRank))
          ) {
            result.add(
              ChessMove(
                from = from,
                to = BoardSquare(6, homeRank),
                isCastlingKingside = true,
              )
            )
          }
          val queensideRook = pieces[BoardSquare(0, homeRank)]
          if (
            canQueenside &&
            queensideRook?.type == PieceType.ROOK &&
            queensideRook.color == piece.color &&
            !pieces.containsKey(BoardSquare(1, homeRank)) &&
            !pieces.containsKey(BoardSquare(2, homeRank)) &&
            !pieces.containsKey(BoardSquare(3, homeRank))
          ) {
            result.add(
              ChessMove(
                from = from,
                to = BoardSquare(2, homeRank),
                isCastlingQueenside = true,
              )
            )
          }
        }
      }
    }
    return result
  }

  private fun addSlidingMoves(
    from: BoardSquare,
    color: PieceColor,
    directions: List<Pair<Int, Int>>,
    out: MutableList<ChessMove>,
  ) {
    for ((df, dr) in directions) {
      var curFile = from.file + df
      var curRank = from.rank + dr
      while (curFile in 0..7 && curRank in 0..7) {
        val to = BoardSquare(curFile, curRank)
        val occupant = pieces[to]
        if (occupant == null) {
          out.add(ChessMove(from, to))
        } else {
          if (occupant.color != color) {
            out.add(ChessMove(from, to))
          }
          break
        }
        curFile += df
        curRank += dr
      }
    }
  }

  companion object {
    const val STANDARD_INITIAL_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    fun standardStartingPosition(): ChessPosition {
      val map = mutableMapOf<BoardSquare, ChessPiece>()
      val backRankOrder = listOf(
        PieceType.ROOK,
        PieceType.KNIGHT,
        PieceType.BISHOP,
        PieceType.QUEEN,
        PieceType.KING,
        PieceType.BISHOP,
        PieceType.KNIGHT,
        PieceType.ROOK,
      )

      for (file in 0..7) {
        map[BoardSquare(file, 0)] = ChessPiece(backRankOrder[file], PieceColor.WHITE)
        map[BoardSquare(file, 1)] = ChessPiece(PieceType.PAWN, PieceColor.WHITE)
        map[BoardSquare(file, 6)] = ChessPiece(PieceType.PAWN, PieceColor.BLACK)
        map[BoardSquare(file, 7)] = ChessPiece(backRankOrder[file], PieceColor.BLACK)
      }

      return ChessPosition(
        pieces = map,
        sideToMove = PieceColor.WHITE,
        castlingRights = CastlingRights(),
      )
    }

    fun fromFen(fen: String): ChessPosition? {
      val parts = fen.trim().split(Regex("""\s+"""))
      if (parts.size < 2) return null
      val ranks = parts[0].split('/')
      if (ranks.size != 8) return null

      val pieces = mutableMapOf<BoardSquare, ChessPiece>()
      for (rankIdx in 0..7) {
        val rank = 7 - rankIdx
        var file = 0
        for (ch in ranks[rankIdx]) {
          if (ch.isDigit()) {
            file += ch.digitToInt()
          } else {
            val color = if (ch.isUpperCase()) PieceColor.WHITE else PieceColor.BLACK
            val type = PieceType.fromSymbol(ch) ?: return null
            if (file !in 0..7) return null
            pieces[BoardSquare(file, rank)] = ChessPiece(type, color)
            file++
          }
        }
        if (file != 8) return null
      }

      val sideToMove = when (parts[1]) {
        "w" -> PieceColor.WHITE
        "b" -> PieceColor.BLACK
        else -> return null
      }

      val castlingStr = parts.getOrNull(2) ?: "KQkq"
      val castling = CastlingRights(
        whiteKingside = 'K' in castlingStr,
        whiteQueenside = 'Q' in castlingStr,
        blackKingside = 'k' in castlingStr,
        blackQueenside = 'q' in castlingStr,
      )

      val epStr = parts.getOrNull(3) ?: "-"
      val epTarget = if (epStr != "-") BoardSquare.fromAlgebraic(epStr) else null
      val halfMove = parts.getOrNull(4)?.toIntOrNull() ?: 0
      val fullMove = parts.getOrNull(5)?.toIntOrNull() ?: 1

      return ChessPosition(
        pieces = pieces,
        sideToMove = sideToMove,
        castlingRights = castling,
        enPassantTarget = epTarget,
        halfMoveClock = halfMove,
        fullMoveNumber = fullMove,
      )
    }
  }
}
