package dev.mufasaxz.skydive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

fun Context.dp(v: Int) = (resources.displayMetrics.density * v).roundToInt()

val spectrum =
    intArrayOf(
        0xff6edfff.toInt(),
        0xff6887ff.toInt(),
        0xffb879ff.toInt(),
        0xffff8ad5.toInt(),
        0xffffbb99.toInt(),
        0xff8a83ff.toInt(),
        0xff6edfff.toInt(),
    )

abstract class Motion(c: Context) : View(c) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var time = 0f

    override fun onDraw(canvas: Canvas) {
        if (ValueAnimator.areAnimatorsEnabled()) {
            time = (android.os.SystemClock.uptimeMillis() % 600000L) / 1000f
            postInvalidateOnAnimation()
        }
        drawFrame(canvas, width.toFloat(), height.toFloat())
    }

    abstract fun drawFrame(canvas: Canvas, w: Float, h: Float)
}

// Equal-area latitude bands rotate in 3D and unfold into rows of sound waves.
class Particles(c: Context) : Motion(c) {
    var live = false
        set(value) {
            field = value
            invalidate()
        }

    var typing = false
        set(value) {
            field = value
            invalidate()
        }

    private var mix = 0f
    private var rotation = 0f
    private var previous = 0f
    private val dots = Array(6) { FloatArray(2400) }
    private val count = IntArray(6)
    private val colors =
        intArrayOf(
            0x4068b7ad,
            0x7585cabf,
            0xa1a3ebe1.toInt(),
            0xc5b8f7e6.toInt(),
            0xe8cdffef.toInt(),
            Color.WHITE,
        )

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        if (w < 2 || h < 2) return
        val step = (time - previous).coerceIn(0f, .05f)
        previous = time
        val target = if (live || typing) 1f else 0f
        mix = if (ValueAnimator.areAnimatorsEnabled()) mix + (target - mix) * step * 6 else target
        rotation += step * (.21f + .25f * mix)
        val radius = min(w * .354f, h * .414f) * (1f + .024f * sin(time * 1.65f))
        val wave = mix * mix * (3 - 2 * mix)
        count.fill(0)
        for (i in 0 until 1152) {
            val y = 1f - (i + .5f) / 576
            val a = i * 2.39996323f + rotation
            val r = sqrt(1 - y * y)
            val z = sin(a) * r
            val ripple = 1 + .049f * sin(y * 7 + rotation * 8 + z * 2)
            val scale = radius * ripple * (.96f + .16f * z)
            val x = cos(a) * r * scale
            val u = (i % 72) / 71f
            val phase = u * 8 + time * 3 + i / 72 * .19f
            val wy =
                radius *
                    (sin(phase) * .33f + cos(phase * 1.8f) * .11f + (i / 72 - 7.5f) * .042f) *
                    sin(u * PI.toFloat())
            val level = ((z + 1) * 2.999f).toInt().coerceIn(0, 5)
            val at = count[level]
            dots[level][at] = w / 2 + x * (1 - wave) + (u - .5f) * w * .97f * wave
            dots[level][at + 1] = h / 2 + y * scale * (1 - wave) + wy * wave
            count[level] += 2
        }
        paint.strokeCap = Paint.Cap.ROUND
        for (i in count.indices) {
            paint.color = colors[i]
            paint.strokeWidth = max(1.3f, radius * (.012f + i * .0038f))
            canvas.drawPoints(dots[i], 0, count[i], paint)
        }
    }
}

class Night(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private var center: Shader? = null
    private var lower: Shader? = null

    override fun onSizeChanged(newWidth: Int, newHeight: Int, oldWidth: Int, oldHeight: Int) {
        if (newWidth <= 0 || newHeight <= 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        center =
            RadialGradient(
                w * .53f,
                h * .39f,
                minOf(w * .79f, h * .55f),
                0xff123b38.toInt(),
                0x000a1414,
                Shader.TileMode.CLAMP,
            )
        lower =
            RadialGradient(
                w * .1f,
                h * 1.03f,
                w * .77f,
                0x44224760,
                0x0017374d,
                Shader.TileMode.CLAMP,
            )
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xff070a0c.toInt())
        p.alpha = 255
        p.shader = center
        canvas.drawPaint(p)
        p.shader = lower
        canvas.drawPaint(p)
        p.shader = null
        p.color = 0x22afddd5
        val step = context.dp(19)
        for (i in 0..width step step) for (j in 0..height step step) canvas.drawCircle(
            i.toFloat(),
            j.toFloat(),
            step * .032f,
            p,
        )
    }
}

