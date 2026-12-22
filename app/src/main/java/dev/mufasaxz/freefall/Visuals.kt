package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import dev.mufasaxz.freefall.control.BluInk
import kotlin.math.*

fun Context.dp(v: Int) = (resources.displayMetrics.density * v).roundToInt()

abstract class Motion(c: Context) : View(c) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    var time = 0f

    override fun onDraw(canvas: Canvas) {
        if (ValueAnimator.areAnimatorsEnabled() && isShown) {
            time = (android.os.SystemClock.uptimeMillis() % 600000L) / 1000f
            postInvalidateOnAnimation()
        }
        drawFrame(canvas, width.toFloat(), height.toFloat())
    }

    abstract fun drawFrame(canvas: Canvas, w: Float, h: Float)
}

// The listening wave takes priority over the idle choreography.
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
    private val scenes = ParticleScenes()
    private var elapsed = 0f
    private var level = 0f
    private val sky = c.applicationContext as Sky
    private var previous = 0f
    private val dots = Array(6) { FloatArray(ParticleScenes.COUNT * 2) }
    private val count = IntArray(6)
    private val colors = c.palette().dots

    private var phase = 0f
    private var advance = 0f
    private var impulse = -10f
    private var touchX = 0f
    private var touchY = 0f
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private val slop = android.view.ViewConfiguration.get(c).scaledTouchSlop
    private val grid = IntArray(100 * 100)
    private val visible = FloatArray(ParticleScenes.COUNT) { 1f }
    private val links = IntArray(ParticleScenes.COUNT)
    private val points = FloatArray(2 * ParticleScenes.COUNT)

    init {
        contentDescription = "Change particle shape"
        isClickable = true
        isFocusable = true
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                startX = event.x
                startY = event.y
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                if (hypot(event.x - startX, event.y - startY) > slop) dragging = true
            }
            android.view.MotionEvent.ACTION_UP,
            android.view.MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (
                    !dragging &&
                        event.actionMasked == android.view.MotionEvent.ACTION_UP &&
                        event.x in 0f..width.toFloat() &&
                        event.y in 0f..height.toFloat()
                )
                    performClick()
                return true
            }
        }
        touchX = event.x
        touchY = event.y
        impulse = elapsed
        invalidate()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (elapsed - impulse > 1f) {
            touchX = width / 2f
            touchY = height / 2f
        }
        impulse = elapsed
        advance = floor(phase) + 1f
        if (!ValueAnimator.areAnimatorsEnabled()) phase = advance
        invalidate()
        return true
    }

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        if (w < 2 || h < 2) return
        val animated = ValueAnimator.areAnimatorsEnabled()
        val step = (time - previous).coerceIn(0f, .05f)
        previous = time
        elapsed += step
        if (animated) {
            if (phase < advance) phase = min(advance, max(phase, advance - .27f) + step * .32f)
            else phase += step / ParticleScenes.PERIOD
        }
        val age = elapsed - impulse
        val target = if (live || (typing && (!animated || age > 1.9f))) 1f else 0f
        mix = if (animated) mix + (target - mix) * (1 - exp(-step * 6)) else target
        level += ((if (live) sky.level else 0f) - level) * (1 - exp(-step * 12))
        val radius = min(w * .374f, h * .44f) * (1f + .018f * sin(elapsed * 1.65f))
        val positions = scenes.frame(elapsed, mix, level, phase)
        val x0 = (touchX - w * .5f) / radius
        val y0 = (touchY - h * .5f) / radius
        val strength = if (animated && age < 1f) .16f * (1 - age) * (1 - age) else 0f
        grid.fill(-1)
        count.fill(0)
        val easing = if (animated && elapsed > .06f) 1 - exp(-step * 25) else 1f
        for (i in 0 until ParticleScenes.COUNT) {
            var x = positions[3 * i]
            var y = positions[3 * i + 1]
            if (strength > 0f) {
                val dx = x - x0
                val dy = y - y0
                val d = sqrt(dx * dx + dy * dy) + .0001f
                val force = strength * max(0f, 1f - abs(d - age * 1.7f) * 2.5f) / d
                x += dx * force
                y += dy * force
            }
            // Stable dot order and a soft exclusion radius keep crossings from flickering.
            val cell =
                (x * 30 + 50).toInt().coerceIn(1, 98) + 100 * (y * 30 + 50).toInt().coerceIn(1, 98)
            var nearest = .0011f
            for (row in -1..1) for (col in -1..1) {
                var j = grid[cell + row * 100 + col]
                while (j >= 0) {
                    val dx = points[2 * j] - x
                    val dy = points[2 * j + 1] - y
                    nearest = min(nearest, dx * dx + dy * dy)
                    j = links[j]
                }
            }
            val alpha = ((nearest - .00041f) * 1900).coerceIn(0f, 1f)
            if (alpha > .34f) {
                points[2 * i] = x
                points[2 * i + 1] = y
                links[i] = grid[cell]
                grid[cell] = i
            }
            visible[i] += (alpha - visible[i]) * easing
            if (visible[i] < .16f) continue
            val bucket =
                ((.18f + positions[3 * i + 2] * .82f) * visible[i] * 6).toInt().coerceIn(0, 5)
            val at = count[bucket]
            dots[bucket][at] = w / 2 + x * radius
            dots[bucket][at + 1] = h / 2 + y * radius
            count[bucket] += 2
        }
        paint.strokeCap = Paint.Cap.ROUND
        for (i in count.indices) {
            paint.color = colors[i]
            paint.strokeWidth = max(1.1f, radius * (.011f + i * .0027f))
            canvas.drawPoints(dots[i], 0, count[i], paint)
        }
    }
}

