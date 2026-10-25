package com.example.domain.assets

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.PathParser
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders bundled SVG assets (`assets/pieces/<set>/<piece>.svg` and `assets/badges/<badge>.svg`) directly to
 * high-DPI Android [ImageBitmap] instances using [PathParser] and [Canvas].
 *
 * Supports:
 * - `<svg viewBox="...">` scaling
 * - `<defs>` and `<linearGradient>` with `xlink:href` inheritance and `gradientTransform`
 * - `<g>` nested groups with inherited styles and `transform` (`matrix`, `translate`, `scale`)
 * - `<path>`, `<circle>`, `<ellipse>`, `<rect>` with `fill-rule="evenodd"`, `paint-order`, and opacity
 */
object SvgAssetRenderer {

  private data class GradientStop(
    val offset: Float,
    val color: Int,
  )

  private data class SvgLinearGradientDef(
    val id: String,
    val hrefId: String?,
    val x1: Float?,
    val y1: Float?,
    val x2: Float?,
    val y2: Float?,
    val gradientTransform: Matrix?,
    val stops: List<GradientStop>,
  )

  private data class StyleContext(
    val fill: String = "#000000",
    val stroke: String = "none",
    val strokeWidth: Float = 1f,
    val strokeCap: Paint.Cap = Paint.Cap.BUTT,
    val strokeJoin: Paint.Join = Paint.Join.MITER,
    val fillRule: Path.FillType = Path.FillType.WINDING,
    val opacity: Float = 1f,
    val fillOpacity: Float = 1f,
    val strokeOpacity: Float = 1f,
    val strokeFirst: Boolean = false,
  )

  fun renderSvgToImageBitmap(
    inputStream: InputStream,
    targetSizePx: Int = 192,
  ): ImageBitmap? = runCatching {
    val factory = DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = false
      isValidating = false
    }
    val doc = factory.newDocumentBuilder().parse(inputStream)
    val svgRoot = doc.documentElement ?: return null

    val viewBoxRect = parseViewBox(svgRoot)
    val bitmap = Bitmap.createBitmap(targetSizePx, targetSizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    val scaleX = targetSizePx / viewBoxRect.width()
    val scaleY = targetSizePx / viewBoxRect.height()
    val scale = min(scaleX, scaleY)
    val offsetX = (targetSizePx - viewBoxRect.width() * scale) / 2f - viewBoxRect.left * scale
    val offsetY = (targetSizePx - viewBoxRect.height() * scale) / 2f - viewBoxRect.top * scale

    canvas.translate(offsetX, offsetY)
    canvas.scale(scale, scale)

    val gradients = mutableMapOf<String, SvgLinearGradientDef>()
    collectGradients(svgRoot, gradients)

    val classStyles = mutableMapOf<String, Map<String, String>>()
    collectClassStyles(svgRoot, classStyles)

    val rootStyle = resolveStyle(svgRoot, StyleContext(), classStyles)
    renderChildNodes(svgRoot, canvas, rootStyle, gradients, classStyles)

    bitmap.asImageBitmap()
  }.getOrNull()

  private fun parseViewBox(svgRoot: Element): RectF {
    val vb = svgRoot.getAttribute("viewBox").trim()
    if (vb.isNotEmpty()) {
      val parts = vb.split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
      if (parts.size == 4 && parts[2] > 0f && parts[3] > 0f) {
        return RectF(parts[0], parts[1], parts[0] + parts[2], parts[1] + parts[3])
      }
    }
    val w = svgRoot.getAttribute("width").filter { it.isDigit() || it == '.' }.toFloatOrNull() ?: 45f
    val h = svgRoot.getAttribute("height").filter { it.isDigit() || it == '.' }.toFloatOrNull() ?: 45f
    return RectF(0f, 0f, w.coerceAtLeast(1f), h.coerceAtLeast(1f))
  }

