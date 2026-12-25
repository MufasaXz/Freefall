package dev.mufasaxz.freefall

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.Build
import android.view.View
import android.view.WindowManager
import dev.mufasaxz.freefall.control.BluControl
import kotlin.math.*
import kotlinx.coroutines.delay

/** Floating Blu turns into a pointer, travels to each control and turns back afterwards. */
internal class BluCursor(
    private val service: AccessibilityService,
    private val makeWay: (Rect) -> Unit = {},
) {
    private var view: Pointer? = null
    private val wm
        get() = service.getSystemService(WindowManager::class.java)

    val showing
        get() = view != null

    private fun show(): Pointer? {
        view?.let {
            return it
        }
        val home = if (Build.VERSION.SDK_INT >= 31) BluControl.disguise(true) else null
        val pointer = Pointer(service, home) { hide() }
        val params =
            WindowManager.LayoutParams(
                -1,
                -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
        params.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        params.title = "Blu cursor"
        if (runCatching { wm.addView(pointer, params) }.isFailure) {
            if (Build.VERSION.SDK_INT >= 31) BluControl.disguise(false)
            return null
        }
        view = pointer
        return pointer
    }

    fun fly(bounds: Rect) {
        if (bounds.isEmpty) return
        makeWay(bounds)
        show()?.fly(bounds.exactCenterX(), bounds.exactCenterY())
    }

    /** Waits for the visible trip, which stays short so Blu remains quick. */
    suspend fun arrive() {
        val left = view?.remaining() ?: 0
        if (left > 0) delay(left)
    }

    fun press() {
        view?.press()
    }

    /** No more steps. Blu flies home and becomes round again. */
    fun rest() {
        view?.home()
    }

    fun hide() {
        val old = view ?: return
        view = null
        runCatching { wm.removeViewImmediate(old) }
        if (Build.VERSION.SDK_INT >= 31) BluControl.disguise(false)
    }
}

internal class Pointer(context: Context, home: PointF?, private val gone: () -> Unit) : View(context) {
    private val u = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val figure = dev.mufasaxz.freefall.control.BluFigure(context)
    private val base = home ?: PointF(-1f, -1f)
    private val from = PointF()
    private val to = PointF()
    private val at = PointF()
    private val past = ArrayDeque<PointF>()
    private val where = IntArray(2)
    private var left = 0L
    private var length = 1L
    private var pressed = -5000L
    private var born = 0L
    private var leaving = 0L
    internal var clock: () -> Long = { android.os.SystemClock.uptimeMillis() }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        if (Build.VERSION.SDK_INT >= 30)
            importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
    }

    private fun begin() {
        if (born != 0L) return
        born = clock()
        val m = resources.displayMetrics
        if (base.x < 0) base.set(m.widthPixels - 38 * u, m.heightPixels * .42f)
        at.set(base)
        from.set(base)
        to.set(base)
    }

    fun remaining() = if (!ValueAnimator.areAnimatorsEnabled()) 0L else max(0, left + length - clock())

    fun fly(x: Float, y: Float) {
        begin()
        place()
        leaving = 0
        from.set(at)
        to.set(x, y)
        left = clock()
        length = (100 + hypot(to.x - from.x, to.y - from.y) / u * .16f).toLong().coerceAtMost(220)
        invalidate()
    }

    fun press() {
        pressed = clock()
        invalidate()
    }

    fun home() {
        begin()
        // Stay a moment on the last control, so the person sees what was pressed.
        leaving = max(clock(), left + length) + 520
        invalidate()
    }

    private fun place() {
        val now = clock()
        // A task that stopped early never leaves the pointer behind.
        if (leaving == 0L && now - left - length > 30_000) leaving = now
        if (leaving != 0L && now >= leaving) {
            if (to != base) {
                from.set(at)
                to.set(base)
                left = leaving
                length = 420
            }
        }
        val t = if (!ValueAnimator.areAnimatorsEnabled()) 1f else ((now - left) / length.toFloat()).coerceIn(0f, 1f)
        val e = 1 - (1 - t).pow(3)
        val dx = to.x - from.x
        val dy = to.y - from.y
        // A slight arc, like a hand moving a mouse.
        val bend = .16f * sin(PI.toFloat() * e)
        at.set(from.x + dx * e + dy * bend, from.y + dy * e - dx * bend)
    }

    override fun onDraw(c: Canvas) {
        begin()
        place()
        val now = clock()
        val going = leaving != 0L && now >= leaving
        val back = if (going) Arrival.ease((now - leaving) / 420f) else 0f
        // 0 is round Blu and 1 is the pointer.
        val shape = Arrival.ease((now - born) / 230f) * (1 - back)
        val since = (now - pressed) / 1000f
        getLocationOnScreen(where)
        c.save()
        c.translate(-where[0].toFloat(), -where[1].toFloat())
        past.addLast(PointF(at.x, at.y))
        while (past.size > 10) past.removeFirst()
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.color = (if (dev.mufasaxz.freefall.control.NeuralCore.chosen) 0xffff5a3c else 0xffa883f2).toInt()
        for (i in 1 until past.size) {
            val f = i / past.size.toFloat()
            p.strokeWidth = (1 + 5 * f) * u
            p.alpha = (110 * f * f * shape).toInt()
            c.drawLine(past[i - 1].x, past[i - 1].y, past[i].x, past[i].y, p)
        }
        if (since < .62f) {
            for (ring in 0..1) {
                val t = ((since - ring * .1f) / .5f).coerceIn(0f, 1f)
                if (t <= 0f) continue
                p.strokeWidth = 3 * u * (1 - t) + .5f
                p.color = if (ring == 0) Color.WHITE else (if (dev.mufasaxz.freefall.control.NeuralCore.chosen) 0xffff7a5c else 0xffb69bff).toInt()
                p.alpha = (230 * (1 - t)).toInt()
                c.drawCircle(at.x, at.y, (6 + 25 * t) * u, p)
            }
        }
        c.translate(at.x, at.y)
        if (shape < 1f) {
            val size = 58 * u * (1 - .62f * shape)
            c.save()
            // Blu leans into the corner that becomes the tip.
            c.rotate(-32f * shape)
            c.saveLayerAlpha(
                -size,
                -size,
                size,
                size,
                (255 * (1 - Arrival.ease((shape - .45f) / .5f))).roundToInt(),
            )
            figure.pose.reset()
            figure.pose.stretch = .22f * sin(PI.toFloat() * shape)
            figure.draw(c, 12 * u * shape, 14 * u * shape, size)
            c.restore()
            c.restore()
        }
        if (shape > .5f) {
            val dip = if (since < .24f) .17f * sin(PI.toFloat() * since / .24f) else 0f
            val s = u * 1.12f * (.55f + .45f * Arrival.ease((shape - .5f) / .5f)) * (1 - dip)
            c.scale(s, s)
            PointerArt.draw(c, p, if ((now - born) % 2600 > 2480) .15f else 1f)
        }
        c.restore()
        if (going && back >= 1f) {
            android.os.Handler(android.os.Looper.getMainLooper()).post(gone)
            return
        }
        val moving = shape < 1f || since < .7f || going || now - left < length + 180
        if (ValueAnimator.areAnimatorsEnabled()) {
            // At rest only the blink changes, so leave the frames to the app underneath.
            if (moving) postInvalidateOnAnimation() else postInvalidateDelayed(90)
        }
        else if (leaving != 0L) postDelayed(gone, 400)
    }
}

