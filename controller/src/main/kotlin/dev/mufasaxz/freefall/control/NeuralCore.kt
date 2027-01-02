/*
 * The orb's shape, folds, colours and states are adapted from Open Ultron's neural orb
 * (https://github.com/codeWithNitish01/OpenUltron), Copyright 2026 Nitish, Apache License 2.0.
 * Changed for Freefall: drawn on an Android canvas with fewer grains instead of WebGL, with a face,
 * lightning, rings and moves of its own.
 */
package dev.mufasaxz.freefall.control

import android.animation.ValueAnimator
import android.graphics.*
import kotlin.math.*

/** A red cloud of grains around a web of firing neurons. It unfolds as it thinks and ripples as it listens. */
class NeuralCore {
    private class Cloud(val count: Int) {
        // Direction, depth below the surface, brightness and lag for each grain.
        val seed = FloatArray(count * 6)
        /** The same grains as an armoured face: place, brightness, the moment each one sets off and its [STEEL], [EMBER] or [FIXED] kind. */
        val face = FloatArray(count * 6)

        init {
            val random = java.util.Random(7)
            for (i in 0 until count) {
                val y = 1 - 2 * (i + .5f) / count
                val r = sqrt(1 - y * y)
                val a = i * 2.3999632f
                seed[i * 6] = r * cos(a)
                seed[i * 6 + 1] = y
                seed[i * 6 + 2] = r * sin(a)
                seed[i * 6 + 3] = random.nextFloat().pow(3) * .3f
                seed[i * 6 + 4] = random.nextFloat()
                seed[i * 6 + 5] = random.nextFloat()
                face[i * 6 + 4] = random.nextFloat()
            }
            forge(face, count, random)
        }
    }

