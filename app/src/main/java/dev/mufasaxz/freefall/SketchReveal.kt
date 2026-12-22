package dev.mufasaxz.freefall

import android.graphics.*
import androidx.core.graphics.ColorUtils
import dev.mufasaxz.freefall.control.BluInk.Stroke
import kotlin.math.*

/** Final artwork and its contour plate. Coordinates are shared by playback and PNG export. */
internal class SketchLayers(val ink: Bitmap, val color: Bitmap, val complexity: Int) {
    val width = ink.width
    val height = ink.height
    val focusX = width * .5f
    val focusY = height * .34f

    // Only sample the fine marks. Each particle has a fixed origin and arrival time on the wave.
    val points: FloatArray
    val near: Float
    val far: Float

    init {
        val row = IntArray(width)
        val samples = FloatArray(3 * 2400)
        var count = 0
        var seed = 9731
        var first = Float.MAX_VALUE
        var last = 1f
        for (y in 0 until height step 2) {
            ink.getPixels(row, 0, width, 0, y, width, 1)
            for (x in (y / 2) % 2 until width step 2) {
                if (Color.green(row[x]) < 42 || Color.alpha(row[x]) < 45) continue
                val distance = hypot(x - focusX, y - focusY)
                first = min(first, distance)
                last = max(last, distance)
                seed = seed * 1664525 + 1013904223
                val slot = if (++count <= 2400) count - 1 else (seed ushr 1) % count
                if (slot >= 2400) continue
                samples[slot * 3] = x.toFloat()
                samples[slot * 3 + 1] = y.toFloat()
                samples[slot * 3 + 2] = distance
            }
        }
        points = samples.copyOf(min(2400, count) * 3)
        near = if (count == 0) 0f else first
        far = if (count == 0) hypot(width * .5f, height * .66f) else last + 5
    }

    companion object {
        val spectrum =
            intArrayOf(
                0xffefcc82.toInt(),
                0xff49dcac.toInt(),
                0xff31bec8.toInt(),
                0xff5594ec.toInt(),
                0xffb181f1.toInt(),
            )

        fun vector(path: Path?, rows: List<Stroke>, side: Int): SketchLayers {
            val ink = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val color = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val edges = Canvas(ink)
            val paint = Canvas(color)
            val scale = side / 100f
            edges.scale(scale, scale)
            paint.scale(scale, scale)
            val brush =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
            val gradient = LinearGradient(6f, 2f, 94f, 96f, spectrum, null, Shader.TileMode.CLAMP)
            val highlights =
                LinearGradient(
                    6f,
                    2f,
                    94f,
                    96f,
                    spectrum.map { ColorUtils.blendARGB(it, Color.WHITE, .46f) }.toIntArray(),
                    null,
                    Shader.TileMode.CLAMP,
                )
            val bounds = RectF()
            var complexity = 0
            fun contour(shape: Path, tint: Int?, width: Float, closed: Boolean) {
                complexity++
                shape.computeBounds(bounds, true)
                val filled = closed && bounds.width() > .75f && bounds.height() > .75f
                brush.shader = null
                if (filled) {
                    // Knock out the covered edges, so a foreground face hides the body behind it.
                    brush.style = Paint.Style.FILL
                    brush.color = Color.BLACK
                    edges.drawPath(shape, brush)
                    brush.shader =
                        if (tint == null) gradient
                        else {
                            val base = tint or Color.BLACK
                            LinearGradient(
                                bounds.left,
                                bounds.top,
                                bounds.right,
                                bounds.bottom,
                                intArrayOf(
                                    ColorUtils.blendARGB(base, Color.WHITE, .23f),
                                    base,
                                    ColorUtils.blendARGB(base, 0xff271247.toInt(), .22f),
                                ),
                                floatArrayOf(0f, .43f, 1f),
                                Shader.TileMode.CLAMP,
                            )
                        }
                    paint.drawPath(shape, brush)
                }
                brush.style = Paint.Style.STROKE
                brush.shader = highlights
                brush.color = Color.WHITE
                brush.strokeWidth = (.135f + width * .14f).coerceIn(.18f, .52f)
                edges.drawPath(shape, brush)
                brush.shader = null
                if (filled) {
                    brush.color = 0xff090715.toInt()
                    brush.strokeWidth = max(.23f, width * .45f)
                } else {
                    brush.strokeWidth = width * .84f
                    // Small ink features keep their true dark tone over a light fill.
                    brush.color = tint ?: Color.WHITE
                    if (tint == null || ColorUtils.calculateLuminance(tint) < .043) {
                        brush.strokeWidth = max(.43f, width * .65f)
                        // A detail crossing a silhouette needs dark ink inside and light ink
                        // outside.
                        brush.color = 0xff0a0b16.toInt()
                        brush.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                        paint.drawPath(shape, brush)
                        brush.color = Color.WHITE
                        brush.shader = gradient
                        brush.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OVER)
                    }
                }
                paint.drawPath(shape, brush)
                brush.xfermode = null
            }
            if (path != null) {
                val cursor = PathMeasure(path, false)
                val start = FloatArray(2)
                val stop = FloatArray(2)
                do {
                    val section = Path()
                    if (!cursor.getSegment(0f, cursor.length, section, true)) continue
                    cursor.getPosTan(0f, start, null)
                    cursor.getPosTan(cursor.length, stop, null)
                    val closed =
                        cursor.isClosed ||
                            cursor.length > 5 &&
                                hypot(start[0] - stop[0], start[1] - stop[1]) < 1.25f
                    if (closed) section.close()
                    contour(section, null, 1.3f, closed)
                } while (cursor.nextContour())
            }
            for (row in rows) {
                val m = PathMeasure(row.path, false)
                contour(row.path, row.color, row.width, m.isClosed)
            }
            return SketchLayers(ink, color, complexity)
        }
    }
}

/** Photos have no vector paths. Lay them down with alternating sweeps of the brush. */
internal class SketchReveal(private val layers: SketchLayers) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val mask = Path()

    fun draw(c: Canvas, outline: Float, fill: Float, seconds: Float, filter: ColorFilter?) {
        val w = layers.width.toFloat()
        val h = layers.height.toFloat()
        val bands = 24
        val progress = outline * bands
        val band = progress.toInt()
        val depth = h / bands
        val direction = if (band % 2 == 0) 1 else -1
        val local = Arrival.ease(progress - band)
        val x = w * (if (direction == 1) local else 1 - local)
        val y = depth * band
        if (fill < 1f) {
            c.save()
            if (outline < 1f) {
                mask.rewind()
                mask.addRect(0f, 0f, w, y, Path.Direction.CW)
                mask.addRect(
                    if (direction > 0) 0f else x,
                    y,
                    if (direction > 0) x else w,
                    y + depth,
                    Path.Direction.CW,
                )
                c.clipPath(mask)
            }
            brush.colorFilter = filter
            brush.alpha = 255
            c.drawBitmap(layers.ink, 0f, 0f, brush)
            c.restore()
        }
        brush.colorFilter = null
        if (fill > 0f) {
            brush.alpha = (255 * Arrival.ease(fill)).roundToInt()
            c.drawBitmap(layers.color, 0f, 0f, brush)
        }
        if (outline <= 0f || outline >= 1f) return
        val unit = max(w, h) / 530f
        brush.color = Color.WHITE
        for (i in 0..11) {
            brush.alpha = 220 - i * 18
            c.drawCircle(
                x - i * direction * 2.1f * unit,
                y + depth * (.49f + .24f * sin(i * 2.82f + seconds * 8)),
                unit * (2.5f - .17f * i),
                brush,
            )
        }
    }
}