/** Blu as a pointer. The tip is the origin and everything hangs below it. */
internal object PointerArt {
    private val arrow =
        Path().apply {
            moveTo(0f, 0f)
            lineTo(4f, 32f)
            quadTo(4.8f, 36f, 8.2f, 33.2f)
            lineTo(13.2f, 28.4f)
            quadTo(15f, 26.8f, 17.6f, 26.6f)
            lineTo(25f, 26f)
            quadTo(29.6f, 25.4f, 26.4f, 22f)
            close()
        }
    private val skin =
        LinearGradient(0f, 0f, 20f, 34f, 0xffeadcff.toInt(), 0xff8f63dc.toInt(), Shader.TileMode.CLAMP)
    private val molten =
        LinearGradient(0f, 0f, 20f, 34f, 0xffff7a50.toInt(), 0xff8a0f0e.toInt(), Shader.TileMode.CLAMP)

    fun draw(c: Canvas, p: Paint, blink: Float) {
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeJoin = Paint.Join.ROUND
        p.color = 0x40000000
        p.strokeWidth = 7f
        c.drawPath(arrow, p)
        p.color = Color.WHITE
        p.strokeWidth = 4.4f
        c.drawPath(arrow, p)
        p.style = Paint.Style.FILL
        val ultron = dev.mufasaxz.freefall.control.NeuralCore.chosen
        p.shader = if (ultron) molten else skin
        c.drawPath(arrow, p)
        p.shader = null
        if (ultron) return
        // The pointer keeps Blu's face.
        p.color = 0xff1c1230.toInt()
        for (x in floatArrayOf(8.6f, 15.6f))
            c.drawOval(x - 2f, 19f - 2.5f * blink, x + 2f, 19f + 2.5f * blink, p)
        p.color = Color.WHITE
        if (blink == 1f) for (x in floatArrayOf(9.3f, 16.3f)) c.drawCircle(x, 18.1f, .75f, p)
        p.color = 0x66ff8fb6
        c.drawCircle(6.6f, 22.8f, 1.5f, p)
        c.drawCircle(18.2f, 22.6f, 1.5f, p)
    }
}
