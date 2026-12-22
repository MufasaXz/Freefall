package dev.mufasaxz.skydive

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/** Elapsed time, in seconds, keeps the same beats on 60, 90 and 120 Hz displays. */
internal object Arrival {
    fun ease(t: Float): Float {
        val f = t.coerceIn(0f, 1f)
        return f * f * (3f - 2f * f)
    }

    fun rise(t: Float): Float {
        val u = (t - .46f).coerceAtLeast(0f)
        return 1 - exp(-5.25f * u) * (cos(7.7f * u) + .682f * sin(7.7f * u))
    }

    fun blink(t: Float): Float {
        val offset = abs((t + 1.88f) % 3.18f - 3.04f)
        return .10f + .90f * ease((offset - .028f) / .09f)
    }
}

/** A little sky rabbit. The stage and the launcher use the same pieces of artwork. */
class BluIntro @JvmOverloads constructor(c: Context, private val greeting: Boolean = true) :
    View(c) {
    private fun part(id: Int) =
        requireNotNull(androidx.appcompat.content.res.AppCompatResources.getDrawable(context, id))
            .mutate()

    private val shell = part(dev.freedive.R.drawable.blu_shell)
    private val eyes = part(dev.freedive.R.drawable.blu_eyes)
    private val smile = part(dev.freedive.R.drawable.blu_smile)
    private val wink = part(dev.freedive.R.drawable.blu_wink)
    private val left = part(dev.freedive.R.drawable.blu_ear)
    private val right = part(dev.freedive.R.drawable.blu_other_ear)
    private val body = part(dev.freedive.R.drawable.blu_body)
    private val scarf = part(dev.freedive.R.drawable.blu_scarf)
    private val pieces = listOf(scarf, body, left, right, shell, smile, eyes, wink)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sky = c.applicationContext as Sky
    private val dark = greeting || c.palette().dark
    private val ink = if (dark) 0xffcadfff.toInt() else 0xff316899.toInt()
    private val gold = if (dark) 0xffffdc89.toInt() else 0xffbc6011.toInt()
    private val star =
        Path().apply {
            moveTo(0f, -1f)
            quadTo(.1f, -.12f, .79f, 0f)
            quadTo(.1f, .1f, 0f, 1f)
            quadTo(-.1f, .12f, -.79f, 0f)
            quadTo(-.1f, -.12f, 0f, -1f)
        }
    private val glints =
        floatArrayOf(
            -.64f,
            -.49f,
            .57f,
            -.58f,
            .76f,
            .1f,
            -.66f,
            .23f,
            -.14f,
            -.67f,
            .49f,
            .59f,
            -.53f,
            .54f,
        )
    private val trail = Path()
    private val leader = PathMeasure()
    private val trace = Path()
    private val dash = DashPathEffect(floatArrayOf(.025f, .029f), 0f)
    private val halo = RadialGradient(0f, 0f, .86f, 0x714f9aff, 0x004f83ee, Shader.TileMode.CLAMP)
    private var start = -1L
    private var tapped = -20f
    private var gaze = 0f
    private var gazeY = 0f
    private var target = 0f
    private var targetY = 0f
    private var last = 0f
    private var amplitude = 0f
    private var pressedAt = 0L
    var live = false
    var typing = false

    init {
        contentDescription = "Make Blu hop"
        isFocusable = true
        isClickable = true
    }

    override fun performClick(): Boolean {
        super.performClick()
        tapped = elapsed()
        invalidate()
        return true
    }

    private fun elapsed() = (SystemClock.uptimeMillis() - start) / 1000f

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (
            event.actionMasked == android.view.MotionEvent.ACTION_DOWN ||
                event.actionMasked == android.view.MotionEvent.ACTION_MOVE
        ) {
            target = (event.x / width.coerceAtLeast(1) * 2 - 1).coerceIn(-1f, 1f)
            targetY = (event.y / height.coerceAtLeast(1) * 2 - 1).coerceIn(-1f, 1f)
            pressedAt = SystemClock.uptimeMillis()
        }
        return super.onTouchEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val side = min(w, h).coerceAtLeast(2) / 2
        for (p in pieces) p.setBounds(-side, -side, side, side)
        trail.reset()
        trail.moveTo(-1.22f, .43f)
        trail.cubicTo(-.87f, .56f, -.53f, .49f, -.5f, .28f)
        trail.cubicTo(-.47f, .09f, -.74f, .14f, -.64f, .34f)
        trail.cubicTo(-.54f, .52f, -.20f, .32f, .02f, .03f)
        leader.setPath(trail, false)
    }

    override fun onDraw(canvas: Canvas) {
        if (start < 0) start = SystemClock.uptimeMillis()
        val animate = ValueAnimator.areAnimatorsEnabled()
        val seconds = if (animate) elapsed() else 2.25f
        val dt = (seconds - last).coerceIn(0f, .075f)
        last = seconds
        val t = if (greeting) seconds else seconds + 2f
        val pop = if (animate) Arrival.rise(t) else 1f
        val hop =
            if (animate) sin(PI.toFloat() * ((seconds - tapped) / .74f).coerceIn(0f, 1f)) else 0f
        val drift = sin(seconds * 2.14f)
        val s = min(width * (if (greeting) .68f else .61f), height * .79f)
        if (s <= 0) return
        val looking = SystemClock.uptimeMillis() - pressedAt < 1400
        val k = 1 - exp(-dt * 10)
        gaze += ((if (looking) target else .28f * sin(seconds * 1.44f)) - gaze) * k
        gazeY += ((if (looking) targetY else if (typing) .86f else 0f) - gazeY) * k
        amplitude += ((if (live) sky.level else 0f) - amplitude) * k
        val lift = .036f * drift - .105f * hop
        val arrive = Arrival.ease((t - .15f) / .72f)
        canvas.save()
        canvas.translate(width * .5f, height * .52f)
        canvas.scale(s, s)
        if (dark) {
            paint.shader = halo
            paint.alpha = (arrive * (182 + 70 * amplitude)).toInt()
            canvas.drawCircle(0f, 0f, .9f, paint)
            paint.shader = null
        }
        for (i in glints.indices step 2) {
            val shimmer =
                (.78f + .22f * cos(t * 2.3f + i * 1.4f)) * Arrival.ease((t - i * .024f) / .8f)
            val size = if (i % 6 == 0) .051f else .026f
            canvas.save()
            canvas.translate(glints[i], glints[i + 1] * .83f + .016f * sin(t + i))
            canvas.scale(size * shimmer, size * shimmer)
            canvas.rotate(12 * sin(t + i))
            paint.color = if (i % 6 == 0) gold else ink
            paint.alpha = (shimmer * 245).toInt()
            canvas.drawPath(star, paint)
            canvas.restore()
        }
        if (greeting && t < 2.45f) {
            paint.style = Paint.Style.STROKE
            paint.color = ink
            paint.alpha = (180 * (1 - Arrival.ease((t - 1.1f) / 1.3f))).toInt()
            paint.strokeWidth = .008f
            paint.strokeCap = Paint.Cap.ROUND
            paint.pathEffect = dash
            trace.rewind()
            leader.getSegment(0f, leader.length * Arrival.ease(t / .82f), trace, true)
            canvas.drawPath(trace, paint)
            paint.pathEffect = null
            paint.style = Paint.Style.FILL
        }
        if (live) {
            paint.color = ink
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = .023f
            for (side in -1..1 step 2) for (i in 0..3) {
                val x = side * (.52f + .049f * i)
                val y = .018f + (.045f + amplitude * .13f) * (.5f + .5f * sin(t * 7 - i * 1.8f))
                canvas.drawLine(x, -y, x, y, paint)
            }
        }
        paint.color = if (dark) 0x39040825 else 0x25395370
        val shadow = arrive * (.22f + lift * .45f)
        canvas.drawOval(-shadow, .442f, shadow, .487f, paint)
        canvas.translate(-.98f * (1 - arrive), lift + .36f * (1 - pop))
        val scale = (.72f + .28f * pop) / shell.bounds.right * .5f
        canvas.scale(scale, scale)
        val u = shell.bounds.right / 80f
        canvas.rotate(-26 * (1 - arrive) + 2.6f * sin(t * 1.8f) + 7f * hop + gaze * 4f)
        canvas.save()
        canvas.rotate(6 * sin(t * 3.3f) + hop * 16, -21 * u, 30 * u)
        scarf.draw(canvas)
        canvas.restore()
        body.draw(canvas)
        canvas.translate(0f, (1.15f * sin(t * 2.14f - .8f) - 3 * amplitude - 1.6f * hop) * u)
        val wing = 6 * sin(t * 2.2f - .58f) + hop * 22 + 9 * amplitude
        canvas.save()
        canvas.rotate(wing, -34 * u, -26 * u)
        left.draw(canvas)
        canvas.restore()
        canvas.save()
        canvas.rotate(-wing, 34 * u, -26 * u)
        right.draw(canvas)
        canvas.restore()
        shell.draw(canvas)
        canvas.translate(3.1f * u * gaze, 2.3f * u * gazeY)
        smile.draw(canvas)
        if (hop > .35f) wink.draw(canvas)
        else {
            canvas.scale(1f, if (animate) Arrival.blink(t) else 1f, 0f, -5f * u)
            eyes.draw(canvas)
        }
        canvas.restore()
        if (animate && isShown && windowVisibility == VISIBLE) postInvalidateOnAnimation()
    }
}
