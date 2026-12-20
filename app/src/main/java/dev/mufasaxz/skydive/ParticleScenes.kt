package dev.mufasaxz.skydive

import kotlin.math.*

/** Normalized x, y and brightness for each particle. All scenes share the same buffers. */
class ParticleScenes {
    enum class Scene {
        GLOBE,
        SQUARE,
        CIRCLE,
        WAVE,
        ORBITS,
        DOG,
    }

    companion object {
        const val COUNT = 1152
        private const val TAU = 6.2831853f
        private const val PERIOD = 5.6f
    }

    private val scenes = Scene.entries
    private val current = FloatArray(3 * COUNT)
    private val next = FloatArray(current.size)
    private val sound = FloatArray(current.size)
    private val light = FloatArray(COUNT) { .5f + .5f * sin(it * 33.67f) }
    private val unitX = FloatArray(COUNT) { cos(it * 2.3999632f) }
    private val unitY = FloatArray(COUNT) { sin(it * 2.3999632f) }
    private val ringX = FloatArray(COUNT) { cos(TAU * (it % 144) / 144) }
    private val ringY = FloatArray(COUNT) { sin(TAU * (it % 144) / 144) }
    private val orbits = floatArrayOf(.34f, .57f, .84f, 1.14f)
    private var out = current
    private var index = 0

    fun frame(time: Float, active: Float, volume: Float): FloatArray {
        val position = time / PERIOD
        val id = position.toInt() % scenes.size
        val fade = ((position % 1 - .73f) / .27f).coerceIn(0f, 1f)
        render(scenes[id], time, current)
        if (fade > 0) {
            render(scenes[(id + 1) % scenes.size], time, next)
            blend(next, fade)
        }
        if (active > 0) {
            out = sound
            index = 0
            wave(time, volume)
            blend(sound, active)
        }
        return current
    }

    private fun blend(to: FloatArray, f: Float) {
        val ease = f * f * (3 - 2 * f)
        for (i in current.indices) current[i] += (to[i] - current[i]) * ease
    }

    private fun point(x: Float, y: Float, depth: Float) {
        out[index++] = x
        out[index++] = y
        out[index++] = depth
    }

    private fun render(scene: Scene, t: Float, dst: FloatArray) {
        index = 0
        out = dst
        when (scene) {
            Scene.GLOBE -> {
                val a = t * .24f
                val c = cos(a)
                val s = sin(a)
                for (i in 0 until COUNT) {
                    val y = 1 - (i + .5f) / 576
                    val r = sqrt(1 - y * y)
                    val z = (unitY[i] * c + unitX[i] * s) * r
                    val b = (1 + .036f * sin(y * 7 + t * 1.6f + z * 2)) * (.96f + .16f * z)
                    point((unitX[i] * c - unitY[i] * s) * r * b, y * b, (z + 1) * .5f)
                }
            }
            Scene.SQUARE,
            Scene.CIRCLE -> {
                val square = scene == Scene.SQUARE
                for (i in 0 until COUNT) {
                    val row = i / 144
                    val a = (i % 144) * TAU / 144
                    val phase = a * 4 + t * 2 - row * .5f
                    val radius = (.46f + .077f * row + .033f * sin(phase))
                    val r =
                        if (square) radius * .89f / max(abs(ringX[i]), abs(ringY[i])) else radius
                    point(r * ringX[i], r * ringY[i], .51f + .38f * cos(phase) + .1f * light[i])
                }
            }
            Scene.WAVE -> wave(t, 0f)
            Scene.ORBITS -> {
                disc(192, 0f, 0f, .19f, .19f, 1f)
                for (j in 0..3) {
                    val r = orbits[j]
                    val n = 96 + 64 * j
                    for (i in 0 until n) {
                        val a = TAU * i / n
                        val x = r * cos(a)
                        val y = r * sin(a) * .65f
                        point(x * .96f + y * .28f, y * .96f - x * .28f, .17f + .14f * sin(a + t))
                    }
                    val a = t * (1.4f - j * .31f) + j * 2.4f
                    val x = r * cos(a)
                    val y = r * sin(a) * .65f
                    val size = .055f + .013f * j
                    disc(48, x * .96f + y * .28f, y * .96f - x * .28f, size, size, .89f)
                }
            }
            Scene.DOG -> dog(t)
        }
        check(index == dst.size)
    }

