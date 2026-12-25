/*
 * The orb's shape, folds, colours and states are adapted from Open Ultron's neural orb
 * (https://github.com/codeWithNitish01/OpenUltron), Copyright 2026 Nitish, Apache License 2.0.
 * Changed for Freefall: drawn on an Android canvas with fewer grains instead of WebGL.
 */
package dev.mufasaxz.freefall.control

import android.animation.ValueAnimator
import android.graphics.*
import android.os.SystemClock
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
    private fun place(x0: Float, y0: Float, z0: Float, morph: Float, phase: Float, yaw: Float, pitch: Float) {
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
        val x1 = x * cos(yaw) + z * sin(yaw)
        val z1 = -x * sin(yaw) + z * cos(yaw)
        val z2 = y * sin(pitch) + z1 * cos(pitch)
        val near = 3.4f / (3.4f - z2)
        point[0] = x1 * near
        point[1] = (y * cos(pitch) - z1 * sin(pitch)) * near
        point[2] = z2
    }

    /** [radius] is the resting surface. [effort] is thinking and [voice] is sound heard or spoken, both from 0 to 1. */
    fun draw(canvas: Canvas, x: Float, y: Float, radius: Float, effort: Float = 0f, voice: Float = 0f, turn: Float = 0f) {
        if (radius <= 0f) return
        val t = if (ValueAnimator.areAnimatorsEnabled()) SystemClock.uptimeMillis() % 3_600_000L / 1000f else 6f
        val cloud = if (radius > 110f) large else small
        val morph = .1f + .6f * effort.coerceIn(0f, 1f)
        val yaw = t * (.32f + .5f * effort) + turn
        val pitch = .3f * sin(t * .23f)
        val phase = t * (.35f + .5f * effort)
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(radius, radius)
        light.shader = veil
        canvas.drawCircle(0f, 0f, 1.45f, light)
        glow.shader = haze
        glow.alpha = (190 + 65 * max(effort, voice)).toInt()
        canvas.drawCircle(0f, 0f, 1.45f, glow)

        sizes.fill(0)
        val seed = cloud.seed
        for (i in 0 until cloud.count) {
            val at = i * 6
            val bx = seed[at]
            val by = seed[at + 1]
            val bz = seed[at + 2]
            val swell = .1f * sin(2.1f * bx + 1.3f * by + t * .9f) * cos(1.7f * bz - t * .6f) +
                .065f * sin(3.3f * by - 2.2f * bz + t * 1.1f) +
                .06f * (1 - by * by) * cos(5 * bx - 3 * bz + t * .7f) +
                voice * .09f * sin(6 * by + 4 * bx + t * 9)
            val r = .9f * (1 + swell) * (1 - seed[at + 3])
            place(bx * r, by * r, bz * r, morph, phase - seed[at + 5] * (.12f + .5f * morph), yaw, pitch)
            val depth = ((point[2] + 1.2f) / 2.4f).coerceIn(0f, 1f)
            val edge = min(1f, point[0] * point[0] + point[1] * point[1])
            // Lit from the upper left, with a crimson rim where the surface turns away.
            val lit = (-.5f * point[0] - .45f * point[1] + .5f * point[2]).coerceIn(0f, 1f)
            val shade = (.2f + .62f * lit + .24f * depth + .42f * edge * edge) * (.55f + .45f * seed[at + 4]) *
                (1 + .3f * voice + .25f * effort)
            val group = (shade * SHADES.size).toInt().coerceIn(0, SHADES.lastIndex)
            val n = sizes[group]
            groups[group][n] = point[0]
            groups[group][n + 1] = point[1]
            sizes[group] = n + 2
        }
        grains.strokeWidth = (if (cloud === large) .0165f else .029f).coerceAtLeast(1.1f / radius)
        for (i in SHADES.indices) {
            grains.color = SHADES[i]
            canvas.drawPoints(groups[i], 0, sizes[i], grains)
        }

        for (i in 0 until NEURONS) {
            place(neurons[i * 3], neurons[i * 3 + 1], neurons[i * 3 + 2], morph * .5f, phase, yaw * 1.2f, pitch)
            placed[i * 2] = point[0]
            placed[i * 2 + 1] = point[1]
        }
        val width = grains.strokeWidth
        for (i in links.indices step 2) {
            val a = links[i] * 2
            val b = links[i + 1] * 2
            grains.strokeWidth = width * .62f
            grains.color = 0x70ff3a1e
            canvas.drawLine(placed[a], placed[a + 1], placed[b], placed[b + 1], grains)
            val beat = t * (.5f + 1.5f * effort + voice) + i * .37f
            if ((beat.toInt() * 7 + i) % 5 <= 1 + (3 * effort).toInt()) {
                val u = beat - floor(beat)
                grains.strokeWidth = width * 2.3f
                grains.color = Color.argb((235 * sin(PI.toFloat() * u)).toInt(), 255, 176, 92)
                canvas.drawPoint(placed[a] + (placed[b] - placed[a]) * u, placed[a + 1] + (placed[b + 1] - placed[a + 1]) * u, grains)
            }
        }
        glow.shader = heart
        glow.alpha = (118 + 22 * sin(t * 1.7f) + 110 * max(effort, voice)).toInt().coerceIn(0, 255)
        canvas.drawCircle(0f, 0f, .5f, glow)
        canvas.restore()
    }

    companion object {
        /** True while the person has chosen this character. Every small figure in the app follows it. */
        @Volatile @JvmStatic var chosen = false

        private const val TAU = (2 * PI).toFloat()
        private const val NEURONS = 58
        private val SHADES =
            intArrayOf(0x8c4a0508.toInt(), 0xa67a0b0d.toInt(), 0xb8b01614.toInt(), 0xc8e0281c.toInt(), 0xd8ff4a30.toInt(), 0xe6ff8a64.toInt(), 0xf0ffc8ac.toInt())
    }
}
