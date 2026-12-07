package com.example.expensetracker

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser
import kotlin.math.min

/**
 * Renders 24x24 Lucide SVG body snippets (<path>, <circle>, <rect>, <line>, <polyline>, <polygon>)
 * directly onto Canvas using Android's built-in PathParser with 2dp-style rounded strokes.
 */
class LucideVectorDrawable(
    svgBody: String,
    initialColor: Int
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = initialColor
    }

    private val paths: List<Path> = parseSvgBody(svgBody)

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0 || paths.isEmpty()) return

        val scale = min(b.width() / 24f, b.height() / 24f)
        val dx = b.left + (b.width() - 24f * scale) / 2f
        val dy = b.top + (b.height() - 24f * scale) / 2f

        val save = canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)
        for (p in paths) {
            canvas.drawPath(p, paint)
        }
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    override fun setTint(tintColor: Int) {
        paint.color = tintColor
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = 48
    override fun getIntrinsicHeight(): Int = 48

    companion object {
        private val TAG_REGEX = Regex("<(path|circle|rect|line|polyline|polygon)\\b([^>]*)/?>")
        private val ATTR_REGEX = Regex("([a-zA-Z0-9_-]+)\\s*=\\s*\"([^\"]*)\"")

        fun parseSvgBody(svgBody: String): List<Path> {
            val result = ArrayList<Path>()
            for (tagMatch in TAG_REGEX.findAll(svgBody)) {
                val tag = tagMatch.groupValues[1]
                val attrText = tagMatch.groupValues[2]
                val attrs = HashMap<String, String>()
                for (a in ATTR_REGEX.findAll(attrText)) {
                    attrs[a.groupValues[1]] = a.groupValues[2]
                }
                try {
                    when (tag) {
                        "path" -> {
                            val d = attrs["d"]
                            if (!d.isNullOrBlank()) {
                                PathParser.createPathFromPathData(d)?.let { result.add(it) }
                            }
                        }
                        "circle" -> {
                            val cx = attrs["cx"]?.toFloatOrNull() ?: 0f
                            val cy = attrs["cy"]?.toFloatOrNull() ?: 0f
                            val r = attrs["r"]?.toFloatOrNull() ?: 0f
                            if (r > 0f) {
                                result.add(Path().apply { addCircle(cx, cy, r, Path.Direction.CW) })
                            }
                        }
                        "rect" -> {
                            val x = attrs["x"]?.toFloatOrNull() ?: 0f
                            val y = attrs["y"]?.toFloatOrNull() ?: 0f
                            val w = attrs["width"]?.toFloatOrNull() ?: 0f
                            val h = attrs["height"]?.toFloatOrNull() ?: 0f
                            val rx = attrs["rx"]?.toFloatOrNull() ?: 0f
                            val ry = attrs["ry"]?.toFloatOrNull() ?: rx
                            if (w > 0f && h > 0f) {
                                result.add(Path().apply {
                                    addRoundRect(RectF(x, y, x + w, y + h), rx, ry, Path.Direction.CW)
                                })
                            }
                        }
                        "line" -> {
                            val x1 = attrs["x1"]?.toFloatOrNull() ?: 0f
                            val y1 = attrs["y1"]?.toFloatOrNull() ?: 0f
                            val x2 = attrs["x2"]?.toFloatOrNull() ?: 0f
                            val y2 = attrs["y2"]?.toFloatOrNull() ?: 0f
                            result.add(Path().apply {
                                moveTo(x1, y1)
                                lineTo(x2, y2)
                            })
                        }
                        "polyline", "polygon" -> {
                            val pts = attrs["points"]?.trim()
                                ?.split(Regex("[\\s,]+"))
                                ?.mapNotNull { it.toFloatOrNull() }
                            if (pts != null && pts.size >= 4) {
                                result.add(Path().apply {
                                    moveTo(pts[0], pts[1])
                                    var i = 2
                                    while (i + 1 < pts.size) {
                                        lineTo(pts[i], pts[i + 1])
                                        i += 2
                                    }
                                    if (tag == "polygon") close()
                                })
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
            return result
        }
    }
}
