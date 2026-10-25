package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.preferences.EvaluationBarPosition
import com.example.domain.assets.ChessAssetCatalog
import com.example.domain.assets.PieceSetOption
import com.example.domain.chess.BoardSquare
import com.example.domain.chess.ChessMove
import com.example.domain.chess.ChessPiece
import com.example.domain.chess.ChessPosition
import com.example.domain.chess.MoveQuality
import com.example.domain.chess.PieceColor
import com.example.domain.chess.PieceType
import com.example.domain.engine.EvaluationScore
import com.example.ui.theme.ArrowBlue
import com.example.ui.theme.ArrowContinuationLight
import com.example.ui.theme.ArrowOrange
import com.example.ui.theme.LocalChessBoardColors
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.QualityBest
import com.example.ui.theme.QualityBlunder
import com.example.ui.theme.QualityBook
import com.example.ui.theme.QualityBrilliant
import com.example.ui.theme.QualityExcellent
import com.example.ui.theme.QualityGood
import com.example.ui.theme.QualityGreat
import com.example.ui.theme.QualityInaccuracy
import com.example.ui.theme.QualityMiss
import com.example.ui.theme.QualityMistake
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class BoardArrow(
  val from: BoardSquare,
  val to: BoardSquare,
  val color: Color = ArrowBlue,
  val isThin: Boolean = false,
)

/**
 * Combined layout that aligns the slim evaluation bar to the exact pixel dimensions of the square chessboard.
 */
@Composable
fun BoardWithEvaluationBar(
  position: ChessPosition,
  evaluation: EvaluationScore,
  evalBarPosition: EvaluationBarPosition,
  selectedSquare: BoardSquare?,
  legalDestinationSquares: Set<BoardSquare>,
  bestMoveArrow: ChessMove?,
  showBestMoveArrow: Boolean,
  onSquareTap: (BoardSquare) -> Unit,
  modifier: Modifier = Modifier,
  pieceSet: PieceSetOption = PieceSetOption.MERIDIAN,
  isBoardFlipped: Boolean = false,
  currentMoveQuality: MoveQuality? = null,
  engineHintMove: ChessMove? = null,
  showEngineHint: Boolean = false,
  arrows: List<BoardArrow> = emptyList(),
  tintedSquares: Map<BoardSquare, Color> = emptyMap(),
  onMoveDragCommitted: ((BoardSquare, BoardSquare) -> Unit)? = null,
) {
  val barThickness = 20.dp
  val spacing = 8.dp

  BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    if (evalBarPosition == EvaluationBarPosition.LEFT_VERTICAL) {
      val boardSize = (maxWidth - barThickness - spacing).coerceAtLeast(180.dp)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        EvaluationBar(
          evaluation = evaluation,
          position = EvaluationBarPosition.LEFT_VERTICAL,
          isBoardFlipped = isBoardFlipped,
          modifier = Modifier
            .width(barThickness)
            .height(boardSize),
        )
        ChessboardView(
          position = position,
          selectedSquare = selectedSquare,
          legalDestinationSquares = legalDestinationSquares,
          bestMoveArrow = bestMoveArrow,
          showBestMoveArrow = showBestMoveArrow,
          engineHintMove = engineHintMove,
          showEngineHint = showEngineHint,
          arrows = arrows,
          tintedSquares = tintedSquares,
          pieceSet = pieceSet,
          isBoardFlipped = isBoardFlipped,
          currentMoveQuality = currentMoveQuality,
          onSquareTap = onSquareTap,
          onMoveDragCommitted = onMoveDragCommitted,
          modifier = Modifier.size(boardSize),
        )
      }
    } else {
      val boardSize = maxWidth.coerceAtLeast(180.dp)
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing),
      ) {
        EvaluationBar(
          evaluation = evaluation,
          position = EvaluationBarPosition.TOP_HORIZONTAL,
          isBoardFlipped = isBoardFlipped,
          modifier = Modifier
            .width(boardSize)
            .height(barThickness),
        )
        ChessboardView(
          position = position,
          selectedSquare = selectedSquare,
          legalDestinationSquares = legalDestinationSquares,
          bestMoveArrow = bestMoveArrow,
          showBestMoveArrow = showBestMoveArrow,
          engineHintMove = engineHintMove,
          showEngineHint = showEngineHint,
          arrows = arrows,
          tintedSquares = tintedSquares,
          pieceSet = pieceSet,
          isBoardFlipped = isBoardFlipped,
          currentMoveQuality = currentMoveQuality,
          onSquareTap = onSquareTap,
          onMoveDragCommitted = onMoveDragCommitted,
          modifier = Modifier.size(boardSize),
        )
      }
    }
  }
}


