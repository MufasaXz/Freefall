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

class Aurora(c: Context) : Motion(c) {
    var live = false
    private var speed = .62f
    private var phase = 0f
    private var lastTime = 0f

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        val x = w / 2
        val y = h / 2
        val r = min(x, y) * .68f
        if (r < 1) return
        paint.style = Paint.Style.FILL
        paint.shader =
            RadialGradient(
                x,
                y,
                r * 1.62f,
                intArrayOf(0x99373377.toInt(), 0x55282465, 0x0012165c),
                null,
                Shader.TileMode.CLAMP,
            )
        canvas.drawCircle(x, y, r * 1.62f, paint)
        val delta = (time - lastTime).coerceIn(0f, .06f)
        lastTime = time
        speed += (if (live) 1.8f - speed else .62f - speed) * delta * 6
        phase += delta * speed
        val t = phase
        paint.shader =
            SweepGradient(x, y, spectrum, null).apply {
                setLocalMatrix(Matrix().apply { setRotate(t * 39, x, y) })
            }
        paint.style = Paint.Style.STROKE
        val path = Path()
        for (i in 0..25) {
            path.rewind()
            val u = i / 25f
            for (j in 0..140) {
                val a = j * .044879895f
                val d =
                    r *
                        (.85f +
                            u * .22f +
                            .14f * sin(3 * a + t + u * 3) +
                            .065f * cos(a * 5 - t * 1.38f + u))
                val px = x + cos(a) * d
                val py = y + sin(a) * d
                if (j == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            paint.alpha = if (i % 8 == 0) 220 else 78
            paint.strokeWidth = r * .009f
            canvas.drawPath(path, paint)
        }
        paint.shader = null
        paint.style = Paint.Style.FILL
        for (i in 0 until 30) {
            val a = i * 2.4f + t * (.13f + .035f * (i % 4))
            val d = r * (1.21f + .16f * sin(2f * i + t))
            paint.color = spectrum[i % 6]
            paint.alpha = (65 + 55 * sin(i + t * 2)).toInt()
            canvas.drawCircle(x + cos(a) * d, y + sin(a) * d, r * (.007f + (i % 3) * .005f), paint)
        }
        paint.style = Paint.Style.STROKE
        paint.color = Color.WHITE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = r * .055f
        for (i in -3..3) {
            val length = r * (.07f + (.24f - .065f * abs(i)) * (.6f + .4f * sin(t * 5 + i * 1.5f)))
            canvas.drawLine(x + i * r * .105f, y - length, x + i * r * .105f, y + length, paint)
        }
        paint.strokeCap = Paint.Cap.BUTT
    }
}

class Edge(c: Context) : Motion(c) {
    var tool = Tool.ARROW
    var started = 0L
    var box: Rect? = null
    var caption = ""
    var ink: String? = null

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        val s = resources.displayMetrics.density
        val p = paint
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
            val line = caption.take(40)
            val dx = p.measureText(line) / 2 + 18 * s
            p.color = 0xee151423.toInt()
            val y = if ((box?.centerY() ?: 0) > h * .7f) 90 * s else h - 96 * s
            canvas.drawRoundRect(w / 2 - dx, y - 21 * s, w / 2 + dx, y + 21 * s, 22 * s, 22 * s, p)
            p.color = Color.WHITE
            canvas.drawText(line, w / 2, y + 5 * s, p)
        }
    }
}

class TileArt(c: Context, private val devices: Boolean) : Motion(c) {
    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        canvas.save()
        canvas.translate(w * .5f, h * .5f)
        val unit = min(h / 54f, w / 80f)
        canvas.scale(unit, unit)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.1f
        paint.strokeCap = Paint.Cap.ROUND
        if (devices) {
            for (i in listOf(-1, 1)) {
                canvas.save()
                canvas.translate(i * 14f, 3f * i * sin(time * 1.6f))
                canvas.rotate(i * 9f)
                paint.color = if (i < 0) 0xff86e8ff.toInt() else 0xffa79eff.toInt()
                canvas.drawRoundRect(-10f, -18f, 10f, 18f, 5f, 5f, paint)
                canvas.drawLine(-3f, 13f, 3f, 13f, paint)
                canvas.restore()
            }
            paint.color = Color.WHITE
            canvas.drawCircle(13 * sin(time * 2), 0f, 1f, paint)
        } else {
            canvas.rotate(sin(time * 1.3f) * 6)
            paint.color = 0xff81e7ed.toInt()
            canvas.drawCircle(6f, 5f, 14f, paint)
            paint.color = 0xffb399ff.toInt()
            canvas.drawRoundRect(-21f, -16f, 6f, 11f, 5f, 5f, paint)
            paint.color = 0xffff9daa.toInt()
            canvas.drawLine(-9f, 9f, 20f, -17f, paint)
            canvas.drawLine(10f, -17f, 20f, -17f, paint)
            canvas.drawLine(20f, -7f, 20f, -17f, paint)
        }
        canvas.restore()
    }
}
