package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import dev.mufasaxz.freefall.control.BluFigure
import dev.mufasaxz.freefall.control.BluPose.Move
import dev.mufasaxz.freefall.control.CoreMood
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

    /** Seconds of the opening that pass before anything is visible. */
    const val LEAD = .78f
    const val LIGHT_ENDS = 3.2f

    // Measured at 60 frames a second. Height is a fraction of the window above the resting place.
    private val height =
        Track(
            1.3f, -.43f, 1.4f, -.385f, 1.5f, -.252f, 1.55f, -.22f, 1.6f, -.154f, 1.65f, -.092f,
            1.7f, -.034f, 1.75f, .015f, 1.8f, .047f, 1.85f, .069f, 1.92f, .079f, 2f, .08f,
            2.07f, .074f, 2.13f, .065f, 2.2f, .049f, 2.27f, .024f, 2.33f, -.003f, 2.43f, -.009f,
            2.53f, -.005f, 2.65f, 0f,
        )
    private val girth =
        Track(1.3f, .42f, 1.5f, .45f, 1.6f, .46f, 1.65f, .5f, 1.7f, .62f, 1.75f, .77f, 1.8f, .88f,
            1.85f, .94f, 1.93f, .97f, 2.2f, .98f, 2.65f, 1f)
    private val stretch =
        Track(1.5f, -.05f, 1.6f, -.07f, 1.65f, 0f, 1.71f, .13f, 1.79f, .17f, 1.88f, .11f, 1.96f, 0f,
            2.05f, .05f, 2.25f, .02f, 2.4f, -.085f, 2.52f, -.035f, 2.65f, .01f, 2.85f, 0f)

    fun climb(t: Float) = height.at(t)

    fun girth(t: Float) = girth.at(t)

    fun stretch(t: Float) = stretch.at(t)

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
            if (next == null) contentDescription = idleHint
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

    private val drift = Matrix()
    private val gleam =
        RadialGradient(
            0f,
            0f,
            .72f,
            intArrayOf(0xd9fff4ff.toInt(), 0x80d3b4ff.toInt(), 0x00b48cff),
            floatArrayOf(0f, .42f, 1f),
            Shader.TileMode.CLAMP,
        )

    private val dial = RectF()

    /** Ultron sits inside a slow ring of ticks. A bright arc races round while it thinks. */
    private fun dial(c: Canvas, x: Float, y: Float, t: Float, flight: Float) {
        val r = min(size * .6f, min(width, height) * .47f) * (1 + .03f * level * listening)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = accent
        paint.strokeWidth = 1.4f * density
        val turn = if (ValueAnimator.areAnimatorsEnabled()) t * 4f else 0f
        paint.alpha = ((62 + 120 * max(listening, thought)) * flight).toInt()
        repeat(120) { i ->
            val a = Math.toRadians((i * 3f + turn).toDouble())
            val inner = r * if (i % 10 == 0) .955f else .978f
            c.drawLine(x + cos(a).toFloat() * inner, y + sin(a).toFloat() * inner, x + cos(a).toFloat() * r, y + sin(a).toFloat() * r, paint)
        }
        if (thought > .01f) {
            dial.set(x - r * .92f, y - r * .92f, x + r * .92f, y + r * .92f)
            paint.color = 0xffff9a5a.toInt()
            paint.alpha = (235 * thought * flight).toInt()
            paint.strokeWidth = 2.4f * density
            paint.strokeCap = Paint.Cap.ROUND
            c.drawArc(dial, t * 277f % 360f, 42f, false, paint)
            paint.strokeCap = Paint.Cap.BUTT
        }
        paint.style = Paint.Style.FILL
        paint.alpha = 255
    }

    private fun atmosphere(c: Canvas, x: Float, y: Float, t: Float, flight: Float) {
        if (palette == Palette.ULTRON) return dial(c, x, y, t, flight)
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
            if (ValueAnimator.areAnimatorsEnabled()) {
                // A soft light drifts inside the sphere and brightens with the voice.
                drift.setTranslate(.42f * sin(t * .83f), -.12f + .3f * cos(t * .61f))
                gleam.setLocalMatrix(drift)
                paint.shader = gleam
                paint.alpha = (emphasis * flight * (120 + 120 * level)).toInt()
                c.drawCircle(0f, 0f, 1f, paint)
                paint.alpha = (emphasis * flight * 224).toInt()
            }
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
    private val idleHint = sky.named("Tap Blu for another move")
    internal var timeline: (() -> Float)? = null
    private var start = -1L
    private var tapped = -20f
    private val tickle by lazy { Tickle(figure.machine) }
    /** How far his face is out while he talks. */
    private var talking = 0f
    private var reactionStart = -20f
    internal var onReaction: ((String) -> Unit)? = null
    internal var line: Tickle.Line? = null
        private set

    /** Set by the page, which has a voice of its own for guidance. */
    internal var activityTalks: () -> Boolean = { false }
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
                contentDescription = if (lesson != 0) tip else idleHint
            }
        invalidate()
    }

    internal fun endPlay() {
        tickle.reset()
        removeCallbacks(followUp)
        if (line != null) {
            line = null
            contentDescription = if (lesson != 0) tip else idleHint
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
    private var holding = false
    private var released = -3f
    private var fingerX = 0f
    private var fingerY = 0f
    private var press = 0f

    /** Blu squishes under a finger, reaches for it, then wobbles like jelly when it lifts. */
    private fun squish(pose: dev.mufasaxz.freefall.control.BluPose, age: Float, x: Float, y: Float) {
        if (figure.machine) {
            // Nothing about him is soft. The grains draw back from the finger instead.
            val r = (size * .45f).coerceAtLeast(1f)
            pose.core.press = press
            pose.core.touchX = (fingerX - x) / r
            pose.core.touchY = (fingerY - y) / r
            return
        }
        val since = age - released
        if (!holding && since in 0f..1.1f)
            pose.stretch += .1f * exp(-4.6f * since) * sin(since * 19f)
        if (press < .01f || size <= 0f) return
        val u = (80f + (fingerX - x) * 160f / size).coerceIn(4f, 156f)
        val v = (80f + (fingerY - y) * 160f / size).coerceIn(26f, 128f)
        pose.stretch -= .1f * press
        pose.roll += (u - 80f) * .07f * press
        pose.gazeX += ((u - 80f) * .16f - pose.gazeX) * press * .8f
        pose.gazeY += ((v - 70f) * .13f - pose.gazeY) * press * .8f
        pose.grin += (.6f - pose.grin).coerceAtLeast(0f) * press
        if (u >= 80f) {
            pose.rightX += (u + 6 - pose.rightX) * press * .85f
            pose.rightY += (v + 5 - pose.rightY) * press * .85f
        } else {
            pose.leftX += (u - 6 - pose.leftX) * press * .85f
            pose.leftY += (v + 5 - pose.leftY) * press * .85f
        }
    }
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
            sky.named("I’m Blu. Just ask me."),
            "I can open a chat",
            "Or draw on your screen",
        )
    internal var lesson = 0
    internal var tip = ""
    private val stage = SetupStage(palette)

    /** Rebuilding a setup page after a choice carries on from where [other] was. */
    internal fun carryOn(other: BluIntro) {
        start = other.start
        stage.kick(elapsed())
    }

    init {
        contentDescription = idleHint
        isFocusable = true
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        size =
            min(
                    w * (if (greeting) .555f else if (lesson != 0) .42f else .51f),
                    h * (if (greeting) .53f else if (lesson != 0) .57f else .81f),
                )
                .coerceAtLeast(1f)
        figure.resize(size)
    }

    private fun elapsed() = timeline?.invoke() ?: ((frameTime() - start) / 1000f)

    override fun performClick(): Boolean {
        super.performClick()
        if (start < 0) start = frameTime()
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
            holding = true
            fingerX = event.x
            fingerY = event.y
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                lastTouch = pressed
                stage.kick(pressed, event.x / width.coerceAtLeast(1) * 2 - 1)
                touchX = event.x
                touchY = event.y
            }
            look = (event.x / width.coerceAtLeast(1) * 2 - 1).coerceIn(-1f, 1f)
        }
        if (
            event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            holding = false
            released = elapsed()
        }
        return super.onTouchEvent(event)
    }

    /** The machine never rests for long. A tap brings his next move at once. */
    private fun restless(since: Float, weight: Float) {
        val acts = CoreMood.Act.entries
        val core = figure.pose.core
        if (moveIndex >= 0 && since < acts[moveIndex % acts.size].seconds) return core.play(acts[moveIndex % acts.size], since)
        if (moveIndex < 0 && greeting && since < 6f) return core.play(CoreMood.Act.GLARE, since - 1.9f)
        val time = since - 7f
        if (time > 0f) core.play(acts[((time / 10f).toInt() * 3 + moveIndex + 1) % acts.size], time % 10f, weight)
    }

    private fun gesture(age: Float, weight: Float) {
        val pose = figure.pose
        // Keep spontaneous gestures well apart, even after an interruption.
        val since = if (moveIndex < 0) age else age - tapped
        if (figure.machine) return restless(since, weight)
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
        if (start < 0) start = frameTime()
        val animate = ValueAnimator.areAnimatorsEnabled()
        if (line != null && (live || thinking || typing)) endPlay()
        val reaction = line
        val reactionAge = if (animate) elapsed() - reactionStart else .44f
        val age = if (animate) elapsed() else 3.7f
        val t =
            when {
                greeting -> age + Arrival.LEAD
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
        if (t < (if (greeting) 1.34f else 1.325f)) return
        val travel = Arrival.rise(t)
        val flight =
            if (greeting) Arrival.ease((t - 1.62f) / .13f) else Arrival.ease((t - 1.56f) / .246f)
        val emerge = Arrival.ease((t - 1.35f) / (if (greeting) .13f else .088f))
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
                (if (greeting) -Arrival.climb(t) * rootView.height.coerceAtLeast(height)
                else (1 - travel) * height * .51f) +
                size * .014f * sin(t * 1.68f)
        val scale =
            ((if (greeting) Arrival.girth(t) else .43f + .57f * flight) + level * .035f) *
                motion.scale
        if (flight < 1) {
            canvas.save()
            canvas.translate(x, y)
            val orbSize =
                if (greeting) size * .87f * Arrival.girth(t) * (1 - .3f * flight) else size * (.395f + .48f * flight)
            val squash =
                if (greeting) -Arrival.stretch(t)
                else .15f * exp(-((t - 1.52f) * 15).pow(2)) - .15f * spring
            canvas.scale(orbSize * (1 + squash * .6f), orbSize * (1 - squash))
            paint.shader = orb
            // Stay solid beneath Blu until the body covers the sphere.
            val cover = if (greeting) 1 - Arrival.ease((flight - .8f) / .2f) else 1 - flight
            paint.alpha = (cover * emerge * 255).toInt()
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
                pose.stretch =
                    (if (greeting) Arrival.stretch(t) else .16f * spring - .09f * dip) +
                        .012f * sin(t * 1.68f)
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
                if (figure.machine) pose.core.threaten(reaction.reaction.ordinal, reactionAge, reaction.millis / 1000f)
                else pose.react(reaction.reaction, reactionAge, reaction.millis / 1000f)
                if (animate && age - tapped < .2f)
                    pose.blend(previous, 1 - Arrival.ease((age - tapped) / .2f))
            } else if (animate && !motion.visible) {
                gesture(age, 1 - maxOf(thought, listening, attention))
                if (age - tapped < .22f)
                    pose.blend(previous, 1 - Arrival.ease((age - tapped) / .22f))
            }
            if (figure.machine) {
                // His face stays out from one line to the next and only falls apart after the last.
                val speaks = reaction != null || sky.speaking || activityTalks()
                talking += ((if (speaks) 1f else 0f) - talking) * (if (animate) 1 - exp(-step * (if (speaks) 5f else 2.6f)) else 1f)
                val mood = pose.core
                if (talking > .01f) {
                    mood.mask = max(mood.mask, CoreMood.step(talking * 1.04f))
                    mood.anger = max(mood.anger, .25f * talking)
                    if (reaction == null) {
                        mood.jaw = max(mood.jaw, (if (speaks) talking else 0f) * CoreMood.speech(t))
                        mood.yaw += .1f * talking * sin(t * .7f)
                    }
                }
                mood.rings = max(mood.rings, .8f * thought)
            }
            press += ((if (holding) 1f else 0f) - press) * (if (animate) 1 - exp(-step * 16f) else 0f)
            if (animate && !motion.visible) squish(pose, age, x, y)
            if (motion.visible) motion.pose(pose, age)
            if (chat || greeting) atmosphere(canvas, x, y, t, flight)
            if (animate && lesson != 0 && age < 1.7f) orbit(canvas, x, y, age)
            val unit = size / 100
            if (lesson != 0) stage.draw(canvas, lesson, if (animate) age else 6f, x, y, unit, false, width / 2f)
            figure.draw(canvas, x, y, size * scale * (1f - .075f * listening), flight)
            if (lesson != 0) stage.draw(canvas, lesson, if (animate) age else 6f, x, y, unit, true, width / 2f)
            motion.draw(canvas, age, x, y, size * flight)
            if (!motion.visible && (listening > .01f || thought > .01f)) signals(canvas, t, x, y)
        }
        if (animate && age - lastTouch in 0f..0.82f) touchRipple(canvas, age - lastTouch)
        if (reaction != null) bubble(canvas, reactionAge, x, y - size * (if (figure.machine) .6f else .53f), reaction)
        else if (greeting && t >= BUBBLE) speech(canvas, t - BUBBLE, x, y - size * .57f)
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

    /** Splinters of light instead of Blu’s bubbles. */
    private fun splinters(canvas: Canvas, time: Float) {
        paint.strokeCap = Paint.Cap.ROUND
        repeat(14) { i ->
            val u = ((time - i % 4 * .018f) / .62f).coerceIn(0f, 1f)
            val pulse = (1 - u) * (1 - u)
            val angle = i * 2.4f
            val far = density * (22f + i % 5 * 9) * (1 - pulse)
            val long = density * (5f + i % 3 * 4) * (1 - u)
            paint.color = if (i % 3 == 0) 0xffffe0c4.toInt() else 0xffff5a34.toInt()
            paint.alpha = (235 * pulse).toInt()
            paint.strokeWidth = density * (1.1f + i % 2 * .7f)
            canvas.drawLine(touchX + cos(angle) * far, touchY + sin(angle) * far, touchX + cos(angle) * (far + long), touchY + sin(angle) * (far + long), paint)
        }
        paint.strokeCap = Paint.Cap.BUTT
        paint.alpha = 255
    }

    private fun touchRipple(canvas: Canvas, time: Float) {
        if (figure.machine) return splinters(canvas, time)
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

    private val soft = SoftText(density)

    /** One bubble opens from a dot, then changes width as each line gives way to the next. */
    private fun speech(c: Canvas, t: Float, x: Float, y: Float) {
        val round = t / LINE
        val i = round.toInt() % captions.size
        val beat = t % LINE
        paint.textSize = 14f * density
        fun wide(text: String) =
            min(paint.measureText(text) + 28 * density, width - 24 * density)
        val h = 36 * density
        val before = if (round < 1f) h * .5f else wide(captions[(i + captions.size - 1) % captions.size])
        val u = ((beat - if (round < 1f) .13f else 0f) / .5f).coerceIn(0f, 1f)
        val w = before + (wide(captions[i]) - before) * settle.getInterpolation(u)
        val pop = if (round < 1f) settle.getInterpolation((t / .3f).coerceIn(0f, 1f)) else 1f
        val tall = h * (if (round < 1f) .5f + .5f * settle.getInterpolation(u) else 1f)
        val left = x - size * .2f
        val cx = left.coerceIn(w / 2 + 6 * density, max(w / 2 + 6 * density, width - w / 2 - 6 * density))
        val cy = maxOf(h * .55f, y - h * .67f)
        c.save()
        c.translate(cx, cy)
        c.scale(pop, pop)
        paint.color = palette.tone(0xff808edb.toInt())
        paint.alpha = 66
        c.drawCircle(left - cx, h * .72f, density * 3.2f * u, paint)
        c.drawRoundRect(-w / 2, -tall / 2, w / 2, tall / 2, tall * .47f, tall * .47f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * .9f
        paint.color = palette.tone(0xffdbdbff.toInt())
        paint.alpha = 52
        c.drawRoundRect(-w / 2, -tall / 2, w / 2, tall / 2, tall * .47f, tall * .47f, paint)
        paint.style = Paint.Style.FILL
        val clear =
            Arrival.ease((beat - if (round < 1f) .34f else .2f) / .32f) *
                Arrival.ease((LINE - beat) / .24f)
        if (clear > 0f) {
            paint.color = Color.WHITE
            paint.alpha = (255 * clear).toInt()
            paint.maskFilter = soft.filter(clear)
            c.drawText(captions[i], 0f, -(paint.ascent() + paint.descent()) * .5f, paint)
            paint.maskFilter = null
        }
        c.restore()
    }

    private companion object {
        // The bubble opens once the title is readable.
        const val BUBBLE = 3.12f
        const val LINE = 4.2f
    }

    private fun bubble(c: Canvas, t: Float, x: Float, y: Float, reaction: Tickle.Line? = null) {
        val words = reaction?.words ?: tip
        val beat = if (reaction != null) t else (t - .22f).coerceAtLeast(0f)
        val a =
            if (reaction != null)
                Arrival.ease(t / .15f) * Arrival.ease((reaction.millis / 1000f - t) / .18f)
            else Arrival.ease(beat / .36f)
        paint.textSize = 13.5f * density
        val available = width - 32 * density
        // A long line stands in two rows instead of shrinking.
        val middle = if (paint.measureText(words) <= available) -1 else words.indices.filter { words[it] == ' ' }.minByOrNull { abs(it - words.length / 2) } ?: -1
        val rows = if (middle < 0) listOf(words) else listOf(words.take(middle), words.drop(middle + 1))
        val widest = rows.maxOf(paint::measureText)
        if (widest > available) paint.textSize *= available.coerceAtLeast(1f) / widest
        val w = rows.maxOf(paint::measureText) + density * 27
        val h = (if (rows.size > 1) 52 else 34) * density
        c.save()
        c.translate(width * .5f, maxOf(h * .55f, y - h * .67f))
        val pop = .87f + .13f * a + .033f * exp(-((beat - .39f) * 14).pow(2))
        c.scale(pop, pop)
        paint.color = palette.tone(0xff808edb.toInt())
        paint.alpha = (a * 60).toInt()
        c.drawCircle(0f, h * .68f, density * 3.5f, paint)
        c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, h * .47f, h * .47f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * .9f
        paint.color = palette.tone(0xffdbdbff.toInt())
        paint.alpha = (a * 46).toInt()
        c.drawRoundRect(-w / 2, -h / 2, w / 2, h / 2, h * .47f, h * .47f, paint)
        paint.style = Paint.Style.FILL
        paint.color = if (greeting || chat && palette.dark) Color.WHITE else accent
        paint.alpha = (a * 255).toInt()
        val base = -(paint.ascent() + paint.descent()) * .5f
        rows.forEachIndexed { i, row -> c.drawText(row, 0f, base + (i - (rows.size - 1) / 2f) * paint.textSize * 1.32f, paint) }
        c.restore()
    }
}