    private val large by lazy { Cloud(4200) }
    private val small by lazy { Cloud(1500) }
    // Red tones first, then the steel of the face.
    private val groups = Array(SHADES.size * 2) { FloatArray(4200 * 2) }
    private val sizes = IntArray(SHADES.size * 2)
    private val point = FloatArray(3)
    private val neurons = FloatArray(NEURONS * 3)
    private val placed = FloatArray(NEURONS * 2)
    private val links: IntArray
    private val shape = Path()
    private val still = CoreMood()
    private var born = 0L
    private val grains =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            blendMode = BlendMode.PLUS
        }
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { blendMode = BlendMode.PLUS }
    private val veil =
        RadialGradient(0f, 0f, 1.45f, intArrayOf(0xf0070102.toInt(), 0xc4070102.toInt(), 0x00070102),
            floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
    private val haze =
        RadialGradient(0f, 0f, 1.45f, intArrayOf(0x8cd01a18.toInt(), 0x6a9c1012, 0x20700a0c, 0x00500608),
            floatArrayOf(0f, .42f, .72f, 1f), Shader.TileMode.CLAMP)
    private val heart =
        RadialGradient(0f, 0f, .5f, intArrayOf(0xffffe6d0.toInt(), 0xc8ff8a3c.toInt(), 0x46ff3520, 0x00ff2010),
            floatArrayOf(0f, .16f, .5f, 1f), Shader.TileMode.CLAMP)

    private val ruby =
        RadialGradient(0f, 0f, 1f, intArrayOf(0xffff5a3a.toInt(), 0xa0e01812.toInt(), 0x30900a0a, 0x00500608),
            floatArrayOf(0f, .25f, .6f, 1f), Shader.TileMode.CLAMP)

    init {
        val random = java.util.Random(23)
        for (i in 0 until NEURONS) {
            val a = random.nextFloat() * TAU
            val y = random.nextFloat() * 2 - 1
            val r = .16f + .58f * random.nextFloat()
            neurons[i * 3] = r * sqrt(1 - y * y) * cos(a)
            neurons[i * 3 + 1] = r * y
            neurons[i * 3 + 2] = r * sqrt(1 - y * y) * sin(a)
        }
        fun gap(a: Int, b: Int): Float {
            var sum = 0f
            for (k in 0..2) sum += (neurons[a * 3 + k] - neurons[b * 3 + k]).pow(2)
            return sum
        }
        links = (0 until NEURONS).flatMap { a ->
            (0 until NEURONS).filter { it != a }.sortedBy { gap(a, it) }.take(3).filter { a < it }.flatMap { listOf(a, it) }
        }.toIntArray()
    }

    /** Folds a grain into curling sheets as [morph] grows, then turns it toward the viewer. */
    private fun place(x0: Float, y0: Float, z0: Float, morph: Float, phase: Float) {
        var x = x0
        var y = y0
        var z = z0
        if (morph > .001f) {
            val a = morph * (2.6f * y + 1.1f * sin(phase + 1.8f * x))
            var turned = x * cos(a) + z * sin(a)
            z = -x * sin(a) + z * cos(a)
            x = turned
            val b = morph * (1.5f * sin(phase + 1.4f * y) + .9f * x)
            turned = x * cos(b) - y * sin(b)
            y = x * sin(b) + y * cos(b)
            x = turned + morph * .42f * sin(1.3f * y + phase + .7f * z)
            y += morph * .22f * sin(1.1f * z - phase + x)
        }
        val x1 = x * yawCos + z * yawSin
        val z1 = -x * yawSin + z * yawCos
        val z2 = y * pitchSin + z1 * pitchCos
        val near = 3.4f / (3.4f - z2)
        point[0] = x1 * near
        point[1] = (y * pitchCos - z1 * pitchSin) * near
        point[2] = z2
    }

    // Every motion adds up its own small steps, so a change of speed never makes the orb jump.
    private var last = 0L
    private var clock = 6f
    private var spin = 2f
    private var flow = 2f
    private var beat = 3f
    private var ripple = 0f
    private var work = 0f
    private var sound = 0f
    private var yawCos = 1f
    private var yawSin = 0f
    private var pitchCos = 1f
    private var pitchSin = 0f

    private fun advance(effort: Float, voice: Float) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            work = effort
            sound = voice
            return
        }
        val now = android.view.animation.AnimationUtils.currentAnimationTimeMillis()
        val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceIn(0f, .05f)
        last = now
        work += (effort - work) * (1 - exp(-dt * 1.9f))
        // Sound swells quickly and settles slowly, like breath.
        sound += (voice - sound) * (1 - exp(-dt * if (voice > sound) 11f else 3.6f))
        clock += dt * (1 + .5f * work)
        spin += dt * (.26f + .42f * work + .12f * sound)
        flow += dt * (.3f + .45f * work)
        beat += dt * (.5f + 1.3f * work + .8f * sound)
        ripple += dt * (3.4f + 2.2f * sound)
    }

    private fun aim(yaw: Float, pitch: Float) {
        yawCos = cos(yaw)
        yawSin = sin(yaw)
        pitchCos = cos(pitch)
        pitchSin = sin(pitch)
    }

    /** [radius] is the resting surface. [effort] is thinking and [voice] is sound heard or spoken, both from 0 to 1. */
    fun draw(canvas: Canvas, x: Float, y: Float, radius: Float, effort: Float = 0f, voice: Float = 0f, turn: Float = 0f, mood: CoreMood = still) {
        if (radius <= 0f) return
        advance(effort.coerceIn(0f, 1f), voice.coerceIn(0f, 1f))
        val t = clock
        val cloud = if (radius > 110f) large else small
        val morph = .13f + .52f * work + .05f * sin(t * .31f) + .3f * mood.storm
        val arrived = arrival()
        val phase = flow
        val breath = 1 + .018f * sin(t * 1.15f) + .05f * sound
        val tilt = .3f * sin(t * .23f)
        aim(spin + turn, tilt)
        val headYaw = mood.yaw + turn * .8f + .05f * sin(t * .6f)
        val headPitch = mood.pitch + .035f * sin(t * .8f)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius, radius)
        light.shader = veil
        canvas.drawCircle(0f, 0f, 1.45f, light)
        glow.shader = haze
        glow.alpha = ((190 + 65 * max(max(work, sound), mood.storm)) * (1 - .72f * mood.mask)).toInt()
        canvas.drawCircle(0f, 0f, 1.45f, glow)

        sizes.fill(0)
        val seed = cloud.seed
        for (i in 0 until cloud.count) {
            val at = i * 6
            // Deeper layers turn at their own pace, so the cloud flows instead of spinning as one.
            val slip = (seed[at + 3] * 3.2f + (seed[at + 5] - .5f) * .16f) * spin
            val slipCos = cos(slip)
            val slipSin = sin(slip)
            val bx = seed[at] * slipCos + seed[at + 2] * slipSin
            val by = seed[at + 1]
            val bz = seed[at + 2] * slipCos - seed[at] * slipSin
            val swell = .1f * sin(2.1f * bx + 1.3f * by + t * .9f) * cos(1.7f * bz - t * .6f) +
                .065f * sin(3.3f * by - 2.2f * bz + t * 1.1f) +
                .06f * (1 - by * by) * cos(5 * bx - 3 * bz + t * .7f) +
                sound * .075f * sin(4.2f * by + 2.6f * bx - ripple)
            var r = .9f * breath * (1 + swell) * (1 - seed[at + 3])
            // A shock pushes the grains out and lets them fall back, each in its own time.
            if (mood.shock >= 0f) r *= 1 + .34f * exp(-4.2f * mood.shock) * sin(min(PI.toFloat() * 3, mood.shock * 11f)) * (.4f + seed[at + 4])
            if (arrived < 1f) r *= 1 + 2.4f * (1 - ease(arrived * 1.5f - .5f * seed[at + 5])) * (.3f + seed[at + 4])
            place(bx * r, by * r, bz * r, morph, phase - seed[at + 5] * (.12f + .5f * morph))
            if (mood.helix > 0f) thread(i, cloud.count, seed[at + 4], t, mood.helix)
            if (mood.split > 0f) {
                val side = if (point[0] >= 0) 1 else -1
                point[0] += side * mood.split * (.26f + .1f * point[1] * side)
                point[1] += side * mood.split * .07f
            }
            var own = 1f
            var solid = 0f
            var steel = false
            if (mood.mask > 0f) {
                val f = i * 6
                solid = ease(mood.mask * 1.45f - .45f * cloud.face[f + 4])
                steel = solid > .5f && cloud.face[f + 5] % 2 == STEEL
                if (solid > 0f) own = gather(cloud.face, f, solid, headYaw, headPitch, mood.jaw, t)
            }
            if (mood.press > .01f) {
                val dx = point[0] - mood.touchX
                val dy = point[1] - mood.touchY
                val near = exp(-(dx * dx + dy * dy) * 7f) * mood.press
                // The grains shy away from a finger and glow around it.
                point[0] += dx * near * .55f
                point[1] += dy * near * .55f
                own += .9f * near
            }
            if (mood.scan >= 0f) own += 1.7f * exp(-((point[1] - (mood.scan * 2.3f - 1.15f)) * 9f).pow(2))
            val depth = ((point[2] + 1.2f) / 2.4f).coerceIn(0f, 1f)
            val edge = min(1f, point[0] * point[0] + point[1] * point[1])
            // Lit from the upper left, with a crimson rim where the surface turns away.
            val lit = (-.5f * point[0] - .45f * point[1] + .5f * point[2]).coerceIn(0f, 1f)
            val round = .2f + .62f * lit + .24f * depth + .42f * edge * edge
            // The light on the armour is already in the brightness of its grains.
            val spread = .55f + .3f * solid
            val shade = (round + ((.72f + .28f * depth) * own - round) * solid) * (if (solid > 0f) 1f else own) *
                (spread + (1 - spread) * seed[at + 4]) * (1 + .3f * sound + .25f * work + .3f * mood.storm)
            if (solid > .5f && own < .06f) continue
            val group = (shade * SHADES.size).toInt().coerceIn(0, SHADES.lastIndex) + if (steel) SHADES.size else 0
            val n = sizes[group]
            groups[group][n] = point[0]
            groups[group][n + 1] = point[1]
            sizes[group] = n + 2
        }
        val width = (if (cloud === large) .0165f else .029f).coerceAtLeast(1.1f / radius)
        for (i in groups.indices) {
            // Bright grains are nearer, so they are a little larger.
            val tone = i % SHADES.size
            grains.strokeWidth = width * (.8f + .42f * tone / SHADES.lastIndex)
            grains.color = if (i < SHADES.size) SHADES[tone] else METAL[tone]
            canvas.drawPoints(groups[i], 0, sizes[i], grains)
        }

        val inside = 1 - mood.mask
        aim((spin + turn) * 1.2f, tilt)
        for (i in 0 until NEURONS) {
            place(neurons[i * 3], neurons[i * 3 + 1], neurons[i * 3 + 2], morph * .5f, phase)
            placed[i * 2] = point[0]
            placed[i * 2 + 1] = point[1]
        }
        for (i in links.indices step 2) {
            val a = links[i] * 2
            val b = links[i + 1] * 2
            grains.strokeWidth = width * .62f
            grains.color = Color.argb((112 * inside).toInt(), 255, 58, 30)
            canvas.drawLine(placed[a], placed[a + 1], placed[b], placed[b + 1], grains)
            val along = beat + i * .37f
            if ((along.toInt() * 7 + i) % 5 <= 1 + (3 * work).toInt()) {
                val u = along - floor(along)
                grains.strokeWidth = width * 2.3f
                grains.color = Color.argb((235 * inside * sin(PI.toFloat() * u)).toInt(), 255, 176, 92)
                canvas.drawPoint(placed[a] + (placed[b] - placed[a]) * u, placed[a + 1] + (placed[b + 1] - placed[a + 1]) * u, grains)
            }
        }
        glow.shader = heart
        glow.alpha = ((118 + 22 * sin(t * 1.7f) + 110 * max(max(work, sound), max(mood.split, mood.storm))) * (1 - .82f * mood.mask)).toInt().coerceIn(0, 255)
        val core = .5f + .22f * mood.split
        canvas.save()
        canvas.scale(core / .5f, core / .5f)
        canvas.drawCircle(0f, 0f, .5f, glow)
        canvas.restore()
        if (mood.mask > .02f) features(canvas, mood, headYaw, headPitch, t)
        val strike = max(mood.storm, .55f * work)
        if (strike > .05f && cloud === large) lightning(canvas, strike, t)
        if (mood.rings > .01f && radius > 60f) rings(canvas, mood.rings, t)
        if (mood.shock in 0f..1.1f && radius > 60f) waves(canvas, mood.shock)
        if (mood.scan >= 0f) {
            val at = mood.scan * 2.3f - 1.15f
            val half = sqrt(max(.02f, 1.32f - at * at))
            grains.strokeWidth = .012f
            grains.color = 0xd0ff9a5a.toInt()
            canvas.drawLine(-half, at, half, at, grains)
            grains.strokeWidth = .05f
            grains.color = 0x30ff4a20
            canvas.drawLine(-half, at, half, at, grains)
        }
        canvas.restore()
    }

    /** Seconds of the first appearance, as a share: the grains fly in from all around. */
    private fun arrival(): Float {
        if (!ValueAnimator.areAnimatorsEnabled()) return 1f
        val now = android.view.animation.AnimationUtils.currentAnimationTimeMillis()
        if (born == 0L) born = now
        return ((now - born) / 1100f).coerceIn(0f, 1f)
    }

    private fun ease(value: Float) = CoreMood.step(value)

    /** Bends the current grain into one of two threads that wind around each other. */
    private fun thread(i: Int, count: Int, spread: Float, t: Float, amount: Float) {
        val along = 1 - 2 * (i + .5f) / count
        val a = along * 5.2f + t * 2.6f + if (i % 2 == 0) 0f else PI.toFloat()
        val r = .42f + .1f * (spread - .5f)
        val k = ease(amount)
        point[0] += (r * cos(a) + (spread - .5f) * .1f - point[0]) * k
        point[1] += (along * 1.18f - point[1]) * k
        point[2] += (r * sin(a) - point[2]) * k
    }

    private fun project(x: Float, y: Float, z: Float, yaw: Float, pitch: Float) {
        val x1 = x * cos(yaw) + z * sin(yaw)
        val z1 = -x * sin(yaw) + z * cos(yaw)
        val z2 = y * sin(pitch) + z1 * cos(pitch)
        val near = 3.4f / (3.4f - z2)
        point[0] = x1 * near
        point[1] = (y * cos(pitch) - z1 * sin(pitch)) * near
        point[2] = z2
    }

    /** Moves the current grain from the cloud to its place in the face. Returns its brightness there. */
    private fun gather(face: FloatArray, f: Int, k: Float, yaw: Float, pitch: Float, jaw: Float, t: Float): Float {
        val cx = point[0]
        val cy = point[1]
        val cz = point[2]
        val y = face[f + 1]
        // The jaw drops as one piece.
        val drop = if (y > MOUTH && face[f + 5] < FIXED) jaw * .1f else 0f
        project(face[f], y + drop, face[f + 2], yaw, pitch)
        // On the way the grains swirl instead of taking the straight line.
        val swirl = k * (1 - k) * 1.5f
        val a = face[f + 4] * TAU + t
        point[0] = cx + (point[0] - cx) * k + swirl * .3f * cos(a)
        point[1] = cy + (point[1] - cy) * k + swirl * .3f * sin(a)
        point[2] = cz + (point[2] - cz) * k
        return face[f + 3] * (if (jaw > .05f && abs(y - MOUTH) < .03f && abs(face[f]) < .27f) .1f else 1f)
    }

    private fun trace(path: Path, seam: Seam, side: Int, yaw: Float, pitch: Float, drop: Float) {
        val points = seam.points
        for (i in points.indices step 2) {
            val x = points[i] * side
            val y = points[i + 1]
            project(x, y + drop, seam.depth[i / 2], yaw, pitch)
            if (i == 0) path.moveTo(point[0], point[1]) else path.lineTo(point[0], point[1])
        }
    }

    /** Seams of the armour, the discs on his cheeks, the eyes and the mouth. */
    private fun features(canvas: Canvas, mood: CoreMood, yaw: Float, pitch: Float, t: Float) {
        val k = ease((mood.mask - .45f) / .5f)
        if (k <= 0f) return
        grains.style = Paint.Style.STROKE
        grains.strokeJoin = Paint.Join.ROUND
        shape.rewind()
        for (side in intArrayOf(-1, 1)) for (seam in SEAMS) if (!seam.ember) trace(shape, seam, side, yaw, pitch, if (seam.jaw) mood.jaw * .1f else 0f)
        grains.strokeWidth = .0075f
        grains.color = Color.argb((64 * k).toInt(), 168, 186, 206)
        canvas.drawPath(shape, grains)
        // Red light from inside, where the plates meet.
        val ember = .8f + .2f * sin(t * 2.3f) + .5f * mood.anger
        shape.rewind()
        for (side in intArrayOf(-1, 1)) for (seam in SEAMS) if (seam.ember) trace(shape, seam, side, yaw, pitch, if (seam.jaw) mood.jaw * .1f else 0f)
        grains.strokeWidth = .04f
        grains.color = Color.argb((46 * k * ember).toInt().coerceAtMost(255), 255, 40, 22)
        canvas.drawPath(shape, grains)
        grains.strokeWidth = .011f
        grains.color = Color.argb((150 * k * ember).toInt().coerceAtMost(255), 255, 74, 44)
        canvas.drawPath(shape, grains)
        grains.style = Paint.Style.FILL
        for (side in intArrayOf(-1, 1)) {
            project(DISC_X * side, DISC_Y, surface(DISC_X, DISC_Y), yaw, pitch)
            canvas.save()
            canvas.translate(point[0], point[1])
            canvas.scale(.2f, .26f)
            glow.shader = ruby
            glow.alpha = (120 * k * ember).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, 1f, glow)
            canvas.restore()
        }

        // The eyes light up with a flicker and narrow with his temper.
        val flicker = if (k < .9f) .5f + .5f * abs(sin(t * 31f)) else 1f - .05f * abs(sin(t * 13f))
        val open = 1 - .42f * mood.anger
        for (side in intArrayOf(-1, 1)) {
            shape.rewind()
            for (i in EYE.indices step 2) {
                val y = EYE_Y + (EYE[i + 1] - EYE_Y) * open
                project(EYE[i] * side, y, surface(EYE[i], y) + .02f, yaw, pitch)
                if (i == 0) shape.moveTo(point[0], point[1]) else shape.lineTo(point[0], point[1])
            }
            shape.close()
            project(EYE_X * side, EYE_Y, surface(EYE_X, EYE_Y) + .02f, yaw, pitch)
            val ex = point[0]
            val ey = point[1]
            canvas.save()
            canvas.translate(ex, ey)
            canvas.scale(.24f + .14f * mood.anger, .17f + .1f * mood.anger)
            glow.shader = ruby
            glow.alpha = ((150 + 105 * mood.anger) * k * flicker).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, 1f, glow)
            canvas.restore()
            grains.color = Color.argb((225 * k * flicker).toInt(), 150, 10, 10)
            canvas.drawPath(shape, grains)
            // A lens: a bright ring around a white-hot point, cut off by the lids.
            canvas.save()
            canvas.clipPath(shape)
            grains.style = Paint.Style.STROKE
            grains.strokeWidth = .016f
            grains.color = Color.argb((255 * k * flicker).toInt(), 255, 92, 58)
            canvas.drawCircle(ex, ey, .046f, grains)
            grains.style = Paint.Style.FILL
            grains.color = Color.argb((255 * k * flicker).toInt(), 255, 214, 190)
            canvas.drawCircle(ex, ey, .021f, grains)
            canvas.restore()
        }

        // Light shines through the teeth of the mouth, which opens as he speaks.
        val gap = .012f + .1f * mood.jaw
        shape.rewind()
        for (i in 0..12) {
            val x = -.26f + .52f * i / 12
            project(x, MOUTH - .018f * (1 - (x / .26f).pow(2)), surface(abs(x), MOUTH), yaw, pitch)
            if (i == 0) shape.moveTo(point[0], point[1]) else shape.lineTo(point[0], point[1])
        }
        for (i in 12 downTo 0) {
            val x = -.26f + .52f * i / 12
            project(x, MOUTH + gap * (1 - .75f * (x / .26f).pow(2)), surface(abs(x), MOUTH), yaw, pitch)
            shape.lineTo(point[0], point[1])
        }
        shape.close()
        project(0f, MOUTH + gap * .5f, surface(0f, MOUTH), yaw, pitch)
        light.shader = null
        light.color = Color.argb((235 * k).toInt(), 16, 2, 3)
        canvas.drawPath(shape, light)
        canvas.save()
        canvas.clipPath(shape)
        canvas.translate(point[0], point[1])
        canvas.scale(.36f, .07f + .16f * mood.jaw)
        glow.shader = ruby
        glow.alpha = ((95 + 160 * mood.jaw) * k).toInt().coerceIn(0, 255)
        canvas.drawCircle(0f, 0f, 1f, glow)
        canvas.restore()
        light.shader = null
        light.color = Color.argb((215 * k).toInt(), 12, 2, 3)
        light.strokeWidth = .014f
        for (i in 1..6) {
            val x = -.26f + .52f * i / 7
            project(x, MOUTH - .02f, surface(abs(x), MOUTH), yaw, pitch)
            val fromX = point[0]
            val fromY = point[1]
            project(x, MOUTH + gap, surface(abs(x), MOUTH), yaw, pitch)
            canvas.drawLine(fromX, fromY, point[0], point[1], light)
        }
        light.color = Color.BLACK
    }

    /** Short forked bolts that jump from the core to the surface, new ones many times a second. */
    private fun lightning(canvas: Canvas, amount: Float, t: Float) {
        val beat = (t * 13f).toInt()
        val fade = 1 - (t * 13f - beat)
        repeat(2 + (amount * 4).toInt()) { n ->
            val random = java.util.Random(beat * 31L + n * 977L)
            if (random.nextFloat() > .35f + .6f * amount) return@repeat
            var a = random.nextFloat() * TAU
            var r = .16f
            var px = r * cos(a)
            var py = r * sin(a)
            shape.rewind()
            shape.moveTo(px, py)
            val reach = .85f + .4f * random.nextFloat() * amount
            while (r < reach) {
                r += .07f + .08f * random.nextFloat()
                a += (random.nextFloat() - .5f) * .42f
                px = r * cos(a)
                py = r * sin(a)
                shape.lineTo(px, py)
                if (random.nextFloat() < .22f) {
                    val b = a + (random.nextFloat() - .5f) * 1.3f
                    shape.lineTo(px + .16f * cos(b), py + .16f * sin(b))
                    shape.moveTo(px, py)
                }
            }
            grains.style = Paint.Style.STROKE
            grains.strokeWidth = .036f
            grains.color = Color.argb((66 * fade * amount).toInt(), 255, 60, 28)
            canvas.drawPath(shape, grains)
            grains.strokeWidth = .0105f
            grains.color = Color.argb((235 * fade * amount).toInt(), 255, 206, 160)
            canvas.drawPath(shape, grains)
            grains.style = Paint.Style.FILL
        }
    }

    private val oval = RectF()

    /** Three tilted rings of light with bright pieces that race along them. */
    private fun rings(canvas: Canvas, amount: Float, t: Float) {
        grains.style = Paint.Style.STROKE
        repeat(3) { n ->
            canvas.save()
            canvas.rotate(n * 61f + 14f * sin(t * .5f + n) + t * (if (n % 2 == 0) 9f else -7f))
            val r = (1.16f + .07f * n) * (.8f + .2f * ease(amount))
            oval.set(-r, -r * (.26f + .1f * n), r, r * (.26f + .1f * n))
            grains.strokeWidth = .007f
            grains.color = Color.argb((95 * amount).toInt(), 255, 96, 58)
            canvas.drawOval(oval, grains)
            grains.strokeWidth = .017f
            grains.color = Color.argb((225 * amount).toInt(), 255, 176, 112)
            repeat(2) { k -> canvas.drawArc(oval, t * (150f + 34f * n) * (if (n % 2 == 0) 1 else -1) + k * 180f, 24f, false, grains) }
            canvas.restore()
        }
        grains.style = Paint.Style.FILL
    }

    private fun waves(canvas: Canvas, age: Float) {
        grains.style = Paint.Style.STROKE
        repeat(2) { n ->
            val u = (age - n * .11f) / .85f
            if (u <= 0f || u >= 1f) return@repeat
            val out = 1 - (1 - u) * (1 - u)
            grains.strokeWidth = .045f * (1 - u) + .004f
            grains.color = Color.argb((200 * (1 - u) * (1 - u)).toInt(), 255, 110, 62)
            canvas.drawCircle(0f, 0f, .5f + 1.05f * out, grains)
        }
        grains.style = Paint.Style.FILL
    }

    companion object {
        /** True while the person has chosen this character. Every small figure in the app follows it. */
        @Volatile @JvmStatic var chosen = false

        private const val TAU = (2 * PI).toFloat()
        private const val MOUTH = .5f

        private const val STEEL = 0f
        private const val EMBER = 1f
        /** Added to the kind of a grain that stays where it is when the jaw drops. */
        private const val FIXED = 2f

        // Half of a face. The other half is its mirror image.
        private const val EYE_X = .3f
        private const val EYE_Y = -.105f
        private const val DISC_X = .47f
        private const val DISC_Y = .2f
        private val EYE = floatArrayOf(.185f, -.072f, .22f, -.112f, .3f, -.145f, .39f, -.155f, .425f, -.125f, .36f, -.078f, .27f, -.062f)

        /** Half the width of the head below the brow, in steps of a fifth. */
        private val WIDTHS = floatArrayOf(.755f, .745f, .725f, .7f, .62f, .46f, .1f, .05f)

        private class Seam(corners: FloatArray, val ember: Boolean = false, val jaw: Boolean = false) {
            val points = smooth(corners)
            val depth = FloatArray(points.size / 2) { surface(points[it * 2], points[it * 2 + 1]) }
        }

        /** Rounds the corners of a line and keeps its ends. */
        private fun smooth(corners: FloatArray): FloatArray {
            var line = corners.toList().chunked(2)
            repeat(2) {
                line = listOf(line.first()) +
                    line.zipWithNext().flatMap { (a, b) -> listOf(.25f, .75f).map { u -> listOf(a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u) } } +
                    listOf(line.last())
            }
            return line.flatten().toFloatArray()
        }

        private fun ring(x: Float, y: Float, rx: Float, ry: Float, ember: Boolean = false, jaw: Boolean = false) =
            Seam(FloatArray(34) { val a = (it / 2) * TAU / 16; if (it % 2 == 0) x + rx * cos(a) else y + ry * sin(a) }, ember, jaw)

        /** Where the plates meet. Their edges catch the light, and some let the red through. */
        private val SEAMS =
            arrayOf(
                // The crest and the plates of the skull.
                Seam(floatArrayOf(.17f, -.95f, .14f, -.8f, .09f, -.58f, .075f, -.36f, .06f, -.2f)),
                Seam(floatArrayOf(.33f, -.88f, .37f, -.68f, .33f, -.46f, .25f, -.3f)),
                Seam(floatArrayOf(.52f, -.72f, .57f, -.54f, .55f, -.38f)),
                Seam(floatArrayOf(.11f, -.66f, .36f, -.68f, .56f, -.6f)),
                // The brow.
                Seam(floatArrayOf(.07f, -.17f, .2f, -.215f, .4f, -.27f, .58f, -.335f, .69f, -.3f)),
                // The long plate that takes the place of a nose, and the lip below it.
                Seam(floatArrayOf(.07f, -.18f, .09f, .0f, .15f, .2f, .2f, .36f)),
                Seam(floatArrayOf(.0f, .36f, .2f, .36f, .29f, .41f, .32f, .47f)),
                Seam(floatArrayOf(.04f, -.12f, .05f, .08f, .09f, .28f)),
                // The cheek curves over the disc and down to the jaw.
                Seam(floatArrayOf(.13f, .0f, .25f, .0f, .4f, -.045f, .55f, -.045f, .65f, .05f)),
                Seam(floatArrayOf(.19f, .16f, .25f, .3f, .33f, .42f, .46f, .47f)),
                ring(DISC_X, DISC_Y, .15f, .2f),
                ring(DISC_X, DISC_Y, .11f, .147f),
                // The jaw and the stud on the chin.
                Seam(floatArrayOf(.33f, .5f, .37f, .6f, .31f, .74f, .17f, .85f, .0f, .885f), jaw = true),
                Seam(floatArrayOf(.2f, .52f, .19f, .64f, .1f, .7f), jaw = true),
                ring(0f, .73f, .07f, .07f, jaw = true),
                // Red light.
                ring(DISC_X, DISC_Y, .045f, .06f, ember = true),
                Seam(floatArrayOf(.1f, -.25f, .115f, -.34f, .17f, -.39f), ember = true),
                Seam(floatArrayOf(.44f, -.09f, .56f, -.13f, .64f, -.2f), ember = true),
            )

        /** The prongs that curl from his temples to the jaw: the middle line, then half the thickness. */
        private val PRONG =
            floatArrayOf(.72f, -.36f, .03f, .83f, -.3f, .06f, .93f, -.14f, .078f, .965f, .06f, .072f, .93f, .25f, .055f, .84f, .4f, .034f, .74f, .48f, .008f)

        /** Gives every grain a place in the face: on a seam, a prong, the neck or the armour between them. */
        private fun forge(face: FloatArray, count: Int, random: java.util.Random) {
            val line = FloatArray(SEAMS.size + 1)
            for ((n, seam) in SEAMS.withIndex()) {
                var long = 0f
                for (i in 2 until seam.points.size step 2) long += hypot(seam.points[i] - seam.points[i - 2], seam.points[i + 1] - seam.points[i - 1])
                line[n + 1] = line[n] + long
            }
            var step = 0
            var bar = 0
            for (i in 0 until count) {
                val f = i * 6
                val side = if (i / 20 % 2 == 0) 1 else -1
                when (i % 20) {
                    in 0..3 -> {
                        // Evenly along the seams, like rivets.
                        val at = ((i / 40 * 4 + i % 20) + .5f) / (count / 10f) * line.last()
                        val n = SEAMS.indices.first { at <= line[it + 1] || it == SEAMS.lastIndex }
                        val seam = SEAMS[n]
                        var left = at - line[n]
                        var k = 2
                        while (k < seam.points.size - 2) {
                            val long = hypot(seam.points[k] - seam.points[k - 2], seam.points[k + 1] - seam.points[k - 1])
                            if (left <= long) break
                            left -= long
                            k += 2
                        }
                        val u = (left / hypot(seam.points[k] - seam.points[k - 2], seam.points[k + 1] - seam.points[k - 1]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
                        val x = side * (seam.points[k - 2] + (seam.points[k] - seam.points[k - 2]) * u + (random.nextFloat() - .5f) * .005f)
                        val y = seam.points[k - 1] + (seam.points[k + 1] - seam.points[k - 1]) * u + (random.nextFloat() - .5f) * .005f
                        face[f] = x
                        face[f + 1] = y
                        face[f + 2] = surface(x, y) + .008f
                        face[f + 3] = if (seam.ember) .6f + .3f * random.nextFloat() else .32f + .8f * shine(x, y)
                        face[f + 5] = (if (seam.ember) EMBER else STEEL) + if (seam.jaw) 0f else FIXED
                    }
                    4, 5, 6 -> {
                        bar++
                        val u = bar * .7548777f % 1f * (PRONG.size / 3 - 1)
                        val k = u.toInt().coerceAtMost(PRONG.size / 3 - 2) * 3
                        val w = u - k / 3
                        val dx = PRONG[k + 3] - PRONG[k]
                        val dy = PRONG[k + 4] - PRONG[k + 1]
                        val long = hypot(dx, dy)
                        val v = bar * .5698403f % 1f * 2 - 1
                        val half = PRONG[k + 2] + (PRONG[k + 5] - PRONG[k + 2]) * w
                        face[f] = side * (PRONG[k] + dx * w + dy / long * half * v)
                        face[f + 1] = PRONG[k + 1] + dy * w - dx / long * half * v
                        face[f + 2] = .12f + .3f * u / (PRONG.size / 3 - 1) + .05f * (1 - v * v)
                        // A round bar: one bright line along it, and a darker inner edge.
                        face[f + 3] = .34f + .7f * exp(-((v - .35f * -side) / .3f).pow(2)) + .3f * abs(v).pow(6)
                        face[f + 5] = STEEL + FIXED
                    }
                    7 -> {
                        // Cables, with a red one between the steel ones.
                        val cable = random.nextInt(9)
                        val x = (cable - 4) / 4f
                        val y = 1.01f + .3f * random.nextFloat()
                        face[f] = x * .29f + (random.nextFloat() - .5f) * .012f
                        face[f + 1] = y
                        face[f + 2] = .1f + .2f * sqrt(1 - x * x)
                        face[f + 3] = (if (cable % 2 == 0) .62f else .4f) * ((1.36f - y) / .35f)
                        face[f + 5] = (if (cable == 2 || cable == 6) EMBER else STEEL) + FIXED
                    }
                    else -> {
                        // Evenly spread, but no grain is spent on a place that stays dark.
                        var x: Float
                        var y: Float
                        var tone: Float
                        do {
                            step++
                            x = (step * .7548777f % 1f * 2 - 1) * .72f
                            y = (step * .5698403f % 1f) * 1.9f - 1f
                            tone = if (abs(x) < wide(y) * .985f) armour(x, y) else 0f
                        } while (abs(tone) < .07f)
                        face[f] = x
                        face[f + 1] = y
                        face[f + 2] = surface(x, y)
                        face[f + 3] = abs(tone)
                        face[f + 5] = if (tone < 0) EMBER else STEEL
                    }
                }
            }
        }

        /** Half the width of the head, by height: a round skull that narrows to a broad jaw. */
        private fun wide(y: Float): Float {
            if (y < -.26f) return .755f * sqrt(max(.01f, 1 - ((y + .26f) / .76f).pow(2)))
            val v = (y.coerceAtMost(1.13f) + .26f) / .2f
            val i = v.toInt().coerceAtMost(WIDTHS.size - 2)
            return WIDTHS[i] + (WIDTHS[i + 1] - WIDTHS[i]) * (v - i)
        }

        private fun deep(y: Float) = .8f * (wide(y) / .7f).pow(.55f)

        private fun bump(a: Float, y: Float, cx: Float, cy: Float, sx: Float, sy: Float) = exp(-((a - cx) / sx).pow(2) - ((y - cy) / sy).pow(2))

        /** How far inside an edge something lies, as a bevel from 0 to 1. */
        private fun bevel(inside: Float, soft: Float) = CoreMood.step(inside / soft + .5f)

        private fun disc(a: Float, y: Float) = hypot((a - DISC_X) / .15f, (y - DISC_Y) / .2f)

        private fun crest(y: Float) = .065f + .1f * CoreMood.step((-.3f - y) / .6f)

        private fun plate(y: Float) = if (y < 0) .07f + .1f * (y + .2f) else if (y < .2f) .09f + .3f * y else .15f + .31f * (y - .2f)

        /** The crest, the brow, the plate of the nose and the jaw stand out. The eyes and the discs lie deeper. */
        private fun relief(x: Float, y: Float): Float {
            val a = abs(x)
            val rho = disc(a, y)
            val brow = -.19f - (a - .08f) * .27f
            return .045f * bevel(crest(y) - a, .03f) * bevel(-.17f - y, .05f) +
                .1f * exp(-((y - brow) / .055f).pow(2)) * bevel(a - .05f, .06f) -
                .11f * bump(a, y, .3f, -.09f, .17f, .065f) +
                .1f * bevel(plate(y) - a, .035f) * bevel(y + .2f, .06f) * bevel(.37f - y, .03f) +
                .05f * bump(a, y, .36f, -.03f, .2f, .04f) +
                .055f * exp(-((rho - 1.05f) / .14f).pow(2)) - .13f * bevel(.9f - rho, .25f) + .05f * bevel(.5f - rho, .12f) +
                .06f * bevel(.33f - a, .08f) * bevel(y - .5f, .03f) + .04f * bevel(.075f - hypot(a, y - .73f), .025f)
        }

        private fun surface(x: Float, y: Float) = deep(y) * sqrt(max(0f, 1 - (x / max(.05f, wide(y))).pow(2))) + relief(x, y)

        /** Polished metal, lit from the upper left. */
        private fun shine(x: Float, y: Float): Float {
            val h = .012f
            val nx = (surface(x - h, y) - surface(x + h, y)) / (2 * h)
            val ny = (surface(x, y - h) - surface(x, y + h)) / (2 * h)
            val long = sqrt(nx * nx + ny * ny + 1)
            val lit = ((-.42f * nx - .5f * ny + .757f) / long).coerceAtLeast(0f)
            val glint = ((-.224f * nx - .267f * ny + .937f) / long).coerceAtLeast(0f).pow(26)
            return .16f + .5f * lit + .5f * glint
        }

        /** Brightness of the armour. Less than zero where red light shines through. */
        private fun armour(x: Float, y: Float): Float {
            val a = abs(x)
            val rho = disc(a, y)
            if (rho < .36f) return -(1.1f - rho)
            if (a < .29f && abs(y - MOUTH) < .02f) return 0f
            if (bump(a, y, EYE_X, EYE_Y, .16f, .06f) > .45f) return 0f
            var tone = shine(x, y)
            if (rho < .95f) {
                // The blades of a turbine.
                val turn = atan2((y - DISC_Y) / .2f, (a - DISC_X) / .15f)
                tone = (.26f + .6f * tone) * (.22f + .78f * (.5f + .5f * sin(11 * turn + 5 * rho)))
            }
            // The eyes throw some of their light on the metal around them.
            if (y > EYE_Y && bump(a, y, EYE_X, EYE_Y + .03f, .2f, .08f) > .62f) return -.3f
            return tone
        }

        private const val NEURONS = 58
        // In-between tones keep a grain from flickering as it turns through the light.
        private val SHADES = tones(0x8c4a0508.toInt(), 0xa67a0b0d.toInt(), 0xb8b01614.toInt(), 0xc8e0281c.toInt(), 0xd8ff4a30.toInt(), 0xe6ff8a64.toInt(), 0xf0ffc8ac.toInt())
        private val METAL = tones(0x6a1c222b, 0x8a343c48.toInt(), 0xa8556070.toInt(), 0xc07c8999.toInt(), 0xd6a5b2c1.toInt(), 0xeaccd7e2.toInt(), 0xfff2f8ff.toInt())

        private fun tones(vararg of: Int) =
            IntArray((of.size - 1) * 3 + 1) { i ->
                val a = of[i / 3]
                val b = of[min(i / 3 + 1, of.lastIndex)]
                var mixed = 0
                for (shift in intArrayOf(24, 16, 8, 0)) {
                    val from = (a ushr shift) and 255
                    val to = (b ushr shift) and 255
                    mixed = mixed or ((from + (to - from) * (i % 3) / 3) shl shift)
                }
                mixed
            }
    }
}