/**
 * High-contrast Evaluation Bar (Item 7):
 * - Pure white and dark charcoal fills with contrasting borders in both light and dark app themes.
 * - Clear midpoint divider line and track border preventing white from blending into light mode
 *   or black from blending into dark mode.
 * - Formatted numeric evaluation score (or mate score) rendered directly on the bar with high contrast.
 * - Supports both LEFT_VERTICAL and TOP_HORIZONTAL orientations.
 */
@Composable
fun EvaluationBar(
  evaluation: EvaluationScore,
  position: EvaluationBarPosition,
  modifier: Modifier = Modifier,
  isBoardFlipped: Boolean = false,
) {
  val boardColors = LocalChessBoardColors.current
  val trackBorderColor = Color(0xFF42474E)
  val shape = RoundedCornerShape(4.dp)
  val textMeasurer = rememberTextMeasurer()

  val targetWhiteFraction = evaluation.whiteFillFraction()
  val animatedWhiteFraction by animateFloatAsState(
    targetValue = targetWhiteFraction,
    animationSpec = tween(durationMillis = 220),
    label = "eval_bar_fill",
  )

  val displayText = evaluation.formattedDisplay()

  Box(
    modifier = modifier
      .clip(shape)
      .background(Color(0xFF161512))
      .border(width = 1.5.dp, color = trackBorderColor, shape = shape)
      .semantics {
        contentDescription = "Evaluation bar: ${evaluation.formattedDisplay()}"
      }
      .testTag("eval_bar_placeholder"),
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      if (position == EvaluationBarPosition.LEFT_VERTICAL) {
        val whiteHeight: Float
        val blackHeight: Float
        if (!isBoardFlipped) {
          blackHeight = size.height * (1f - animatedWhiteFraction)
          whiteHeight = size.height - blackHeight

          // Draw Black section at top
          drawRect(
            color = boardColors.evalBlackFill,
            topLeft = Offset.Zero,
            size = Size(size.width, blackHeight),
          )
          // Draw White section at bottom
          drawRect(
            color = boardColors.evalWhiteFill,
            topLeft = Offset(0f, blackHeight),
            size = Size(size.width, whiteHeight),
          )
        } else {
          whiteHeight = size.height * animatedWhiteFraction
          blackHeight = size.height - whiteHeight

          // Draw White section at top
          drawRect(
            color = boardColors.evalWhiteFill,
            topLeft = Offset.Zero,
            size = Size(size.width, whiteHeight),
          )
          // Draw Black section at bottom
          drawRect(
            color = boardColors.evalBlackFill,
            topLeft = Offset(0f, whiteHeight),
            size = Size(size.width, blackHeight),
          )
        }

        // Midpoint dividing line
        val midY = size.height * 0.5f
        drawLine(
          color = Color.Gray.copy(alpha = 0.8f),
          start = Offset(0f, midY),
          end = Offset(size.width, midY),
          strokeWidth = 1.5.dp.toPx(),
        )

        // Draw numeric evaluation score text with high contrast inside the bar
        if (size.height >= 80f) {
          val isWhiteDominant = animatedWhiteFraction >= 0.5f
          val textColor = if (isWhiteDominant) Color(0xFF161512) else Color(0xFFFFFFFF)
          val textLayout = textMeasurer.measure(
            text = displayText,
            style = TextStyle(
              fontFamily = MonoFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 9.sp,
              color = textColor,
            ),
          )
          val textX = (size.width - textLayout.size.width) / 2f
          val textY = if (isWhiteDominant) {
            // White advantage: draw near bottom
            size.height - textLayout.size.height - 4.dp.toPx()
          } else {
            // Black advantage: draw near top
            4.dp.toPx()
          }
          drawText(
            textLayoutResult = textLayout,
            topLeft = Offset(textX, textY),
          )
        }
      } else {
        // TOP_HORIZONTAL
        val whiteWidth = size.width * animatedWhiteFraction
        val blackWidth = size.width - whiteWidth

        drawRect(
          color = boardColors.evalWhiteFill,
          topLeft = Offset.Zero,
          size = Size(whiteWidth, size.height),
        )
        drawRect(
          color = boardColors.evalBlackFill,
          topLeft = Offset(whiteWidth, 0f),
          size = Size(blackWidth, size.height),
        )

        val midX = size.width * 0.5f
        drawLine(
          color = Color.Gray.copy(alpha = 0.8f),
          start = Offset(midX, 0f),
          end = Offset(midX, size.height),
          strokeWidth = 1.5.dp.toPx(),
        )

        if (size.width >= 100f) {
          val isWhiteDominant = animatedWhiteFraction >= 0.5f
          val textColor = if (isWhiteDominant) Color(0xFF161512) else Color(0xFFFFFFFF)
          val textLayout = textMeasurer.measure(
            text = displayText,
            style = TextStyle(
              fontFamily = MonoFontFamily,
              fontWeight = FontWeight.Bold,
              fontSize = 9.sp,
              color = textColor,
            ),
          )
          val textY = (size.height - textLayout.size.height) / 2f
          val textX = if (isWhiteDominant) 6.dp.toPx() else size.width - textLayout.size.width - 6.dp.toPx()
          drawText(
            textLayoutResult = textLayout,
            topLeft = Offset(textX, textY),
          )
        }
      }
    }
  }
}