  private fun collectGradients(node: Element, out: MutableMap<String, SvgLinearGradientDef>) {
    val children = node.childNodes
    for (i in 0 until children.length) {
      val child = children.item(i)
      if (child.nodeType == Node.ELEMENT_NODE) {
        val el = child as Element
        val tag = el.tagName.substringAfterLast(':')
        if (tag.equals("linearGradient", ignoreCase = true)) {
          val id = el.getAttribute("id")
          if (id.isNotEmpty()) {
            val href = el.getAttribute("xlink:href").ifEmpty { el.getAttribute("href") }
              .removePrefix("#")
              .takeIf { it.isNotEmpty() }
            val stops = mutableListOf<GradientStop>()
            val stopNodes = el.childNodes
            for (j in 0 until stopNodes.length) {
              val sn = stopNodes.item(j)
              if (sn.nodeType == Node.ELEMENT_NODE &&
                (sn as Element).tagName.substringAfterLast(':').equals("stop", ignoreCase = true)
              ) {
                val offsetRaw = sn.getAttribute("offset").trim()
                val offset = if (offsetRaw.endsWith("%")) {
                  (offsetRaw.removeSuffix("%").toFloatOrNull() ?: 0f) / 100f
                } else {
                  offsetRaw.toFloatOrNull() ?: 0f
                }
                val styleMap = parseInlineStyle(sn.getAttribute("style"))
                val stopColorStr = styleMap["stop-color"]
                  ?: sn.getAttribute("stop-color").takeIf { it.isNotEmpty() }
                  ?: "#000000"
                val stopOpacityStr = styleMap["stop-opacity"]
                  ?: sn.getAttribute("stop-opacity").takeIf { it.isNotEmpty() }
                  ?: "1"
                val baseColor = parseSvgColor(stopColorStr) ?: Color.BLACK
                val stopAlpha = ((stopOpacityStr.toFloatOrNull() ?: 1f).coerceIn(0f, 1f) * 255f).roundToInt()
                val combinedColor = Color.argb(
                  stopAlpha,
                  Color.red(baseColor),
                  Color.green(baseColor),
                  Color.blue(baseColor),
                )
                stops.add(GradientStop(offset.coerceIn(0f, 1f), combinedColor))
              }
            }
            out[id] = SvgLinearGradientDef(
              id = id,
              hrefId = href,
              x1 = el.getAttribute("x1").toFloatOrNull(),
              y1 = el.getAttribute("y1").toFloatOrNull(),
              x2 = el.getAttribute("x2").toFloatOrNull(),
              y2 = el.getAttribute("y2").toFloatOrNull(),
              gradientTransform = parseSvgTransform(el.getAttribute("gradientTransform")),
              stops = stops,
            )
          }
        } else {
          collectGradients(el, out)
        }
      }
    }
  }

  private fun collectClassStyles(node: Element, out: MutableMap<String, Map<String, String>>) {
    val children = node.childNodes
    for (i in 0 until children.length) {
      val child = children.item(i)
      if (child.nodeType == Node.ELEMENT_NODE) {
        val el = child as Element
        val tag = el.tagName.substringAfterLast(':')
        if (tag.equals("style", ignoreCase = true)) {
          val text = el.textContent ?: ""
          val ruleRegex = Regex("\\.([a-zA-Z0-9_-]+)\\s*\\{([^}]+)\\}")
          for (match in ruleRegex.findAll(text)) {
            val className = match.groupValues[1].trim()
            val ruleBody = match.groupValues[2].trim()
            out[className] = parseInlineStyle(ruleBody)
          }
        } else {
          collectClassStyles(el, out)
        }
      }
    }
  }