class Backdrop(c: Context) : View(c) {
    private val p = Paint()
    private val colors = c.palette()
    var home = false
        set(value) {
            field = value
            invalidate()
        }

    private var chat = 0f
    private var fade: ValueAnimator? = null

    fun dialogue(open: Boolean) {
        fade?.cancel()
        val goal = if (open) 1f else 0f
        if (!ValueAnimator.areAnimatorsEnabled()) {
            chat = goal
            invalidate()
            return
        }
        fade =
            ValueAnimator.ofFloat(chat, goal).apply {
                duration = 440L
                addUpdateListener {
                    chat = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    private var dusk: Shader? = null
    private var glow: Shader? = null
    private var edge: Shader? = null
    private var sky: Shader? = null
    private var violet: Shader? = null
    private var night: Shader? = null
    private var started = -1L
    internal var clock: () -> Long = android.os.SystemClock::uptimeMillis

    internal fun seconds(): Float {
        val now = clock()
        if (started < 0) started = now
        return if (ValueAnimator.areAnimatorsEnabled()) (now - started) / 1000f else 4f
    }

    var intro = false
        set(value) {
            field = value
            started = -1L
            invalidate()
        }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val height = h.toFloat().coerceAtLeast(1f)
        val width = w.toFloat().coerceAtLeast(1f)
        dusk =
            LinearGradient(
                0f,
                0f,
                0f,
                height,
                if (colors.dark)
                    intArrayOf(
                        0xff504096.toInt(),
                        0xff5645ab.toInt(),
                        0xff342359.toInt(),
                        0xff120f21.toInt(),
                        0xff07070c.toInt(),
                    )
                else
                    intArrayOf(
                        0xffc7c0ff.toInt(),
                        0xffd7cdff.toInt(),
                        0xffffe8fb.toInt(),
                        0xfff8f7fc.toInt(),
                        0xfff8f7fc.toInt(),
                    ),
                floatArrayOf(0f, .18f, .40f, .6f, .79f),
                Shader.TileMode.CLAMP,
            )
        glow =
            RadialGradient(
                width * .46f,
                height * .27f,
                max(width * .77f, height * .32f),
                if (colors.dark) 0xccb58bff.toInt() else 0xaafff7ff.toInt(),
                0x00cb81ff,
                Shader.TileMode.CLAMP,
            )
        edge =
            LinearGradient(
                0f,
                0f,
                width,
                0f,
                intArrayOf(0x49896aff, 0x009075fc, 0x009b7cff, 0x44b979ff),
                floatArrayOf(0f, .09f, .91f, 1f),
                Shader.TileMode.CLAMP,
            )
        violet =
            RadialGradient(
                w * .5f,
                h * .45f,
                max(1f, h * .44f),
                intArrayOf(0xff7153ae.toInt(), 0xff3f3476.toInt(), 0x00191a32),
                floatArrayOf(0f, .42f, 1f),
                Shader.TileMode.CLAMP,
            )
        night =
            LinearGradient(
                0f,
                0f,
                0f,
                h.coerceAtLeast(1).toFloat(),
                intArrayOf(0xff453486.toInt(), 0xff453377.toInt(), 0xff20172f.toInt(), Color.BLACK),
                floatArrayOf(0f, .36f, .62f, .86f),
                Shader.TileMode.CLAMP,
            )
        sky =
            RadialGradient(
                w * .5f,
                h * .34f,
                max(1f, min(w * .81f, h * .51f)),
                colors.halo,
                colors.base,
                Shader.TileMode.CLAMP,
            )
        p.isAntiAlias = true
        p.textAlign = Paint.Align.CENTER
    }

    override fun onDraw(c: Canvas) {
        p.alpha = 255
        if (home) {
            if (chat > 0f) {
                c.drawColor(colors.base)
                c.save()
                c.scale(1f, 1f - .48f * chat)
                c.clipRect(0, 0, width, height)
            }
            p.shader = dusk
            c.drawPaint(p)
            p.shader = glow
            c.drawPaint(p)
            p.shader = edge
            p.alpha = ((if (colors.dark) 148 else 50) * (1 - chat)).toInt()
            c.drawPaint(p)
            if (chat > 0f) c.restore()
            return
        }
        if (!intro) {
            p.shader = sky
            c.drawPaint(p)
            return
        }
        val t = seconds()
        c.drawColor(0xff0b0816.toInt())
        val glow = Arrival.ease(t / 1.05f)
        if (glow > 0) {
            p.shader = night
            p.alpha = (255 * (.48f + .52f * Arrival.ease(t / 1.14f))).toInt()
            c.drawPaint(p)
            c.save()
            c.translate(
                0f,
                height *
                    (.49f * (1 - Arrival.ease((t - .1f) / .7f)) -
                        .16f * (1 - Arrival.ease((t - .75f) / 1.1f))),
            )
            p.shader = violet
            p.alpha = (255 * glow).toInt()
            c.drawRect(0f, -height.toFloat(), width.toFloat(), height * 2f, p)
            c.restore()
        }
        if (t < 2.45f) postInvalidateOnAnimation()
    }
}

class Edge(c: Context) : Motion(c) {
    private val border = DotBorder(c)
    private val spectrum = c.palette().edge
    var tool = Tool.ARROW
    var started = 0L
    var box: Rect? = null
    var caption = ""
    var ink: String? = null
    var illustration: Path? = null
    private var pen: InkPlayback? = null
    internal var numbered: List<Point>? = null
    private val labels =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = 13f * resources.displayMetrics.density
        }
    private val colors = c.palette()

    // After the short reveal, leave the overlay still until the next screen event.
    override fun onDraw(canvas: Canvas) {
        val marks = numbered ?: return super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val elapsed =
            if (ValueAnimator.areAnimatorsEnabled()) android.os.SystemClock.uptimeMillis() - started
            else 1000L
        val baseline = -(labels.ascent() + labels.descent()) / 2f
        marks.forEachIndexed { i, p ->
            val f = ((elapsed - i * 5) / 160f).coerceIn(0f, 1f)
            val scale = f * (2 - f)
            if (scale > 0f) {
                canvas.save()
                canvas.translate(p.x.toFloat(), p.y.toFloat())
                canvas.scale(scale, scale)
                labels.color = colors.onAccent
                canvas.drawCircle(0f, 0f, 13f * density, labels)
                labels.color = colors.accent
                canvas.drawCircle(0f, 0f, 11.5f * density, labels)
                labels.color = colors.onAccent
                canvas.drawText((i + 1).toString(), 0f, baseline, labels)
                canvas.restore()
            }
        }
        if (elapsed < 160L + marks.size * 5 && isShown) postInvalidateOnAnimation()
    }

    internal fun loadInk(strokes: List<BluInk.Stroke>) {
        pen = InkPlayback(context.palette()).apply { load(strokes) }
        invalidate()
    }

    internal fun updateInk(strokes: List<BluInk.Stroke>, append: Boolean = false): Boolean {
        val playback = pen ?: return false
        if (append) playback.append(strokes) else playback.update(strokes)
        invalidate()
        return true
    }

    private var built = -1L
    private var oldW = 0f
    private var oldH = 0f
    private val mask = Path()
    private val points = FloatArray(8192)
    private var size = 0
    private val matrix = Matrix()
    private var tint: Shader? = null
    private var line = ""
    private var half = 0f

    private fun prepare(w: Float, h: Float, s: Float) {
        oldW = w
        oldH = h
        built = started
        size = 0
        mask.rewind()
        val path = Path()
        box?.let {
            val rect = RectF(it).apply { inset(-5 * s, -5 * s) }
            if (tool == Tool.OVAL) mask.addOval(rect, Path.Direction.CW)
            else mask.addRoundRect(rect, 14 * s, 14 * s, Path.Direction.CW)
            path.addPath(mask)
            if (tool == Tool.ARROW) {
                val dir = if (rect.top > 125 * s) -1 else 1
                val y = if (dir < 0) rect.top - 10 * s else rect.bottom + 10 * s
                val x = rect.centerX().coerceIn(w * .14f, w * .86f)
                path.moveTo(x + 25 * s, y + dir * 55 * s)
                path.lineTo(x, y)
                path.lineTo(x + 20 * s, y + dir * 10 * s)
                path.moveTo(x - 2 * s, y + dir * 6 * s)
                path.lineTo(x - 6 * s, y + dir * 22 * s)
            }
        }
        illustration?.let {
            val scale = min(w, h) * .006f
            path.addPath(
                it,
                Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(w / 2 - 50 * scale, h / 2 - 50 * scale)
                },
            )
        }
        size = sampleDots(path, 5.8f * s, points)
        tint = SweepGradient(w / 2, h / 2, spectrum, null)
        val font = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * s }
        line =
            android.text.TextUtils.ellipsize(
                    caption,
                    font,
                    max(1f, w - 70 * s),
                    android.text.TextUtils.TruncateAt.END,
                )
                .toString()
        half = font.measureText(line) / 2 + 18 * s
    }

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        val s = resources.displayMetrics.density
        if (built != started || oldW != w || oldH != h) prepare(w, h, s)
        if (!(context.applicationContext as Sky).border.visible) border.draw(canvas, w, h, time, 0f)
        val p = paint
        val duration = if (illustration == null) 490f else 1350f
        val fraction =
            if (ValueAnimator.areAnimatorsEnabled())
                ((android.os.SystemClock.uptimeMillis() - started) / duration).coerceIn(0f, 1f)
            else 1f
        val reveal = fraction * (2 - fraction)
        if (tool == Tool.LIGHT && box != null) {
            canvas.save()
            canvas.clipOutPath(mask)
            canvas.drawColor(Color.argb((154 * reveal).toInt(), 6, 7, 16))
            canvas.restore()
        }
        val length = (size * reveal / 2).toInt() * 2
        matrix.setRotate(time * 58, w / 2, h / 2)
        tint?.setLocalMatrix(matrix)
        p.shader = null
        p.strokeCap = Paint.Cap.ROUND
        p.style = Paint.Style.STROKE
        p.color = 0xb3162636.toInt()
        p.strokeWidth = s * 4.7f
        canvas.drawPoints(points, 0, length, p)
        p.color = Color.WHITE
        p.shader = tint
        p.strokeWidth = s * 3.4f
        canvas.drawPoints(points, 0, length, p)
        if (length > 0 && ValueAnimator.areAnimatorsEnabled()) {
            p.shader = null
            p.strokeWidth = 3 * s
            val head =
                if (fraction < 1) length - 2
                else
                    ((time - started % 600000L / 1000f - duration / 1000f).coerceAtLeast(0f) * 31)
                        .toInt() % (length / 2) * 2
            canvas.drawPoints(points, head, min(6, length - head), p)
        }
        sparkles(canvas, p, points, length, size, 1.9f * s)
        pen?.let {
            val scale = min(w, h) * .0076f
            canvas.save()
            canvas.translate(w / 2f - 50f * scale, h / 2f - 50f * scale)
            canvas.scale(scale, scale)
            it.draw(
                canvas,
                android.os.SystemClock.uptimeMillis(),
                ValueAnimator.areAnimatorsEnabled(),
                overlay = true,
            )
            canvas.restore()
        }
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        ink?.let {
            p.textSize = 28 * s
            p.textSize *= min(1f, (w - 52 * s) / p.measureText(it).coerceAtLeast(1f))
            p.shader = tint
            canvas.drawText(it, w / 2, h * .45f, p)
        }
        p.shader = null
        if (line.isNotBlank()) {
            p.textSize = 14 * s
            p.color = 0xee101916.toInt()
            val y = if ((box?.centerY() ?: 0) > h * .7f) 90 * s else h - 70 * s
            canvas.drawRoundRect(
                w / 2 - half,
                y - 21 * s,
                w / 2 + half,
                y + 21 * s,
                22 * s,
                22 * s,
                p,
            )
            p.color = Color.WHITE
            canvas.drawText(line, w / 2, y + 5 * s, p)
        }
    }
}