@Composable
fun ChessboardView(
  position: ChessPosition,
  selectedSquare: BoardSquare?,
  legalDestinationSquares: Set<BoardSquare>,
  bestMoveArrow: ChessMove?,
  showBestMoveArrow: Boolean,
  onSquareTap: (BoardSquare) -> Unit,
  modifier: Modifier = Modifier,
  pieceSet: PieceSetOption = PieceSetOption.MERIDIAN,
  isBoardFlipped: Boolean = false,
  currentMoveQuality: MoveQuality? = null,
  engineHintMove: ChessMove? = null,
  showEngineHint: Boolean = false,
  arrows: List<BoardArrow> = emptyList(),
  tintedSquares: Map<BoardSquare, Color> = emptyMap(),
  onMoveDragCommitted: ((BoardSquare, BoardSquare) -> Unit)? = null,
) {
  val context = LocalContext.current
  val boardColors = LocalChessBoardColors.current
  val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
  val checkHighlightColor = Color(0xFFD94A4A).copy(alpha = 0.42f)
  val textMeasurer = rememberTextMeasurer()

  val customPieceBitmaps: Map<Pair<PieceType, PieceColor>, ImageBitmap> = remember(context, pieceSet) {
    val subfolder = pieceSet.assetSubfolder ?: PieceSetOption.MERIDIAN.assetSubfolder ?: "meridian"
    buildMap {
      for (type in PieceType.entries) {
        for (color in PieceColor.entries) {
          (ChessAssetCatalog.loadPieceBitmap(context, type, color, pieceSet)
            ?: ChessAssetCatalog.loadPieceBitmap(context, type, color, PieceSetOption.MERIDIAN)
            ?: ChessAssetCatalog.loadPieceBitmap(context, type, color, PieceSetOption.CBURNETT))?.let { bmp ->
            put(type to color, bmp)
          }
        }
      }
    }
  }

  val customBadgeBitmaps: Map<MoveQuality, ImageBitmap> = remember(context) {
    buildMap {
      for (q in MoveQuality.entries) {
        ChessAssetCatalog.loadBadgeBitmap(context, q)?.let { bmp ->
          put(q, bmp)
        }
      }
    }
  }

  var dragStartSquare by remember { mutableStateOf<BoardSquare?>(null) }
  var dragCurrentOffset by remember { mutableStateOf<Offset?>(null) }

  fun offsetToBoardSquare(offset: Offset, boardWidthPx: Float): BoardSquare? {
    val squareSize = boardWidthPx / 8f
    if (squareSize <= 0f) return null
    val col = (offset.x / squareSize).toInt().coerceIn(0, 7)
    val row = (offset.y / squareSize).toInt().coerceIn(0, 7)
    val file = if (isBoardFlipped) 7 - col else col
    val rank = if (isBoardFlipped) row else 7 - row
    return BoardSquare(file = file, rank = rank)
  }

  fun squareToTopLeft(square: BoardSquare, squareSize: Float): Offset {
    val col = if (isBoardFlipped) 7 - square.file else square.file
    val row = if (isBoardFlipped) square.rank else 7 - square.rank
    return Offset(col * squareSize, row * squareSize)
  }

  val kingInCheckSquare: BoardSquare? = remember(position) {
    if (position.isInCheck(position.sideToMove)) {
      position.pieces.entries.firstOrNull {
        it.value.color == position.sideToMove && it.value.type == PieceType.KING
      }?.key
    } else {
      null
    }
  }

  Box(
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .border(1.dp, outlineColor, RoundedCornerShape(6.dp))
      .background(boardColors.lightSquare)
      .semantics { contentDescription = "Chessboard" }
      .testTag("chessboard_container")
      .pointerInput(isBoardFlipped) {
        detectTapGestures { offset ->
          val sq = offsetToBoardSquare(offset, size.width.toFloat())
          if (sq != null) {
            onSquareTap(sq)
          }
        }
      }
      .pointerInput(isBoardFlipped, position) {
        detectDragGestures(
          onDragStart = { startOffset ->
            val sq = offsetToBoardSquare(startOffset, size.width.toFloat())
            val piece = sq?.let { position.pieceAt(it) }
            if (sq != null && piece != null && piece.color == position.sideToMove) {
              dragStartSquare = sq
              dragCurrentOffset = startOffset
              if (selectedSquare != sq) {
                onSquareTap(sq)
              }
            } else {
              dragStartSquare = null
              dragCurrentOffset = null
            }
          },
          onDrag = { change, _ ->
            if (dragStartSquare != null) {
              change.consume()
              dragCurrentOffset = change.position
            }
          },
          onDragEnd = {
            val from = dragStartSquare
            val endOffset = dragCurrentOffset
            dragStartSquare = null
            dragCurrentOffset = null
            if (from != null && endOffset != null) {
              val to = offsetToBoardSquare(endOffset, size.width.toFloat())
              if (to != null && to != from) {
                if (onMoveDragCommitted != null) {
                  onMoveDragCommitted(from, to)
                } else {
                  onSquareTap(to)
                }
              }
            }
          },
          onDragCancel = {
            dragStartSquare = null
            dragCurrentOffset = null
          },
        )
      },
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val squareSize = size.width / 8f
      val lastMove = position.lastMove

      for (row in 0..7) {
        val rank = if (isBoardFlipped) row else 7 - row
        for (col in 0..7) {
          val file = if (isBoardFlipped) 7 - col else col
          val isLightSquare = (file + rank) % 2 != 0
          val currentSquare = BoardSquare(file = file, rank = rank)
          val isHighlighted =
            selectedSquare == currentSquare ||
              (lastMove != null && (lastMove.from == currentSquare || lastMove.to == currentSquare))

          val squareColor = when {
            isHighlighted && isLightSquare -> boardColors.highlightLightSquare
            isHighlighted && !isLightSquare -> boardColors.highlightDarkSquare
            isLightSquare -> boardColors.lightSquare
            else -> boardColors.darkSquare
          }
          val topLeft = Offset(col * squareSize, row * squareSize)

          drawRect(
            color = squareColor,
            topLeft = topLeft,
            size = Size(squareSize, squareSize),
          )

          // Played move quality tint on from and to squares (Section 3)
          val moveQualityTint = if (lastMove != null && (lastMove.from == currentSquare || lastMove.to == currentSquare) && currentMoveQuality != null) {
            val qColor = when (currentMoveQuality) {
              MoveQuality.BRILLIANT -> QualityBrilliant
              MoveQuality.GREAT -> QualityGreat
              MoveQuality.BEST -> QualityBest
              MoveQuality.EXCELLENT -> QualityExcellent
              MoveQuality.GOOD -> QualityGood
              MoveQuality.BOOK -> QualityBook
              MoveQuality.INACCURACY -> QualityInaccuracy
              MoveQuality.MISTAKE -> QualityMistake
              MoveQuality.MISS -> QualityMiss
              MoveQuality.BLUNDER -> QualityBlunder
            }
            qColor.copy(alpha = 0.35f)
          } else {
            tintedSquares[currentSquare]
          }

          if (moveQualityTint != null) {
            drawRect(
              color = moveQualityTint,
              topLeft = topLeft,
              size = Size(squareSize, squareSize),
            )
          }

          // Show Hint tint (Section 4): highlight from and to squares of engine hint
          if (showEngineHint && engineHintMove != null &&
            (engineHintMove.from == currentSquare || engineHintMove.to == currentSquare)
          ) {
            drawRect(
              color = Color(0x554AA3DF),
              topLeft = topLeft,
              size = Size(squareSize, squareSize),
            )
          }

          if (kingInCheckSquare == currentSquare) {
            drawRect(
              color = checkHighlightColor,
              topLeft = topLeft,
              size = Size(squareSize, squareSize),
            )
          }

          if (col == 0) {
            val coordColor = if (isLightSquare) boardColors.darkSquare else boardColors.lightSquare
            drawCoordinateText(
              textMeasurer = textMeasurer,
              text = "${rank + 1}",
              color = coordColor,
              topLeft = Offset(topLeft.x + squareSize * 0.06f, topLeft.y + squareSize * 0.03f),
            )
          }

          if (row == 7) {
            val coordColor = if (isLightSquare) boardColors.darkSquare else boardColors.lightSquare
            val fileChar = "${('a' + file)}"
            drawCoordinateText(
              textMeasurer = textMeasurer,
              text = fileChar,
              color = coordColor,
              topLeft = Offset(
                topLeft.x + squareSize * 0.78f,
                topLeft.y + squareSize * 0.72f,
              ),
            )
          }

          val piece = position.pieces[currentSquare]
          if (piece != null && currentSquare != dragStartSquare) {
            drawChessPieceWithSet(
              piece = piece,
              squareTopLeft = topLeft,
              squareSize = squareSize,
              pieceSet = pieceSet,
              customBitmap = customPieceBitmaps[piece.type to piece.color],
            )
          }

          // Legal moves: matched pair of destination dots and capture rings tuned per square/theme
          if (currentSquare in legalDestinationSquares) {
            val center = Offset(
              topLeft.x + squareSize * 0.5f,
              topLeft.y + squareSize * 0.5f,
            )
            if (piece != null) {
              val ringColor = if (isLightSquare) boardColors.captureRingLightSquare else boardColors.captureRingDarkSquare
              val ringOutlineColor = if (isLightSquare) Color(0x30000000) else Color(0x40000000)
              val ringRadius = squareSize * 0.43f
              val ringStrokeWidth = squareSize * 0.095f

              drawCircle(
                color = ringColor,
                radius = ringRadius,
                center = center,
                style = Stroke(width = ringStrokeWidth),
              )
              drawCircle(
                color = ringOutlineColor,
                radius = ringRadius + ringStrokeWidth * 0.5f,
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
              )
              drawCircle(
                color = ringOutlineColor,
                radius = ringRadius - ringStrokeWidth * 0.5f,
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
              )
            } else {
              val dotColor = if (isLightSquare) boardColors.legalDotLightSquare else boardColors.legalDotDarkSquare
              val dotOutlineColor = if (isLightSquare) Color(0x38000000) else Color(0x48000000)
              val dotRadius = squareSize * 0.16f

              drawCircle(
                color = dotColor,
                radius = dotRadius,
                center = center,
              )
              drawCircle(
                color = dotOutlineColor,
                radius = dotRadius,
                center = center,
                style = Stroke(width = 1.1.dp.toPx()),
              )
            }
          }
        }
      }

      // Draw all arrows (blue/orange, no green)
      arrows.forEach { arrow ->
        drawMoveArrow(
          fromTopLeft = squareToTopLeft(arrow.from, squareSize),
          toTopLeft = squareToTopLeft(arrow.to, squareSize),
          squareSize = squareSize,
          color = arrow.color,
          isThin = arrow.isThin,
        )
      }

      if (showBestMoveArrow && bestMoveArrow != null) {
        drawMoveArrow(
          fromTopLeft = squareToTopLeft(bestMoveArrow.from, squareSize),
          toTopLeft = squareToTopLeft(bestMoveArrow.to, squareSize),
          squareSize = squareSize,
          color = ArrowBlue,
          isThin = false,
        )
      }

      if (showEngineHint && engineHintMove != null) {
        drawMoveArrow(
          fromTopLeft = squareToTopLeft(engineHintMove.from, squareSize),
          toTopLeft = squareToTopLeft(engineHintMove.to, squareSize),
          squareSize = squareSize,
          color = ArrowBlue,
          isThin = false,
        )
      }

      // Draw move quality badge on the destination square of the current move (Section 3: top-right corner, 40% square width, above piece)
      if (lastMove != null && currentMoveQuality != null) {
        val destTopLeft = squareToTopLeft(lastMove.to, squareSize)
        drawMoveQualityBoardBadge(
          quality = currentMoveQuality,
          squareTopLeft = destTopLeft,
          squareSize = squareSize,
          textMeasurer = textMeasurer,
          customBadgeBitmap = customBadgeBitmaps[currentMoveQuality],
        )
      }

      // Draw actively dragged piece on top of board
      val activeDragSquare = dragStartSquare
      val activeDragPos = dragCurrentOffset
      if (activeDragSquare != null && activeDragPos != null) {
        val draggedPiece = position.pieces[activeDragSquare]
        if (draggedPiece != null) {
          val dragTopLeft = Offset(
            x = activeDragPos.x - squareSize * 0.5f,
            y = activeDragPos.y - squareSize * 0.5f,
          )
          drawChessPieceWithSet(
            piece = draggedPiece,
            squareTopLeft = dragTopLeft,
            squareSize = squareSize * 1.06f,
            pieceSet = pieceSet,
            customBitmap = customPieceBitmaps[draggedPiece.type to draggedPiece.color],
          )
        }
      }
    }
  }
}

