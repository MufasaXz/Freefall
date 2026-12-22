package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import dev.mufasaxz.freefall.control.BluFigure
import dev.mufasaxz.freefall.control.BluPose.Move
import kotlin.math.*

/** All keyframes use elapsed seconds. The display supplies the frame cadence. */
internal object Arrival {
    fun ease(t: Float): Float {
        val f = t.coerceIn(0f, 1f)
        return f * f * (3 - 2 * f)
    }

    fun rise(t: Float): Float {
        // The reference crests at frame 115, compresses on 140 and then drifts.
        val u = ((t - 1.325f) / .592f).coerceIn(0f, 1f)
        return (1 - (1 - u) * (1 - u)) * 1.125f - .145f * ease((t - 1.958f) / .367f) +
            .02f * ease((t - 2.325f) / .233f)
    }

    fun blink(t: Float): Float {
        val cycle = t % 13.4f
        val offset = minOf(abs(t - 2.33f), abs(cycle - 6.86f), abs(cycle - 11.42f))
        return .065f + .935f * ease((offset - .02f) / .092f)
    }
}

class BluIntro
@JvmOverloads
constructor(c: Context, private val greeting: Boolean = true, private val chat: Boolean = false) :
    View(c) {
    private val figure = BluFigure(c)
    private val scene by lazy { BluScene(context, figure) }
    private var activity: ActivityArt? = null
    private var copies = 1
    private var percent = -1
    private var sceneAt = 0f
    private var completedAt = 0f

    internal fun work(next: ActivityArt?, count: Int = 1, progress: Int = -1) {
        if (next != activity) {
            sceneAt = if (start < 0) 0f else elapsed()
            if (next != null) endPlay()
            isClickable = next == null
            if (next == null) contentDescription = "Tap Blu for another move"
        }
        if (next == ActivityArt.DOWNLOAD && progress == 100 && (activity != next || percent != 100))
            completedAt = if (start < 0) 0f else elapsed()
        activity = next
        copies = count.coerceIn(1, 2)
        percent = progress.coerceIn(-1, 100)
        invalidate()
    }

    private val previous = dev.mufasaxz.freefall.control.BluPose()
    private var moveIndex = -1
    private var lastFrame = -1f
    private var listening = 0f
    private var attention = 0f
    private var thought = 0f
    private val palette = c.palette()
    private val motion = TaskMotion(palette)
    internal var performing = false
        set(value) {
            if (field == value) return
            field = value
            if (value) endPlay()
            invalidate()
        }

    internal fun signal(event: PhoneSignal?) {
        if (event != null) endPlay()
        motion.signal(event, if (start < 0) 0f else elapsed())
        invalidate()
    }

    private val accent = palette.accent
    var thinking = false
        set(value) {
            field = value
            invalidate()
        }

    private var level = 0f
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = c.resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
        }
    private val orb =
        RadialGradient(
            -.13f,
            -.2f,
            .73f,
            0xfffff9ff.toInt(),
            0xffb29bdf.toInt(),
            Shader.TileMode.CLAMP,
        )
    private val floor =
        RadialGradient(0f, 0f, 1f, 0x80150338.toInt(), 0x00150338, Shader.TileMode.CLAMP)
    private val lens =
        RadialGradient(
            -.15f,
            -.4f,
            1.43f,
            intArrayOf(
                0xbaffffff.toInt(),
                0x60c4a9ff,
                0x3f5935ba,
                0x8e381666.toInt(),
                0xaacd94fc.toInt(),
            ),
            floatArrayOf(0f, .32f, .62f, .85f, 1f),
            Shader.TileMode.CLAMP,
        )
    private val rim =
        SweepGradient(
            0f,
            0f,
            intArrayOf(0x21ead7ff, 0xffedbbff.toInt(), 0x519080ff, 0xffd9ecff.toInt(), 0x21ead7ff),
            null,
        )

    private fun atmosphere(c: Canvas, x: Float, y: Float, t: Float, flight: Float) {
        val pulse = if (ValueAnimator.areAnimatorsEnabled()) sin(t * 2.3f) else 0f
        val emphasis = max(listening, thought * .57f)
        c.save()
        c.translate(x, y + size * .47f)
        c.scale(size * (.38f + .015f * pulse), size * .056f)
        paint.shader = floor
        paint.alpha = (flight * (1f - emphasis) * 180).toInt()
        c.drawCircle(0f, 0f, 1f, paint)
        c.restore()
        if (emphasis > .01f) {
            c.save()
            c.translate(x, y)
            val scale =
                min(height * .485f, size * (.56f + .015f * pulse + .04f * level)) *
                    (.79f + .21f * emphasis)
            c.scale(scale, scale)
            paint.shader = lens
            paint.alpha = (emphasis * flight * 224).toInt()
            c.drawCircle(0f, 0f, 1f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = .009f
            paint.shader = rim
            c.rotate(12f * t)
            c.drawCircle(0f, 0f, 1f, paint)
            paint.style = Paint.Style.FILL
            c.restore()
        }
        paint.alpha = 255
        paint.shader = null
    }

    private val sky = c.applicationContext as Sky
    private val density = resources.displayMetrics.density
    internal var timeline: (() -> Float)? = null
    private var start = -1L
    private var tapped = -20f
    private val tickle = Tickle()
    private var reactionStart = -20f
    internal var onReaction: ((String) -> Unit)? = null
    internal var line: Tickle.Line? = null
        private set

    private val followUp = Runnable { nextLine() }

    private fun nextLine() {
        if (!sky.unlocked || live || thinking || typing) {
            endPlay()
            return
        }
        line = tickle.next()
        line?.let {
            reactionStart = elapsed()
            contentDescription = it.words
            onReaction?.invoke(it.words)
            postDelayed(followUp, it.millis)
        }
            ?: run {
                tickle.finished(elapsed())
                contentDescription = if (lesson != 0) tip else "Tap Blu for another move"
            }
        invalidate()
    }

    internal fun endPlay() {
        tickle.reset()
        removeCallbacks(followUp)
        if (line != null) {
            line = null
            contentDescription = if (lesson != 0) tip else "Tap Blu for another move"
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        endPlay()
        super.onDetachedFromWindow()
    }

    private var look = 0f
    private var pressed = -2f
    private var touchX = 0f
    private var touchY = 0f
    private var lastTouch = -3f
    private var size = 0f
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

    private val captions =
        arrayOf(
            "Welcome to FreeFall",
            "I’m Blu. Just ask me.",
            "I can open a chat",
            "Or draw on your screen",
        )
    internal var lesson = 0
    internal var tip = ""

    // A handful of glints gathers into the sphere, then disperses on the first landing.
    private fun entrance(c: Canvas, age: Float) {
        if (age >= 2.2f) return
        val rise = Arrival.ease(age / 1.24f)
        val burst = Arrival.ease((age - .97f) / .79f)
        val alpha = Arrival.ease(age / .32f) * Arrival.ease((2.2f - age) / .84f)
        val cy = height * (.96f - .26f * rise)
        val cx = width * .5f
        paint.style = Paint.Style.FILL
        repeat(16) { i ->
            val a = 2 * PI.toFloat() * i / 16f + rise * 2.2f + burst * .48f
            val radius = size * (.53f + .07f * (i % 3)) * (1 - rise + .98f * burst)
            val x = cx + cos(a) * radius
            val y =
                cy +
                    sin(a) * radius * (.45f + .52f * burst) +
                    size * .13f * (1 - rise) * cos(i * 2f)
            paint.color = if (i % 3 == 0) 0xfff9dcff.toInt() else 0xffc5bfff.toInt()
            paint.alpha = (alpha * (.48f + .45f * sin(a * 2.4f + age * 4)) * 235f).toInt()
            val r = size * (.005f + .0025f * (i % 4))
            c.drawCircle(x, y, r, paint)
            if (i % 4 == 0) {
                c.drawOval(x - r * .44f, y - r * 3, x + r * .44f, y + r * 3, paint)
                c.drawOval(x - r * 2.5f, y - r * .35f, x + r * 2.5f, y + r * .35f, paint)
            }
        }
        paint.alpha = 255
    }

    init {
        contentDescription = "Tap Blu for another move"
        isFocusable = true
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        size =
            min(
                    w * (if (greeting) .555f else .51f),
                    h * (if (greeting) .53f else if (lesson != 0) .57f else .81f),
                )
                .coerceAtLeast(1f)
        figure.resize(size)
    }

    private fun elapsed() = timeline?.invoke() ?: ((SystemClock.uptimeMillis() - start) / 1000f)

    override fun performClick(): Boolean {
        super.performClick()
        if (start < 0) start = SystemClock.uptimeMillis()
        val now = elapsed()
        motion.signal(null, now)
        if (!live && !thinking && !typing && tickle.tap(now, line != null)) {
            if (line == null) {
                previous.blend(figure.pose, 1f)
                tapped = now
                nextLine()
            }
            return true
        }
        previous.blend(figure.pose, 1f)
        tapped = now
        moveIndex = (moveIndex + 1) % Move.entries.size
        invalidate()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (
            event.actionMasked == MotionEvent.ACTION_DOWN ||
                event.actionMasked == MotionEvent.ACTION_MOVE
        ) {
            pressed = elapsed()
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                lastTouch = pressed
                touchX = event.x
                touchY = event.y
            }
            look = (event.x / width.coerceAtLeast(1) * 2 - 1).coerceIn(-1f, 1f)
        }
        return super.onTouchEvent(event)
    }

    private fun gesture(age: Float, weight: Float) {
        val pose = figure.pose
        // Keep spontaneous gestures well apart, even after an interruption.
        val since = if (moveIndex < 0) age else age - tapped
        if (moveIndex >= 0 && since < 18f) {
            pose.play(Move.entries[moveIndex], since)
            return
        }
        if (greeting && moveIndex < 0) {
            pose.play(Move.WAVE, age - 1.91f)
            if (age > 18f) pose.play(Move.BOW, (age - 18f) % 23f, .65f)
            return
        }
        if (lesson != 0 && moveIndex < 0 && age < 3f) {
            pose.play(
                when (lesson) {
                    1 -> Move.WINK
                    2 -> Move.WAVE
                    else -> Move.BOW
                },
                age - .42f,
                .65f,
            )
            return
        }
        val time = since - 18f
        if (time >= 0f && weight > 0f) {
            val slot = (time / 21f).toInt()
            if (slot % 5 == 1 || slot % 5 == 3) {
                val beat =
                    sin(PI.toFloat() * ((time % 21f) / 2.65f).coerceIn(0f, 1f)).coerceAtLeast(0f) *
                        weight
                pose.roll += beat * (if (slot % 5 == 1) 7f else -7f)
                pose.gazeX += beat * (if (slot % 5 == 1) 5f else -4f)
                pose.grin += beat * .5f
                if (slot % 5 == 1) pose.rightY -= beat * 36
                else {
                    pose.leftY -= beat * 27
                    pose.leftX += beat * 13
                }
                return
            }
            val index = (moveIndex + 1 + slot) % Move.entries.size
            pose.play(Move.entries[index], time % 21f, weight * .83f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (start < 0) start = SystemClock.uptimeMillis()
        val animate = ValueAnimator.areAnimatorsEnabled()
        if (line != null && (live || thinking || typing)) endPlay()
        val reaction = line
        val reactionAge = if (animate) elapsed() - reactionStart else .44f
        val age = if (animate) elapsed() else 3.7f
        val t =
            when {
                greeting -> age + .78f
                chat -> 1.34f + age + .52f * minOf(age, 1f)
                else -> age + 3.66f
            }
        if (animate && isShown) postInvalidateOnAnimation()
        activity?.let { act ->
            val running = if (animate) max(0f, age - sceneAt) else 1.1f
            val appear = Arrival.ease(running / .28f)
            canvas.save()
            canvas.translate(0f, height * .045f * (1 - appear))
            canvas.scale(.94f + .06f * appear, .94f + .06f * appear, width * .5f, height * .5f)
            scene.draw(
                canvas,
                act,
                running,
                width,
                height,
                copies,
                percent,
                if (animate) max(0f, age - completedAt) else 1.3f,
            )
            canvas.restore()
            return
        }
        if (greeting && animate) entrance(canvas, age)
        if (t < 1.325f) return
        val travel = Arrival.rise(t)
        val flight = Arrival.ease((t - 1.56f) / .246f)
        val emerge = Arrival.ease((t - 1.35f) / .088f)
        val spring = exp(-((t - 1.675f) * 12).pow(2))
        val dip = exp(-((t - 2.33f) * 10).pow(2))
        val step = if (lastFrame < 0) 1f else (age - lastFrame).coerceIn(0f, .1f)
        lastFrame = age
        val ease = if (animate) 1 - exp(-step * 10f) else 1f
        listening += ((if (live) 1f else 0f) - listening) * ease
        thought += ((if (thinking) 1f else 0f) - thought) * ease
        attention += ((if (typing) 1f else 0f) - attention) * ease
        level += ((if (animate && live) sky.level.coerceIn(0f, 1f) else 0f) - level) * ease
        motion.frame(age, step, performing, animate)
        val x = width * .5f + size * (.009f * sin(t * .94f) + motion.shift)
        val y =
            height * (if (greeting) .695f else if (lesson != 0) .649f else .504f) +
                (1 - travel) * (if (greeting) height * .72f + size * .82f else height * .51f) +
                size * .014f * sin(t * 1.68f)
        val scale = (.43f + .57f * flight + level * .035f) * motion.scale
        if (flight < 1) {
            canvas.save()
            canvas.translate(x, y)
            val orbSize = size * (.395f + .48f * flight)
            val squash = .15f * exp(-((t - 1.52f) * 15).pow(2)) - .15f * spring
            canvas.scale(orbSize * (1 + squash * .6f), orbSize * (1 - squash))
            paint.shader = orb
            paint.alpha = ((1 - flight) * emerge * 255).toInt()
            canvas.drawCircle(0f, 0f, .46f, paint)
            paint.shader = null
            canvas.restore()
        }
        if (flight > 0f) {
            val pose = figure.pose
            pose.reset()
            if (animate) {
                val touch = 1 - Arrival.ease((age - pressed - .74f) / .6f)
                val glance = t % 16.5f
                val idle =
                    .08f * sin(t * .95f) +
                        .35f *
                            Arrival.ease((glance - 5f) / .25f) *
                            Arrival.ease((6.3f - glance) / .42f) -
                        .31f *
                            Arrival.ease((glance - 11f) / .29f) *
                            Arrival.ease((12.4f - glance) / .36f)
                val head = idle * (1 - touch) + look * touch
                val turn = .95f + (head - .95f) * Arrival.ease((t - 1.75f) / .65f)
                pose.gazeX = turn * 14f
                pose.gazeY = sin(t * 1.5f) * 1.25f
                pose.roll = -turn * 4.6f + 1.25f * sin(t * 1.32f)
                pose.stretch = .16f * spring - .09f * dip + .012f * sin(t * 1.68f)
                pose.openLeft = Arrival.blink(t) * Arrival.ease((flight - .28f) / .63f)
                pose.openRight = pose.openLeft
                pose.leftY -= 1.7f * sin(t * 1.68f - .53f)
                pose.rightY -= 1.7f * sin(t * 1.68f - .82f)
                // Arms trail the upward motion, then float out as the body settles.
                pose.leftX += 22 * spring - 17 * dip
                pose.rightX += 17 * dip - 22 * spring
                pose.leftY -= 22 * dip
                pose.rightY -= 22 * dip
            }
            pose.gazeY += 7 * attention
            pose.listen(level, listening)
            pose.think(t, thought)
            pose.roll += 2.8f * listening * sin(t * 4)
            pose.rightY -= 3 * listening * sin(t * 4)
            if (reaction != null) {
                pose.react(reaction.reaction, reactionAge, reaction.millis / 1000f)
                if (animate && age - tapped < .2f)
                    pose.blend(previous, 1 - Arrival.ease((age - tapped) / .2f))
            } else if (animate && !motion.visible) {
                gesture(age, 1 - maxOf(thought, listening, attention))
                if (age - tapped < .22f)
                    pose.blend(previous, 1 - Arrival.ease((age - tapped) / .22f))
            }
            if (motion.visible) motion.pose(pose, age)
            if (chat || greeting) atmosphere(canvas, x, y, t, flight)
            if (animate && lesson != 0 && age < 1.7f) orbit(canvas, x, y, age)
            figure.draw(canvas, x, y, size * scale * (1f - .075f * listening), flight)
            motion.draw(canvas, age, x, y, size * flight)
            if (!motion.visible && (listening > .01f || thought > .01f)) signals(canvas, t, x, y)
        }
        if (animate && age - lastTouch in 0f..0.82f) touchRipple(canvas, age - lastTouch)
        if (reaction != null) bubble(canvas, reactionAge, x, y - size * .53f, reaction)
        else if (greeting && t >= 2.72f) bubble(canvas, t, x, y - size * .57f)
        else if (lesson != 0 && tip.isNotBlank()) bubble(canvas, age, x, y - size * .54f)
    }

    // A single sweep as a step arrives. The dots settle before the narration finishes.
    private fun orbit(canvas: Canvas, x: Float, y: Float, t: Float) {
        paint.style = Paint.Style.FILL
        paint.color = accent
        repeat(18) { i ->
            val beat = (t - .026f * i) / 1.12f
            if (beat <= 0f || beat >= 1f) return@repeat
            val travel = Arrival.ease(beat)
            val pulse = sin(PI.toFloat() * beat)
            val angle = travel * 4.82f + lesson * 1.70f
            val radius = size * (.37f + .40f * pulse)
            val dx = radius * cos(angle)
            val dy = radius * .46f * sin(angle) - .19f * dx
            paint.alpha = (202 * pulse * (1 - i * .044f)).toInt()
            canvas.drawCircle(x + dx, y + dy, size * (.022f - i * .00084f) * pulse, paint)
        }
        paint.alpha = 255
    }

    private fun touchRipple(canvas: Canvas, time: Float) {
        paint.style = Paint.Style.FILL
        repeat(11) { i ->
            val u = ((time - i % 4 * .023f) / .74f).coerceIn(0f, 1f)
            val pulse = sin(u * PI.toFloat()).coerceAtLeast(0f)
            val angle = i * 2.4f + .52f * u
            val distance = density * (34f + i % 5 * 6) * (1 - (1 - u) * (1 - u))
            paint.color = if (i % 3 == 0) Color.WHITE else accent
            paint.alpha = (pulse * 223f).toInt()
            canvas.drawCircle(
                touchX + cos(angle) * distance,
                touchY + sin(angle) * distance - density * 13 * u,
                density * (2f + i % 3 * .65f) * pulse,
                paint,
            )
        }
        paint.alpha = 255
    }

    private fun signals(canvas: Canvas, t: Float, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(size / 160f, size / 160f)
        paint.color = accent
        if (listening > .01f) {
            paint.strokeCap = Paint.Cap.ROUND
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3.5f
            repeat(3) { i ->
                val wave = .5f + .5f * sin(t * 6 - i * 1.2f)
                val radius = 22f + i * 9 + wave * 1.5f + level * 3
                paint.alpha = ((95 + 130 * wave) * listening).toInt()
                canvas.drawArc(
                    67 - radius,
                    1 - radius,
                    67 + radius,
                    1 + radius,
                    -31f,
                    56f,
                    false,
                    paint,
                )
            }
            paint.style = Paint.Style.FILL
        }
        if (thought > .01f) {
            repeat(3) { i ->
                val up = .5f + .5f * sin(t * 5 - i * 1.35f)
                paint.alpha = ((116 + 130 * up) * thought).toInt()
                canvas.drawCircle(55 + i * 14f, -52f - 5 * up - 3 * i, 3.6f + 1.6f * up, paint)
            }
        }
        canvas.restore()
    }

    private fun bubble(c: Canvas, t: Float, x: Float, y: Float, reaction: Tickle.Line? = null) {
        val beat =
            if (reaction != null) t
            else if (greeting) (t - 2.72f) % (captions.size * 4.5f)
            else (t - .22f).coerceAtLeast(0f)
        val i = (beat / 4.5f).toInt().coerceIn(captions.indices)
        val begin = if (greeting) i * 4.5f else 0f
        val words = reaction?.words ?: if (greeting) captions[i] else tip
        val a =
            if (reaction != null)
                Arrival.ease(t / .15f) * Arrival.ease((reaction.millis / 1000f - t) / .18f)
            else
                Arrival.ease((beat - begin) / .36f) *
                    (if (greeting) Arrival.ease((begin + 4.5f - beat) / .28f) else 1f)
        paint.textSize = 13.5f * density
        val available = width - 32 * density
        if (paint.measureText(words) > available)
            paint.textSize *= available.coerceAtLeast(1f) / paint.measureText(words)
        val w = paint.measureText(words) + density * 27
        val h = 34 * density
        val cx =
            if (reaction == null && greeting && w < width)
                (x - size * .22f).coerceIn(w / 2, width - w / 2f)
            else width * .5f
        c.save()
        c.translate(cx, maxOf(h * .55f, y - h * .67f))
        val pop = .87f + .13f * a + .033f * exp(-((beat - begin - .39f) * 14).pow(2))
        c.scale(pop, pop)
        paint.color = 0xff808edb.toInt()
        paint.alpha = (a * 60).toInt()
        c.drawCircle(0f, h * .68f, density * 3.5f, paint)
        c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, h * .47f, h * .47f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * .9f
        paint.color = 0xffdbdbff.toInt()
        paint.alpha = (a * 46).toInt()
        c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, h * .47f, h * .47f, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (greeting || chat && palette.dark) Color.WHITE else accent
        paint.alpha = (a * 255).toInt()
        c.drawText(words, 0f, -(paint.ascent() + paint.descent()) * .5f, paint)
        c.restore()
    }
}
