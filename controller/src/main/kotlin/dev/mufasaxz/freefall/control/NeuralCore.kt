/*
 * The orb's shape, folds, colours and states are adapted from Open Ultron's neural orb
 * (https://github.com/codeWithNitish01/OpenUltron), Copyright 2026 Nitish, Apache License 2.0.
 * Changed for Freefall: drawn on an Android canvas with fewer grains instead of WebGL.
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
    fun draw(canvas: Canvas, x: Float, y: Float, radius: Float, effort: Float = 0f, voice: Float = 0f, turn: Float = 0f) {
        if (radius <= 0f) return
        advance(effort.coerceIn(0f, 1f), voice.coerceIn(0f, 1f))
        val t = clock
        val cloud = if (radius > 110f) large else small
        val morph = .13f + .52f * work + .05f * sin(t * .31f)
        val phase = flow
        val breath = 1 + .018f * sin(t * 1.15f) + .05f * sound
        val tilt = .3f * sin(t * .23f)
        aim(spin + turn, tilt)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius, radius)
        light.shader = veil
        canvas.drawCircle(0f, 0f, 1.45f, light)
        glow.shader = haze
        glow.alpha = (190 + 65 * max(work, sound)).toInt()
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
            val r = .9f * breath * (1 + swell) * (1 - seed[at + 3])
            place(bx * r, by * r, bz * r, morph, phase - seed[at + 5] * (.12f + .5f * morph))
            val depth = ((point[2] + 1.2f) / 2.4f).coerceIn(0f, 1f)
            val edge = min(1f, point[0] * point[0] + point[1] * point[1])
            // Lit from the upper left, with a crimson rim where the surface turns away.
            val lit = (-.5f * point[0] - .45f * point[1] + .5f * point[2]).coerceIn(0f, 1f)
            val shade = (.2f + .62f * lit + .24f * depth + .42f * edge * edge) * (.55f + .45f * seed[at + 4]) *
                (1 + .3f * sound + .25f * work)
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
            grains.color = 0x70ff3a1e
            canvas.drawLine(placed[a], placed[a + 1], placed[b], placed[b + 1], grains)
            val along = beat + i * .37f
            if ((along.toInt() * 7 + i) % 5 <= 1 + (3 * work).toInt()) {
                val u = along - floor(along)
                grains.strokeWidth = width * 2.3f
                grains.color = Color.argb((235 * sin(PI.toFloat() * u)).toInt(), 255, 176, 92)
                canvas.drawPoint(placed[a] + (placed[b] - placed[a]) * u, placed[a + 1] + (placed[b + 1] - placed[a + 1]) * u, grains)
            }
        }
        glow.shader = heart
        glow.alpha = (118 + 22 * sin(t * 1.7f) + 110 * max(work, sound)).toInt().coerceIn(0, 255)
        canvas.drawCircle(0f, 0f, .5f, glow)
        canvas.restore()
    }

    companion object {
        /** True while the person has chosen this character. Every small figure in the app follows it. */
        @Volatile @JvmStatic var chosen = false

        private const val TAU = (2 * PI).toFloat()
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
