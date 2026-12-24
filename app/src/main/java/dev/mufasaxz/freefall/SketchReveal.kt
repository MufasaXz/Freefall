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

/**
 * Draws a finished picture the way a hand would. The pencil wanders along the lines that are really
 * there, uncovering them as it goes, and a wider brush follows the same route with the colour.
 */
internal class SketchReveal(private val layers: SketchLayers) {
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val over =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
    private val nib =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.WHITE
        }
    private val hand = BluHand()
    private val segment = Path()
    private val spot = FloatArray(2)
    private val cell = max(layers.width, layers.height) / 17f
    private val route = route()
    private val measure = PathMeasure(route, false)

    /** Visits every patch that holds a line, always moving to the closest one left. */
    private fun route(): Path {
        class Patch(var x: Float = 0f, var y: Float = 0f, var n: Int = 0)
        val patches = LinkedHashMap<Int, Patch>()
        val points = layers.points
        for (i in 0 until points.size / 3) {
            val x = points[i * 3]
            val y = points[i * 3 + 1]
            val key = (y / cell).toInt() * 1000 + (x / cell).toInt()
            patches.getOrPut(key) { Patch() }.apply {
                this.x += x
                this.y += y
                n++
            }
        }
        val left = patches.values.onEach { it.x /= it.n; it.y /= it.n }.toMutableList()
        val path = Path()
        if (left.isEmpty()) {
            path.moveTo(0f, 0f)
            path.lineTo(layers.width.toFloat(), layers.height.toFloat())
            return path
        }
        var x = layers.focusX
        var y = layers.focusY
        var turnX = 0f
        var turnY = 0f
        var first = true
        while (left.isNotEmpty()) {
            // Prefer carrying on in the same direction, so the hand doesn't jitter.
            val next =
                left.minBy {
                    val dx = it.x - x
                    val dy = it.y - y
                    val d = hypot(dx, dy)
                    d - .32f * (dx * turnX + dy * turnY)
                }
            left.remove(next)
            if (first) path.moveTo(next.x, next.y)
            else path.quadTo(x, y, (x + next.x) / 2, (y + next.y) / 2)
            val d = hypot(next.x - x, next.y - y).coerceAtLeast(.01f)
            turnX = (next.x - x) / d
            turnY = (next.y - y) / d
            x = next.x
            y = next.y
            first = false
        }
        path.lineTo(x, y)
        return path
    }

    private fun uncover(c: Canvas, image: Bitmap, amount: Float, wide: Float, filter: ColorFilter?) {
        if (amount <= 0f) return
        plate.colorFilter = filter
        plate.alpha = 255
        if (amount >= 1f) {
            c.drawBitmap(image, 0f, 0f, plate)
            return
        }
        val w = layers.width.toFloat()
        val h = layers.height.toFloat()
        c.saveLayer(0f, 0f, w, h, null)
        segment.rewind()
        measure.getSegment(0f, measure.length * (amount / DONE).coerceAtMost(1f), segment, true)
        // A few narrowing passes give the uncovered edge the softness of shading.
        for (i in 0..3) {
            nib.strokeWidth = wide * (1.12f - .14f * i)
            nib.alpha = if (i == 3) 255 else 80
            c.drawPath(segment, nib)
        }
        // Quiet areas between the lines arrive together at the end.
        val rest = (amount - DONE) / (1 - DONE)
        if (rest > 0f) {
            nib.style = Paint.Style.FILL
            nib.alpha = (255 * Arrival.ease(rest)).roundToInt()
            c.drawRect(0f, 0f, w, h, nib)
            nib.style = Paint.Style.STROKE
        }
        over.colorFilter = filter
        c.drawBitmap(image, 0f, 0f, over)
        c.restore()
    }

    fun draw(c: Canvas, outline: Float, fill: Float, seconds: Float, filter: ColorFilter?, painting: Boolean) {
        val unit = max(layers.width, layers.height) / 430f
        if (fill < 1f) uncover(c, layers.ink, outline, cell * 1.7f, filter)
        if (fill > 0f) {
            if (painting) uncover(c, layers.color, fill, cell * 3.1f, null)
            else {
                // Switching between the two finished plates is a plain dissolve.
                plate.colorFilter = null
                plate.alpha = (255 * Arrival.ease(fill)).roundToInt()
                c.drawBitmap(layers.color, 0f, 0f, plate)
            }
        }
        val amount = if (outline < 1f) outline else if (painting && fill > 0f) fill else return
        if (amount <= 0f || amount >= DONE) return
        if (!measure.getPosTan(measure.length * amount / DONE, spot, null)) return
        val wobble = cell * .42f
        val x = spot[0] + wobble * sin(seconds * 17f)
        val y = spot[1] + wobble * cos(seconds * 13f)
        hand.draw(
            c,
            x,
            y,
            unit * 1.35f,
            if (outline < 1f) BluHand.Tool.PENCIL else BluHand.Tool.BRUSH,
            SketchLayers.spectrum[(seconds * .8f).toInt() % SketchLayers.spectrum.size],
        )
    }

    private companion object {
        const val DONE = .93f
    }
}
