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
        /** The same grains as an armoured face: place, brightness and the moment each one sets off. */
        val face = FloatArray(count * 5)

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
                // Most of the back is drawn to the front, where the features need the grains.
                val front = if (seed[i * 6 + 2] < 0 && i % 4 != 0) -1 else 1
                val v = y * 1.02f
                val x = if (r > .001f) seed[i * 6] / r * wide(v) * (.86f + .14f * r) else 0f
                val z = if (r > .001f) front * seed[i * 6 + 2] / r * deep(v) else 0f
                face[i * 5] = x
                face[i * 5 + 1] = v
                face[i * 5 + 2] = z + if (z > 0) relief(x, v) else 0f
                face[i * 5 + 3] = if (z > 0) light(x, v) else .3f
                face[i * 5 + 4] = random.nextFloat()
            }
        }
    }

    private val large by lazy { Cloud(4200) }
    private val small by lazy { Cloud(1500) }
    private val groups = Array(SHADES.size) { FloatArray(4200 * 2) }
    private val sizes = IntArray(SHADES.size)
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
        glow.alpha = ((190 + 65 * max(max(work, sound), mood.storm)) * (1 - .45f * mood.mask)).toInt()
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
            if (mood.mask > 0f) {
                val f = i * 5
                solid = ease(mood.mask * 1.45f - .45f * cloud.face[f + 4])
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
            val shade = (round + ((.3f + .4f * lit + .3f * depth) * own - round) * solid) * (if (solid > 0f) 1f else own) *
                (.55f + .45f * seed[at + 4]) * (1 + .3f * sound + .25f * work + .3f * mood.storm)
            if (solid > .5f && own < .06f) continue
            val group = (shade * SHADES.size).toInt().coerceIn(0, SHADES.lastIndex)
            val n = sizes[group]
            groups[group][n] = point[0]
            groups[group][n + 1] = point[1]
            sizes[group] = n + 2
        }
        val width = (if (cloud === large) .0165f else .029f).coerceAtLeast(1.1f / radius)
        for (i in SHADES.indices) {
            // Bright grains are nearer, so they are a little larger.
            grains.strokeWidth = width * (.8f + .42f * i / SHADES.lastIndex)
            grains.color = SHADES[i]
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
        val drop = if (y > MOUTH) jaw * .1f else 0f
        project(face[f], y + drop, face[f + 2], yaw, pitch)
        // On the way the grains swirl instead of taking the straight line.
        val swirl = k * (1 - k) * 1.5f
        val a = face[f + 4] * TAU + t
        point[0] = cx + (point[0] - cx) * k + swirl * .3f * cos(a)
        point[1] = cy + (point[1] - cy) * k + swirl * .3f * sin(a)
        point[2] = cz + (point[2] - cz) * k
        return face[f + 3] * (if (jaw > .05f && abs(y - MOUTH) < .03f && abs(face[f]) < .27f) .1f else 1f)
    }

    private fun trace(path: Path, points: FloatArray, side: Int, yaw: Float, pitch: Float, close: Boolean, drop: Float = 0f) {
        for (i in points.indices step 2) {
            val x = points[i] * side
            val y = points[i + 1]
            project(x, y + drop, surface(points[i], y), yaw, pitch)
            if (i == 0) path.moveTo(point[0], point[1]) else path.lineTo(point[0], point[1])
        }
        if (close) path.close()
    }

    /** Edges of the armour, the eyes and the mouth. */
    private fun features(canvas: Canvas, mood: CoreMood, yaw: Float, pitch: Float, t: Float) {
        val k = ease((mood.mask - .45f) / .5f)
        if (k <= 0f) return
        grains.style = Paint.Style.STROKE
        grains.strokeJoin = Paint.Join.ROUND
        shape.rewind()
        for (side in intArrayOf(-1, 1)) for (edge in EDGES) trace(shape, edge, side, yaw, pitch, false)
        for (side in intArrayOf(-1, 1)) for (edge in JAW) trace(shape, edge, side, yaw, pitch, false, mood.jaw * .1f)
        grains.strokeWidth = .034f
        grains.color = Color.argb((38 * k).toInt(), 255, 70, 36)
        canvas.drawPath(shape, grains)
        grains.strokeWidth = .0095f
        grains.color = Color.argb((190 * k).toInt(), 255, 128, 84)
        canvas.drawPath(shape, grains)
        grains.style = Paint.Style.FILL

        // The eyes light up with a flicker and narrow with his temper.
        val flicker = if (k < .9f) .5f + .5f * abs(sin(t * 31f)) else 1f - .05f * abs(sin(t * 13f))
        val open = 1 - .42f * mood.anger
        for (side in intArrayOf(-1, 1)) {
            shape.rewind()
            for (i in EYE.indices step 2) {
                val y = -.1f + (EYE[i + 1] + .1f) * open
                project(EYE[i] * side, y, surface(EYE[i], y) - .03f, yaw, pitch)
                if (i == 0) shape.moveTo(point[0], point[1]) else shape.lineTo(point[0], point[1])
            }
            shape.close()
            project(.31f * side, -.1f, surface(.31f, -.1f), yaw, pitch)
            val ex = point[0]
            val ey = point[1]
            canvas.save()
            canvas.translate(ex, ey)
            canvas.scale(.72f + .3f * mood.anger, .5f + .2f * mood.anger)
            glow.shader = heart
            glow.alpha = ((105 + 90 * mood.anger) * k * flicker).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, .5f, glow)
            canvas.restore()
            grains.color = Color.argb((255 * k * flicker).toInt(), 255, 92, 40)
            canvas.drawPath(shape, grains)
            canvas.save()
            canvas.scale(.72f, .5f, ex, ey)
            grains.color = Color.argb((235 * k * flicker).toInt(), 255, 226, 190)
            canvas.drawPath(shape, grains)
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
        grains.color = Color.argb(((120 + 125 * mood.jaw) * k).toInt(), 255, 96, 44)
        canvas.drawPath(shape, grains)
        light.shader = null
        light.color = Color.argb((205 * k).toInt(), 14, 2, 3)
        light.strokeWidth = .011f
        for (i in 1..9) {
            val x = -.26f + .52f * i / 10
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

        // Half of a face. The other half is its mirror image.
        private val EYE = floatArrayOf(.1f, -.03f, .13f, -.09f, .3f, -.155f, .5f, -.23f, .47f, -.13f, .33f, -.035f)
        private val EDGES =
            arrayOf(
                floatArrayOf(.045f, .02f, .075f, -.12f, .3f, -.21f, .58f, -.34f, .66f, -.18f),
                floatArrayOf(.0f, -.98f, .0f, -.62f, .1f, -.36f, .06f, -.14f),
                floatArrayOf(.24f, -.93f, .3f, -.62f, .56f, -.42f),
                floatArrayOf(.1f, .02f, .13f, .24f, .0f, .3f),
                floatArrayOf(.64f, -.08f, .54f, .12f, .32f, .22f, .22f, .32f),
                floatArrayOf(.54f, .12f, .55f, .44f, .32f, .42f, .22f, .32f),
            )
        private val JAW = arrayOf(
                floatArrayOf(.55f, .44f, .5f, .7f, .33f, .97f, .0f, 1f),
                floatArrayOf(.34f, .56f, .25f, .76f, .0f, .79f),
                floatArrayOf(.25f, .76f, .2f, .985f),
                floatArrayOf(.55f, .44f, .34f, .56f),
            )

        /** Half the width of the head, by height. */
        private fun wide(y: Float): Float {
            val v = (y.coerceIn(-1f, 1.02f) + 1) * 5
            val i = v.toInt().coerceAtMost(WIDTHS.size - 2)
            return WIDTHS[i] + (WIDTHS[i + 1] - WIDTHS[i]) * (v - i)
        }

        private val WIDTHS = floatArrayOf(.3f, .5f, .62f, .69f, .71f, .69f, .645f, .6f, .54f, .45f, .34f, .3f)

        private fun deep(y: Float) = .8f * (wide(y) / .7f).pow(.55f)

        /** Brow, cheekbones and chin stand out. The eyes and the sides of the nose lie deeper. */
        private fun relief(x: Float, y: Float): Float {
            fun bump(cx: Float, cy: Float, sx: Float, sy: Float) = exp(-((abs(x) - cx) / sx).pow(2) - ((y - cy) / sy).pow(2))
            return .09f * bump(.3f, -.27f, .28f, .07f) + .08f * bump(.45f, .1f, .13f, .1f) + .1f * bump(0f, .1f, .07f, .16f) +
                .06f * bump(0f, .88f, .16f, .1f) - .12f * bump(.31f, -.1f, .17f, .07f) - .05f * bump(.2f, .2f, .07f, .12f)
        }

        private fun surface(x: Float, y: Float) = deep(y) * sqrt(max(0f, 1 - (x / max(.05f, wide(y))).pow(2))) + relief(x, y)

        /** Brightness of the armour: dark sockets, dark seams between the plates and light on the ridges. */
        private fun light(x: Float, y: Float): Float {
            val a = abs(x)
            fun ridge(cx: Float, cy: Float, sx: Float, sy: Float) = exp(-((a - cx) / sx).pow(2) - ((y - cy) / sy).pow(2))
            val slant = -.1f - (a - .3f) * .34f
            if (a in .08f..(.5f) && abs(y - slant) < .072f) return .02f
            var tone = .62f + .75f * ridge(.32f, -.3f, .26f, .06f) + .6f * ridge(.45f, .12f, .12f, .08f) + .5f * ridge(0f, .08f, .035f, .2f) + .5f * ridge(0f, .9f, .16f, .07f)
            if (a < .012f && y < -.3f || abs(a - (.24f + (y + .93f) * .19f)) < .013f && y in -.93f..-.62f) tone *= .25f
            if (a < .27f && abs(y - MOUTH) < .024f) tone *= .15f
            return tone * (1 - .5f * CoreMood.step((a / wide(y) - .7f) / .3f))
        }
        private const val NEURONS = 58
        // In-between tones keep a grain from flickering as it turns through the light.
        private val SHADES =
            intArrayOf(0x8c4a0508.toInt(), 0xa67a0b0d.toInt(), 0xb8b01614.toInt(), 0xc8e0281c.toInt(), 0xd8ff4a30.toInt(), 0xe6ff8a64.toInt(), 0xf0ffc8ac.toInt())
                .let { tones ->
                    IntArray((tones.size - 1) * 3 + 1) { i ->
                        val a = tones[i / 3]
                        val b = tones[min(i / 3 + 1, tones.lastIndex)]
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
}