class Edge(c: Context) : Motion(c) {
    var tool = Tool.ARROW
    var started = 0L
    var box: Rect? = null
    var caption = ""
    var ink: String? = null
    var illustration: Path? = null

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        val s = resources.displayMetrics.density
        val p = paint
        p.alpha = 255
        p.shader =
            SweepGradient(w / 2, h / 2, spectrum, null).apply {
                setLocalMatrix(Matrix().apply { setRotate(time * 72, w / 2, h / 2) })
            }
        p.style = Paint.Style.STROKE
        for (i in 10 downTo 1) {
            p.alpha = if (i == 1) 255 else 10 + (10 - i) * 3
            p.strokeWidth = s * i * (3.7f + sin(time * 4) * .8f)
            canvas.drawRoundRect(0f, 0f, w, h, 28 * s, 28 * s, p)
        }
        p.alpha = 255
        p.strokeWidth = s * 3
        box?.let {
            val rect = RectF(it).apply { inset(-5 * s, -5 * s) }
            val t =
                if (ValueAnimator.areAnimatorsEnabled())
                    ((android.os.SystemClock.uptimeMillis() - started) / 430f).coerceIn(0f, 1f)
                else 1f
            val reveal = 1f - (1f - t) * (1f - t) * (1f - t)
            val path = Path()
            if (tool == Tool.OVAL) path.addOval(rect, Path.Direction.CW)
            else path.addRoundRect(rect, 14 * s, 14 * s, Path.Direction.CW)
            if (tool == Tool.LIGHT) {
                canvas.save()
                canvas.clipOutPath(path)
                canvas.drawColor(Color.argb((154 * reveal).toInt(), 6, 7, 16))
                canvas.restore()
            }
            val measure = PathMeasure(path, true)
            val line = Path()
            measure.getSegment(0f, measure.length * reveal, line, true)
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = 10 * s
            p.alpha = 48
            canvas.drawPath(line, p)
            p.alpha = 255
            p.strokeWidth = 3 * s
            canvas.drawPath(line, p)
            val ring = RectF(rect)
            val extra = (4 + 3 * sin(time * 4)) * s
            ring.inset(-extra, -extra)
            p.alpha = 88
            p.strokeWidth = 1.2f * s
            if (tool == Tool.OVAL) canvas.drawOval(ring, p)
            else canvas.drawRoundRect(ring, 17 * s, 17 * s, p)
            p.alpha = 255
            p.strokeWidth = 3 * s
            if (tool != Tool.ARROW) return@let
            val y = if (rect.top > 125 * s) rect.top - 10 * s else rect.bottom + 10 * s
            val dir = if (rect.top > 125 * s) -1 else 1
            val x = rect.centerX().coerceIn(50 * s, w - 50 * s)
            canvas.drawLine(x, y, x + 23 * s, y + dir * (50 + sin(time * 4) * 4) * s, p)
            canvas.drawLine(x, y, x + 18 * s, y + dir * 10 * s, p)
            canvas.drawLine(x, y, x - 5 * s, y + dir * 19 * s, p)
        }
        illustration?.let { shape ->
            val fraction =
                if (ValueAnimator.areAnimatorsEnabled())
                    ((android.os.SystemClock.uptimeMillis() - started) / 1350f).coerceIn(0f, 1f)
                else 1f
            canvas.save()
            val scale = min(w, h) * .006f
            canvas.translate(w / 2 - 50 * scale, h / 2 - 50 * scale)
            canvas.scale(scale, scale)
            val visible = Path()
            val m = PathMeasure(shape, false)
            var total = 0f
            do {
                total += m.length
            } while (m.nextContour())
            var left = total * fraction
            m.setPath(shape, false)
            do {
                m.getSegment(0f, min(m.length, left), visible, true)
                left -= m.length
            } while (left > 0 && m.nextContour())
            p.shader = null
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = 0x99445165.toInt()
            p.strokeWidth = 4.8f
            canvas.drawPath(visible, p)
            p.shader =
                LinearGradient(
                    10f,
                    5f,
                    75f,
                    98f,
                    intArrayOf(0xff6fffd3.toInt(), Color.WHITE, 0xff92bcff.toInt()),
                    null,
                    Shader.TileMode.CLAMP,
                )
            p.strokeWidth = 2.35f
            canvas.drawPath(visible, p)
            canvas.restore()
        }
        if (illustration == null && box == null && ink == null) {
            p.shader = null
            p.style = Paint.Style.FILL
            val y = h - 62 * s
            p.color = 0xee071416.toInt()
            canvas.drawRoundRect(
                w / 2 - 52 * s,
                y - 17 * s,
                w / 2 + 52 * s,
                y + 17 * s,
                18 * s,
                18 * s,
                p,
            )
            for (i in -8..8) for (j in -1..1) {
                p.color = if (j == 0) Color.WHITE else 0xff65eac8.toInt()
                canvas.drawCircle(
                    w / 2 + i * 4.3f * s,
                    y + (j * 4 + sin(i * .63f + time * 6) * 5) * s,
                    1.3f * s,
                    p,
                )
            }
        }
        ink?.let {
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER
            p.textSize = 28 * s
            p.textSize *= min(1f, (w - 52 * s) / p.measureText(it).coerceAtLeast(1f))
            canvas.drawText(it, w / 2, h * .45f, p)
        }
        p.shader = null
        if (caption.isNotBlank()) {
            p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER
            p.textSize = 14 * s
            val line =
                android.text.TextUtils.ellipsize(
                        caption,
                        android.text.TextPaint(p),
                        max(1f, w - 70 * s),
                        android.text.TextUtils.TruncateAt.END,
                    )
                    .toString()
            val dx = p.measureText(line) / 2 + 18 * s
            p.color = 0xee151423.toInt()
            val y = if ((box?.centerY() ?: 0) > h * .7f) 90 * s else h - 115 * s
            canvas.drawRoundRect(w / 2 - dx, y - 21 * s, w / 2 + dx, y + 21 * s, 22 * s, 22 * s, p)
            p.color = Color.WHITE
            canvas.drawText(line, w / 2, y + 5 * s, p)
        }
    }
}