private fun DrawScope.drawMoveQualityBoardBadge(
  quality: MoveQuality,
  squareTopLeft: Offset,
  squareSize: Float,
  textMeasurer: TextMeasurer,
  customBadgeBitmap: ImageBitmap?,
) {
  val badgeRadius = (squareSize * 0.20f).coerceAtLeast(8f)
  val badgeCenter = Offset(
    x = squareTopLeft.x + squareSize - badgeRadius * 0.95f,
    y = squareTopLeft.y + badgeRadius * 0.95f,
  )

  if (customBadgeBitmap != null) {
    val diameter = (badgeRadius * 2f).roundToInt().coerceAtLeast(16)
    drawImage(
      image = customBadgeBitmap,
      dstOffset = IntOffset(
        (badgeCenter.x - badgeRadius).roundToInt(),
        (badgeCenter.y - badgeRadius).roundToInt(),
      ),
      dstSize = IntSize(diameter, diameter),
    )
    return
  }

  val badgeColor = when (quality) {
    MoveQuality.BRILLIANT -> QualityBrilliant
    MoveQuality.GREAT -> QualityGreat
    MoveQuality.BEST -> QualityBest
    MoveQuality.EXCELLENT -> QualityExcellent
    MoveQuality.GOOD -> QualityGood
    MoveQuality.BOOK -> QualityBook
    MoveQuality.INACCURACY -> QualityInaccuracy
    MoveQuality.MISTAKE -> QualityMistake
    MoveQuality.MISS -> QualityMiss
    MoveQuality.BLUNDER -> QualityBlunder
  }

  drawCircle(
    color = Color.White,
    radius = badgeRadius * 1.08f,
    center = badgeCenter,
  )
  drawCircle(
    color = badgeColor,
    radius = badgeRadius,
    center = badgeCenter,
  )

  val symbolLayout = textMeasurer.measure(
    text = quality.badgeSymbol,
    style = TextStyle(
      fontFamily = MonoFontFamily,
      fontWeight = FontWeight.Bold,
      fontSize = 8.sp,
      color = Color.White,
    ),
  )
  drawText(
    textLayoutResult = symbolLayout,
    topLeft = Offset(
      x = badgeCenter.x - symbolLayout.size.width / 2f,
      y = badgeCenter.y - symbolLayout.size.height / 2f,
    ),
  )
}

