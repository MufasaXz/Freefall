package dev.mufasaxz.skydive

import android.graphics.*
import androidx.core.graphics.ColorUtils
import dev.freedive.BluInk.Stroke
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

/** Two expanding fronts. Pinpoints appear just ahead of the ink, followed by a soft wash. */
internal class SketchReveal(private val layers: SketchLayers) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shift = Matrix()
    private val bounds = RectF()
    private val halo =
        Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888).also {
            val bloom =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader =
                        RadialGradient(
                            24f,
                            24f,
                            24f,
                            intArrayOf(Color.WHITE, 0x86eaaeff.toInt(), 0x00d499ff),
                            floatArrayOf(0f, .21f, 1f),
                            Shader.TileMode.CLAMP,
                        )
                }
            Canvas(it).drawCircle(24f, 24f, 24f, bloom)
        }
    private val ink = Wave(layers.ink, false)
    private val color = Wave(layers.color, true)

    private inner class Wave(val image: Bitmap, wash: Boolean) {
        private val mask =
            RadialGradient(
                0f,
                0f,
                1f,
                intArrayOf(Color.WHITE, Color.WHITE, Color.TRANSPARENT),
                floatArrayOf(0f, if (wash) .84f else .96f, 1f),
                Shader.TileMode.CLAMP,
            )
        private val rim =
            RadialGradient(
                0f,
                0f,
                1f,
                intArrayOf(0x00ffedff, 0x00ffedff, 0xb8ffdbf4.toInt(), 0x00ffedff),
                floatArrayOf(0f, if (wash) .83f else .91f, if (wash) .928f else .971f, 1f),
                Shader.TileMode.CLAMP,
            )
        private val shader =
            ComposeShader(
                ComposeShader(
                    BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP),
                    rim,
                    PorterDuff.Mode.SRC_ATOP,
                ),
                mask,
                PorterDuff.Mode.DST_IN,
            )

        fun draw(c: Canvas, f: Float, radius: Float) {
            if (f <= 0f) return
            if (f >= 1f) {
                brush.shader = null
                c.drawBitmap(image, 0f, 0f, brush)
                return
            }
            shift.setScale(radius, radius)
            shift.postTranslate(layers.focusX, layers.focusY)
            mask.setLocalMatrix(shift)
            rim.setLocalMatrix(shift)
            brush.shader = shader
            c.drawRect(0f, 0f, image.width.toFloat(), image.height.toFloat(), brush)
        }
    }

    fun draw(
        c: Canvas,
        outline: Float,
        fill: Float,
        seconds: Float,
        streaming: Boolean,
        filter: ColorFilter?,
    ) {
        val front = layers.near + (layers.far * 1.065f - layers.near) * outline
        brush.alpha = 255
        brush.colorFilter = filter
        if (fill < 1f) ink.draw(c, outline, front.coerceAtLeast(.01f))
        brush.colorFilter = null
        if (fill > 0) color.draw(c, fill, layers.far * 1.22f * fill)
        if (outline >= 1f && !streaming) return
        val data = layers.points
        val unit = max(layers.width, layers.height) / 550f
        var drawn = 0
        for (i in data.indices step 3) {
            val d = (data[i + 2] - front * .97f) / unit
            val phase = (i * .774f + seconds * 2.3f) % 1f
            val drift = if (streaming && outline >= 1f) phase else (d + 8f) / 33f
            if (drift !in 0f..1f || streaming && outline >= 1f && i % 47 != 0) continue
            val radius = (3.3f + 3.5f * phase) * unit
            val offset = drift * drift * 17f * unit
            val x = data[i] + offset * sin(i * 3.2f + seconds)
            val y = data[i + 1] - offset * cos(i * 2.4f + seconds)
            bounds.set(x - radius, y - radius, x + radius, y + radius)
            brush.shader = null
            brush.alpha = (140f * sin(PI.toFloat() * drift)).toInt().coerceIn(0, 255)
            c.drawBitmap(halo, null, bounds, brush)
            brush.color = Color.WHITE
            brush.alpha = (255f * (1 - drift * drift)).toInt()
            c.drawCircle(x, y, (.58f + .82f * phase) * unit, brush)
            if (++drawn >= 90) break
        }
        brush.alpha = 255
    }
}