    private fun wave(t: Float, volume: Float) {
        for (i in 0 until COUNT) {
            val u = (i % 72) / 71f
            val phase = u * 8 + t * 3 + i / 72 * .19f
            val y =
                (sin(phase) * (.32f + volume * .33f) +
                    cos(phase * 1.8f) * .11f +
                    (i / 72 - 7.5f) * .042f) * sin(u * 3.141593f)
            point((u - .5f) * 2.48f, y, .5f + .36f * cos(phase) + light[i] * .13f)
        }
    }

    private fun disc(n: Int, x: Float, y: Float, rx: Float, ry: Float, shade: Float) {
        for (i in 0 until n) {
            val r = sqrt((i + .5f) / n)
            point(x + unitX[i] * r * rx, y + unitY[i] * r * ry, shade - .42f * r + .12f * light[i])
        }
    }

    private fun stroke(
        n: Int,
        x: Float,
        y: Float,
        x2: Float,
        y2: Float,
        width: Float,
        end: Float,
        shade: Float,
    ) {
        val dx = x2 - x
        val dy = y2 - y
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(.001f)
        for (i in 0 until n) {
            val u = (i + .5f) / n
            val v = (((i * .618034f) % 1) * 2 - 1) * (width + (end - width) * u) / len
            point(x + dx * u - dy * v, y + dy * u + dx * v, shade - .27f * light[i])
        }
    }

    // Side view. Paired legs move in opposite phases with independently flexing hocks and paws.
    private fun dog(t: Float) {
        val cycle = t * 8f
        val bob = .055f * sin(2 * cycle)
        val head = bob - .39f + .04f * sin(cycle)
        val ear = .08f * cos(2 * cycle)
        disc(230, -.1f, bob - .08f, .57f, .196f, .78f)
        disc(90, .28f, bob - .05f, .217f, .25f, .87f)
        stroke(105, .30f, bob - .08f, .55f, head, .185f, .125f, .93f)
        disc(105, .625f, head, .188f, .167f, .94f)
        stroke(54, .715f, head + .042f, .957f, head + .026f, .093f, .057f, 1f)
        stroke(38, .56f, head - .1f, .283f, head + ear, .08f, .018f, .63f)
        disc(10, .721f, head - .044f, .032f, .032f, .07f)
        disc(10, .959f, head - .01f, .038f, .033f, .4f)
        for (i in 0 until 70) {
            val u = i / 69f
            point(
                -.53f - .595f * u,
                bob - .11f - .23f * u +
                    .11f * sin(cycle + u * 4) * u +
                    .14f * (light[i] - .5f) * (1 - u),
                .8f,
            )
        }
        for (leg in 0..3) {
            val front = leg < 2
            val phase = cycle + (leg % 2) * 3.141593f + if (front) 0f else 2.15f
            val hip = if (front) .285f else -.437f
            val reach = sin(phase)
            val lift = max(0f, cos(phase))
            val kneeX = hip + reach * .215f + if (front) -.05f else .114f
            val kneeY = bob + .287f - lift * .094f
            val footX = hip + .451f * reach + if (front) .085f else -.065f
            val footY = .622f - .246f * lift - .105f * abs(reach)
            val shade = if (leg % 2 == 0) .5f else .99f
            stroke(55, hip, bob - .059f, kneeX, kneeY, if (front) .105f else .155f, .052f, shade)
            stroke(40, kneeX, kneeY, footX, footY, .054f, .032f, shade)
            stroke(15, footX, footY, footX + .11f, footY + .021f, .037f, .03f, shade)
        }
    }
}