private fun DrawScope.drawMoveArrow(
  fromTopLeft: Offset,
  toTopLeft: Offset,
  squareSize: Float,
  color: Color,
  isThin: Boolean = false,
) {
  val start = Offset(
    x = fromTopLeft.x + squareSize * 0.5f,
    y = fromTopLeft.y + squareSize * 0.5f,
  )
  val end = Offset(
    x = toTopLeft.x + squareSize * 0.5f,
    y = toTopLeft.y + squareSize * 0.5f,
  )
  val angle = atan2(end.y - start.y, end.x - start.x)
  val headLength = if (isThin) squareSize * 0.28f else squareSize * 0.36f
  val shaftEnd = Offset(
    x = end.x - cos(angle) * (headLength * 0.6f),
    y = end.y - sin(angle) * (headLength * 0.6f),
  )

  drawLine(
    color = color,
    start = start,
    end = shaftEnd,
    strokeWidth = if (isThin) squareSize * 0.08f else squareSize * 0.15f,
    cap = StrokeCap.Round,
  )

  val wingAngle = 0.55f
  val headPath = Path().apply {
    moveTo(end.x, end.y)
    lineTo(
      end.x - headLength * cos(angle - wingAngle),
      end.y - headLength * sin(angle - wingAngle),
    )
    lineTo(
      end.x - headLength * cos(angle + wingAngle),
      end.y - headLength * sin(angle + wingAngle),
    )
    close()
  }
  drawPath(headPath, color = color)
}