  private fun renderChildNodes(
    parent: Element,
    canvas: Canvas,
    parentStyle: StyleContext,
    gradients: Map<String, SvgLinearGradientDef>,
    classStyles: Map<String, Map<String, String>> = emptyMap(),
  ) {
    val children = parent.childNodes
    for (i in 0 until children.length) {
      val node = children.item(i)
      if (node.nodeType != Node.ELEMENT_NODE) continue
      val el = node as Element
      val tag = el.tagName.substringAfterLast(':')
      if (tag.equals("defs", ignoreCase = true) || tag.equals("linearGradient", ignoreCase = true) || tag.equals("style", ignoreCase = true)) {
        continue
      }

      val style = resolveStyle(el, parentStyle, classStyles)
      val transformMatrix = parseSvgTransform(el.getAttribute("transform"))

      if (transformMatrix != null) {
        canvas.save()
        canvas.concat(transformMatrix)
      }

      when (tag.lowercase()) {
        "g", "svg" -> renderChildNodes(el, canvas, style, gradients, classStyles)
        "path" -> {
          val d = el.getAttribute("d")
          if (d.isNotEmpty()) {
            val path = runCatching { PathParser.createPathFromPathData(d) }.getOrNull()
            if (path != null) {
              path.fillType = style.fillRule
              drawPathWithStyle(canvas, path, style, gradients)
            }
          }
        }
        "circle" -> {
          val cx = el.getAttribute("cx").toFloatOrNull() ?: 0f
          val cy = el.getAttribute("cy").toFloatOrNull() ?: 0f
          val r = el.getAttribute("r").toFloatOrNull() ?: 0f
          if (r > 0f) {
            val path = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
            drawPathWithStyle(canvas, path, style, gradients)
          }
        }
        "ellipse" -> {
          val cx = el.getAttribute("cx").toFloatOrNull() ?: 0f
          val cy = el.getAttribute("cy").toFloatOrNull() ?: 0f
          val rx = el.getAttribute("rx").toFloatOrNull() ?: 0f
          val ry = el.getAttribute("ry").toFloatOrNull() ?: 0f
          if (rx > 0f && ry > 0f) {
            val path = Path().apply {
              addOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW)
            }
            drawPathWithStyle(canvas, path, style, gradients)
          }
        }
        "rect" -> {
          val x = el.getAttribute("x").toFloatOrNull() ?: 0f
          val y = el.getAttribute("y").toFloatOrNull() ?: 0f
          val w = el.getAttribute("width").toFloatOrNull() ?: 0f
          val h = el.getAttribute("height").toFloatOrNull() ?: 0f
          if (w > 0f && h > 0f) {
            val path = Path().apply {
              addRect(RectF(x, y, x + w, y + h), Path.Direction.CW)
            }
            drawPathWithStyle(canvas, path, style, gradients)
          }
        }
      }

      if (transformMatrix != null) {
        canvas.restore()
      }
    }
  }

  private fun drawPathWithStyle(
    canvas: Canvas,
    path: Path,
    style: StyleContext,
    gradients: Map<String, SvgLinearGradientDef>,
  ) {
    fun doFill() {
      if (style.fill.equals("none", ignoreCase = true)) return
      val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.FILL
      }
      val totalAlpha = (style.opacity * style.fillOpacity).coerceIn(0f, 1f)
      if (style.fill.startsWith("url(#")) {
        val gradId = style.fill.substringAfter("url(#").substringBefore(")")
        val shader = buildGradientShader(gradId, gradients)
        if (shader != null) {
          paint.shader = shader
          paint.alpha = (totalAlpha * 255f).roundToInt()
          canvas.drawPath(path, paint)
        }
      } else {
        val color = parseSvgColor(style.fill)
        if (color != null) {
          paint.color = color
          paint.alpha = ((Color.alpha(color) / 255f) * totalAlpha * 255f).roundToInt()
          canvas.drawPath(path, paint)
        }
      }
    }

    fun doStroke() {
      if (style.stroke.equals("none", ignoreCase = true) || style.strokeWidth <= 0f) return
      val color = parseSvgColor(style.stroke) ?: return
      val totalAlpha = (style.opacity * style.strokeOpacity).coerceIn(0f, 1f)
      val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.style = Paint.Style.STROKE
        this.color = color
        this.alpha = ((Color.alpha(color) / 255f) * totalAlpha * 255f).roundToInt()
        this.strokeWidth = style.strokeWidth
        this.strokeCap = style.strokeCap
        this.strokeJoin = style.strokeJoin
      }
      canvas.drawPath(path, paint)
    }

    if (style.strokeFirst) {
      doStroke()
      doFill()
    } else {
      doFill()
      doStroke()
    }
  }

  private fun buildGradientShader(
    id: String,
    gradients: Map<String, SvgLinearGradientDef>,
  ): Shader? {
    val def = gradients[id] ?: return null
    val parent = def.hrefId?.let { gradients[it] }
    val stops = def.stops.ifEmpty { parent?.stops ?: emptyList() }
    if (stops.size < 2) return null

    val x1 = def.x1 ?: parent?.x1 ?: 0f
    val y1 = def.y1 ?: parent?.y1 ?: 0f
    val x2 = def.x2 ?: parent?.x2 ?: 50f
    val y2 = def.y2 ?: parent?.y2 ?: 50f

    val colors = stops.map { it.color }.toIntArray()
    val positions = stops.map { it.offset }.toFloatArray()
    val shader = LinearGradient(x1, y1, x2, y2, colors, positions, Shader.TileMode.CLAMP)
    val matrix = def.gradientTransform ?: parent?.gradientTransform
    if (matrix != null) {
      shader.setLocalMatrix(matrix)
    }
    return shader
  }

  private fun resolveStyle(
    el: Element,
    parent: StyleContext,
    classStyles: Map<String, Map<String, String>> = emptyMap(),
  ): StyleContext {
    val inlineMap = parseInlineStyle(el.getAttribute("style"))
    val classAttr = el.getAttribute("class").trim()
    val classMap = if (classAttr.isNotEmpty()) {
      val combined = mutableMapOf<String, String>()
      for (cls in classAttr.split(Regex("\\s+"))) {
        classStyles[cls]?.let { combined.putAll(it) }
      }
      combined
    } else {
      emptyMap()
    }

    fun attrOrInline(name: String): String? =
      inlineMap[name] ?: classMap[name] ?: el.getAttribute(name).takeIf { it.isNotEmpty() }

    val fill = attrOrInline("fill") ?: parent.fill
    val stroke = attrOrInline("stroke") ?: parent.stroke
    val strokeWidth = attrOrInline("stroke-width")?.toFloatOrNull() ?: parent.strokeWidth
    val strokeCap = when (attrOrInline("stroke-linecap")?.lowercase()) {
      "round" -> Paint.Cap.ROUND
      "square" -> Paint.Cap.SQUARE
      "butt" -> Paint.Cap.BUTT
      else -> parent.strokeCap
    }
    val strokeJoin = when (attrOrInline("stroke-linejoin")?.lowercase()) {
      "round" -> Paint.Join.ROUND
      "bevel" -> Paint.Join.BEVEL
      "miter" -> Paint.Join.MITER
      else -> parent.strokeJoin
    }
    val fillRule = when ((attrOrInline("fill-rule") ?: attrOrInline("clip-rule"))?.lowercase()) {
      "evenodd" -> Path.FillType.EVEN_ODD
      "nonzero" -> Path.FillType.WINDING
      else -> parent.fillRule
    }
    val nodeOpacity = attrOrInline("opacity")?.toFloatOrNull() ?: 1f
    val fillOpacity = attrOrInline("fill-opacity")?.toFloatOrNull() ?: parent.fillOpacity
    val strokeOpacity = attrOrInline("stroke-opacity")?.toFloatOrNull() ?: parent.strokeOpacity
    val paintOrder = attrOrInline("paint-order")?.lowercase()
    val strokeFirst = if (paintOrder != null) {
      val sIdx = paintOrder.indexOf("stroke")
      val fIdx = paintOrder.indexOf("fill")
      sIdx >= 0 && (fIdx < 0 || sIdx < fIdx)
    } else {
      parent.strokeFirst
    }

    return StyleContext(
      fill = fill,
      stroke = stroke,
      strokeWidth = strokeWidth,
      strokeCap = strokeCap,
      strokeJoin = strokeJoin,
      fillRule = fillRule,
      opacity = (parent.opacity * nodeOpacity).coerceIn(0f, 1f),
      fillOpacity = fillOpacity.coerceIn(0f, 1f),
      strokeOpacity = strokeOpacity.coerceIn(0f, 1f),
      strokeFirst = strokeFirst,
    )
  }

  private fun parseInlineStyle(styleAttr: String): Map<String, String> {
    if (styleAttr.isBlank()) return emptyMap()
    val result = mutableMapOf<String, String>()
    for (part in styleAttr.split(';')) {
      val kv = part.split(':', limit = 2)
      if (kv.size == 2) {
        result[kv[0].trim().lowercase()] = kv[1].trim()
      }
    }
    return result
  }

  private fun parseSvgColor(raw: String): Int? {
    val s = raw.trim()
    if (s.isEmpty() || s.equals("none", ignoreCase = true)) return null
    if (s.startsWith("#")) {
      val hex = s.substring(1)
      return when (hex.length) {
        3 -> {
          val r = hex[0].toString().repeat(2).toIntOrNull(16) ?: return null
          val g = hex[1].toString().repeat(2).toIntOrNull(16) ?: return null
          val b = hex[2].toString().repeat(2).toIntOrNull(16) ?: return null
          Color.rgb(r, g, b)
        }
        6 -> {
          val rgb = hex.toIntOrNull(16) ?: return null
          Color.rgb((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)
        }
        8 -> {
          val rgba = hex.toLongOrNull(16) ?: return null
          Color.argb(
            (rgba and 0xFF).toInt(),
            ((rgba shr 24) and 0xFF).toInt(),
            ((rgba shr 16) and 0xFF).toInt(),
            ((rgba shr 8) and 0xFF).toInt(),
          )
        }
        else -> null
      }
    }
    return when (s.lowercase()) {
      "black" -> Color.BLACK
      "white" -> Color.WHITE
      "red" -> Color.RED
      "green" -> Color.GREEN
      "blue" -> Color.BLUE
      else -> runCatching { Color.parseColor(s) }.getOrNull()
    }
  }

  private fun parseSvgTransform(raw: String): Matrix? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val matrix = Matrix()
    val regex = Regex("(matrix|translate|scale)\\s*\\(([^)]+)\\)")
    var matchedAny = false
    for (match in regex.findAll(trimmed)) {
      val type = match.groupValues[1].lowercase()
      val args = match.groupValues[2].trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
      when (type) {
        "matrix" -> if (args.size == 6) {
          val m = Matrix()
          m.setValues(
            floatArrayOf(
              args[0], args[2], args[4],
              args[1], args[3], args[5],
              0f, 0f, 1f,
            )
          )
          matrix.preConcat(m)
          matchedAny = true
        }
        "translate" -> if (args.isNotEmpty()) {
          val tx = args[0]
          val ty = if (args.size >= 2) args[1] else 0f
          matrix.preTranslate(tx, ty)
          matchedAny = true
        }
        "scale" -> if (args.isNotEmpty()) {
          val sx = args[0]
          val sy = if (args.size >= 2) args[1] else sx
          matrix.preScale(sx, sy)
          matchedAny = true
        }
      }
    }
    return if (matchedAny) matrix else null
  }
}