private fun DrawScope.drawCoordinateText(
  textMeasurer: TextMeasurer,
  text: String,
  color: Color,
  topLeft: Offset,
) {
  val layoutResult = textMeasurer.measure(
    text = text,
    style = TextStyle(
      fontFamily = MonoFontFamily,
      fontWeight = FontWeight.SemiBold,
      fontSize = 9.sp,
      color = color,
    ),
  )
  drawText(
    textLayoutResult = layoutResult,
    topLeft = topLeft,
  )
}

private fun DrawScope.drawChessPieceWithSet(
  piece: ChessPiece,
  squareTopLeft: Offset,
  squareSize: Float,
  pieceSet: PieceSetOption,
  customBitmap: ImageBitmap?,
) {
  if (customBitmap != null) {
    val pad = (squareSize * 0.08f).roundToInt()
    val dstSize = (squareSize - pad * 2).roundToInt().coerceAtLeast(12)
    drawImage(
      image = customBitmap,
      dstOffset = IntOffset(
        squareTopLeft.x.roundToInt() + pad,
        squareTopLeft.y.roundToInt() + pad,
      ),
      dstSize = IntSize(dstSize, dstSize),
    )
    return
  }

  val isStaunton = false
  val fillColor = if (piece.color == PieceColor.WHITE) {
    if (isStaunton) Color(0xFFFAF3E6) else Color(0xFFFDFBF7)
  } else {
    if (isStaunton) Color(0xFF1E2229) else Color(0xFF242B33)
  }
  val strokeColor = if (piece.color == PieceColor.WHITE) {
    Color(0xFF242B33)
  } else {
    if (isStaunton) Color(0xFFD9CBB5) else Color(0xFFE5E0D5)
  }
  val strokeWidth = (squareSize * if (isStaunton) 0.048f else 0.042f).coerceAtLeast(1.5f)

  val cx = squareTopLeft.x + squareSize * 0.5f
  val cy = squareTopLeft.y + squareSize * 0.5f

  val baseWidth = squareSize * if (isStaunton) 0.60f else 0.54f
  val baseHeight = squareSize * 0.09f
  val baseTop = squareTopLeft.y + squareSize * 0.76f
  drawRoundRect(
    color = fillColor,
    topLeft = Offset(cx - baseWidth / 2f, baseTop),
    size = Size(baseWidth, baseHeight),
    cornerRadius = CornerRadius(baseHeight / 2f, baseHeight / 2f),
  )
  drawRoundRect(
    color = strokeColor,
    topLeft = Offset(cx - baseWidth / 2f, baseTop),
    size = Size(baseWidth, baseHeight),
    cornerRadius = CornerRadius(baseHeight / 2f, baseHeight / 2f),
    style = Stroke(width = strokeWidth),
  )

  if (isStaunton) {
    // Secondary collar pedestal for Classic Tournament style
    val collarWidth = baseWidth * 0.78f
    val collarHeight = squareSize * 0.05f
    val collarTop = baseTop - collarHeight * 0.85f
    drawRoundRect(
      color = fillColor,
      topLeft = Offset(cx - collarWidth / 2f, collarTop),
      size = Size(collarWidth, collarHeight),
      cornerRadius = CornerRadius(collarHeight / 2f, collarHeight / 2f),
    )
    drawRoundRect(
      color = strokeColor,
      topLeft = Offset(cx - collarWidth / 2f, collarTop),
      size = Size(collarWidth, collarHeight),
      cornerRadius = CornerRadius(collarHeight / 2f, collarHeight / 2f),
      style = Stroke(width = strokeWidth * 0.85f),
    )
  }

  when (piece.type) {
    PieceType.PAWN -> {
      val bodyPath = Path().apply {
        moveTo(cx - squareSize * 0.18f, baseTop)
        quadraticTo(cx - squareSize * 0.12f, cy + squareSize * 0.04f, cx - squareSize * 0.08f, cy - squareSize * 0.05f)
        lineTo(cx + squareSize * 0.08f, cy - squareSize * 0.05f)
        quadraticTo(cx + squareSize * 0.12f, cy + squareSize * 0.04f, cx + squareSize * 0.18f, baseTop)
        close()
      }
      drawPath(bodyPath, color = fillColor)
      drawPath(bodyPath, color = strokeColor, style = Stroke(width = strokeWidth))

      val headRadius = squareSize * 0.13f
      val headCenter = Offset(cx, cy - squareSize * 0.16f)
      drawCircle(color = fillColor, radius = headRadius, center = headCenter)
      drawCircle(color = strokeColor, radius = headRadius, center = headCenter, style = Stroke(width = strokeWidth))
    }

    PieceType.ROOK -> {
      val towerTop = squareTopLeft.y + squareSize * 0.26f
      val towerPath = Path().apply {
        moveTo(cx - squareSize * 0.19f, baseTop)
        lineTo(cx - squareSize * 0.16f, towerTop + squareSize * 0.12f)
        lineTo(cx - squareSize * 0.21f, towerTop + squareSize * 0.12f)
        lineTo(cx - squareSize * 0.21f, towerTop)
        lineTo(cx - squareSize * 0.11f, towerTop)
        lineTo(cx - squareSize * 0.11f, towerTop + squareSize * 0.06f)
        lineTo(cx - squareSize * 0.05f, towerTop + squareSize * 0.06f)
        lineTo(cx - squareSize * 0.05f, towerTop)
        lineTo(cx + squareSize * 0.05f, towerTop)
        lineTo(cx + squareSize * 0.05f, towerTop + squareSize * 0.06f)
        lineTo(cx + squareSize * 0.11f, towerTop + squareSize * 0.06f)
        lineTo(cx + squareSize * 0.11f, towerTop)
        lineTo(cx + squareSize * 0.21f, towerTop)
        lineTo(cx + squareSize * 0.21f, towerTop + squareSize * 0.12f)
        lineTo(cx + squareSize * 0.16f, towerTop + squareSize * 0.12f)
        lineTo(cx + squareSize * 0.19f, baseTop)
        close()
      }
      drawPath(towerPath, color = fillColor)
      drawPath(towerPath, color = strokeColor, style = Stroke(width = strokeWidth))
    }

    PieceType.KNIGHT -> {
      val knightPath = Path().apply {
        moveTo(cx - squareSize * 0.20f, baseTop)
        lineTo(cx - squareSize * 0.12f, cy + squareSize * 0.02f)
        lineTo(cx - squareSize * 0.23f, cy - squareSize * 0.04f)
        lineTo(cx - squareSize * 0.16f, cy - squareSize * 0.20f)
        lineTo(cx - squareSize * 0.04f, cy - squareSize * 0.28f)
        lineTo(cx + squareSize * 0.02f, cy - squareSize * 0.34f)
        lineTo(cx + squareSize * 0.08f, cy - squareSize * 0.25f)
        quadraticTo(cx + squareSize * 0.24f, cy - squareSize * 0.12f, cx + squareSize * 0.18f, baseTop)
        close()
      }
      drawPath(knightPath, color = fillColor)
      drawPath(knightPath, color = strokeColor, style = Stroke(width = strokeWidth))
    }

    PieceType.BISHOP -> {
      val mitrePath = Path().apply {
        moveTo(cx - squareSize * 0.19f, baseTop)
        quadraticTo(cx - squareSize * 0.22f, cy - squareSize * 0.08f, cx, cy - squareSize * 0.27f)
        quadraticTo(cx + squareSize * 0.22f, cy - squareSize * 0.08f, cx + squareSize * 0.19f, baseTop)
        close()
      }
      drawPath(mitrePath, color = fillColor)
      drawPath(mitrePath, color = strokeColor, style = Stroke(width = strokeWidth))
      drawCircle(
        color = fillColor,
        radius = squareSize * 0.045f,
        center = Offset(cx, cy - squareSize * 0.32f),
      )
      drawCircle(
        color = strokeColor,
        radius = squareSize * 0.045f,
        center = Offset(cx, cy - squareSize * 0.32f),
        style = Stroke(width = strokeWidth),
      )
    }

    PieceType.QUEEN -> {
      val crownPath = Path().apply {
        moveTo(cx - squareSize * 0.20f, baseTop)
        lineTo(cx - squareSize * 0.25f, cy - squareSize * 0.20f)
        lineTo(cx - squareSize * 0.10f, cy - squareSize * 0.04f)
        lineTo(cx, cy - squareSize * 0.26f)
        lineTo(cx + squareSize * 0.10f, cy - squareSize * 0.04f)
        lineTo(cx + squareSize * 0.25f, cy - squareSize * 0.20f)
        lineTo(cx + squareSize * 0.20f, baseTop)
        close()
      }
      drawPath(crownPath, color = fillColor)
      drawPath(crownPath, color = strokeColor, style = Stroke(width = strokeWidth))
    }

    PieceType.KING -> {
      val kingPath = Path().apply {
        moveTo(cx - squareSize * 0.20f, baseTop)
        lineTo(cx - squareSize * 0.22f, cy - squareSize * 0.12f)
        quadraticTo(cx, cy - squareSize * 0.24f, cx + squareSize * 0.22f, cy - squareSize * 0.12f)
        lineTo(cx + squareSize * 0.20f, baseTop)
        close()
      }
      drawPath(kingPath, color = fillColor)
      drawPath(kingPath, color = strokeColor, style = Stroke(width = strokeWidth))

      val crossCenterY = cy - squareSize * 0.29f
      drawLine(
        color = strokeColor,
        start = Offset(cx, crossCenterY - squareSize * 0.07f),
        end = Offset(cx, crossCenterY + squareSize * 0.07f),
        strokeWidth = strokeWidth * 1.2f,
      )
      drawLine(
        color = strokeColor,
        start = Offset(cx - squareSize * 0.06f, crossCenterY - squareSize * 0.02f),
        end = Offset(cx + squareSize * 0.06f, crossCenterY - squareSize * 0.02f),
        strokeWidth = strokeWidth * 1.2f,
      )
    }
  }
}
