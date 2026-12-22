package dev.mufasaxz.freefall

import kotlin.math.*

/** Normalized x, y and brightness for each particle. All scenes share the same buffers. */
class ParticleScenes {
    enum class Scene {
        BLU,
        GLOBE,
        DART,
        SQUARE,
        CIRCLE,
        WAVE,
        ORBITS,
        DOG,
    }

    companion object {
        const val COUNT = 1152
        private const val TAU = 6.2831853f
        const val PERIOD = 5.6f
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

    fun frame(
        time: Float,
        active: Float,
        volume: Float,
        position: Float = time / PERIOD,
    ): FloatArray {
        val id = position.toInt() % scenes.size
        val fade = ((position % 1 - .73f) / .27f).coerceIn(0f, 1f)
        render(scenes[id], time, current)
        if (fade > 0) {
            render(scenes[(id + 1) % scenes.size], time, next)
            // Stagger the departure of rows, then gather them on the new surface.
            for (i in 0 until COUNT) {
                val f = ((fade - light[i] * .19f) / .81f).coerceIn(0f, 1f)
                val smooth = f * f * f * (10 + f * (6 * f - 15))
                val arc = sin(f * 3.1415927f) * (.08f + .18f * light[i])
                val j = 3 * i
                for (k in j..j + 2) current[k] += (next[k] - current[k]) * smooth
                current[j] = (current[j] + arc * unitX[i]).coerceIn(-1.31f, 1.31f)
                current[j + 1] = (current[j + 1] + arc * unitY[i]).coerceIn(-1.17f, 1.17f)
            }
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
            Scene.BLU -> blu(t)
            Scene.DART -> dart(t)
            Scene.GLOBE -> {
                val tilt = .46f * sin(t * .63f + .6f)
                val roll = .58f * cos(t * .57f)
                val ct = cos(tilt)
                val st = sin(tilt)
                val cr = cos(roll)
                val sr = sin(roll)
                for (row in 0 until 24) {
                    val latitude = asin((row + .5f) / 12f - 1f)
                    val y = sin(latitude)
                    val radius = cos(latitude)
                    for (column in 0 until 48) {
                        val lon = TAU * column / 48f + t * .46f + latitude * .26f
                        val x = radius * cos(lon)
                        val z = radius * sin(lon)
                        val depth = y * st + z * ct
                        val v = y * ct - z * st
                        val scale = .988f / (1 - .13f * depth)
                        point(
                            (x * cr - v * sr) * scale,
                            (v * cr + x * sr) * scale,
                            .49f + .5f * depth,
                        )
                    }
                }
            }
            Scene.SQUARE,
            Scene.CIRCLE -> {
                val square = scene == Scene.SQUARE
                val turn = .14f * sin(t * .92f)
                val c = cos(turn)
                val s = sin(turn)
                for (i in 0 until COUNT) {
                    val row = i / 144
                    val phase = (i % 144) * TAU / 144 - t * 1.5f - row * .31f
                    val r = .505f + .069f * row + .018f * sin(t * 2 + row * .28f)
                    val shade = .54f + .32f * cos(phase * 2) + row * .018f
                    if (square) {
                        val v = (i % 36) / 18f - 1
                        val side = (i % 144) / 36
                        val x =
                            when (side) {
                                0 -> v
                                1 -> 1f
                                2 -> -v
                                else -> -1f
                            }
                        val y =
                            when (side) {
                                0 -> -1f
                                1 -> v
                                2 -> 1f
                                else -> -v
                            }
                        val scale = .82f * r * (1 - .045f * abs(v).pow(12))
                        point((x * c - y * s) * scale, (x * s + y * c) * scale, shade)
                    } else point(r * ringX[i], r * ringY[i], shade)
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

    // A small pitch and a moving gaze give the dot portrait depth, even at rest.
    private fun blu(t: Float) {
        val bob = .054f * sin(t * 2.3f)
        val yaw = .075f * sin(t * 1.5f)
        val blink = (abs((t + .6f) % 3.6f - 1.8f) * 8f).coerceIn(.12f, 1f)
        for (layer in 0..4) {
            val inner = layer >= 3
            val rx = .91f - .05f * layer - if (inner) .05f else 0f
            val ry = .725f - .05f * layer - if (inner) .091f else 0f
            for (i in 0 until 128) {
                val a = TAU * i / 128
                val x = cos(a)
                val y = sin(a)
                val round = 1f + .125f * sin(2 * a).pow(2)
                point(
                    x * rx * round + yaw * layer * .22f,
                    .11f + y * ry * round + bob,
                    .69f - .18f * y + .13f * sin(a + t * 2 + layer),
                )
            }
        }
        for (side in -1..1 step 2) {
            for (i in 0 until 48) {
                val a = TAU * i / 48
                point(side * (.984f + .084f * cos(a)), .13f + bob + .28f * sin(a), .6f)
            }
            disc(84, .308f * side + yaw, .094f + bob, .105f, .18f * blink, 1f)
        }
        for (i in 0 until 48) {
            val x = (i % 24) / 11.5f - 1
            point(x * .11f + yaw, .324f + bob - .06f * x * x + .032f * (i / 24), .98f)
        }
        for (i in -1..1) {
            val r = if (i == 0) .106f else .062f
            disc(40, i * .265f, -.90f + .07f * abs(i) + bob + .037f * sin(4 * t + i), r, r, 1f)
        }
        for (i in 0 until 80) {
            val a = TAU * i / 80 + t * .42f
            point(
                1.235f * cos(a),
                .89f * sin(a) - .24f * cos(a) + .11f,
                .24f + .20f * sin(4 * a + t),
            )
        }
    }

    // Four folded surfaces bank around the spine. Each trail samples an earlier
    // flight position so that its curve follows the dart through the turn.
    private fun dart(t: Float) {
        val yaw = .13f * sin(t * 1.35f)
        val lift = .15f * sin(t * 2.15f)
        val bank = .76f + .35f * sin(t * 1.65f)
        val sinBank = sin(bank)
        val cosBank = cos(bank)
        for (panel in 0..3) {
            val side = if (panel < 2) -1f else 1f
            val fold = panel % 2 == 1
            for (i in 0 until 192) {
                val u = sqrt((i + .5f) / 192)
                val v = (i * .618034f) % 1
                val x = 1.09f - u * (if (fold) 1.45f else 1.38f + v * .43f)
                val y = u * side * (if (fold) .08f * v else .08f + v * .77f)
                val z = u * (if (fold) (1 - v) * .32f else -.12f * v)
                val depth = y * sinBank + z * cosBank
                point(
                    x + yaw,
                    lift + y * cosBank + z * sinBank - x * .32f,
                    (if (fold) .42f else .77f) + .17f * depth + .12f * light[i],
                )
            }
        }
        for (trail in -1..1) for (i in 0 until 128) {
            val u = i / 127f
            val past = t - u * .88f
            val x = -.28f - u * .9f + .1f * sin(past * 1.35f)
            val y = .15f * sin(past * 2.15f) - .32f * x + trail * (.07f + .14f * u)
            point(x, y + (light[i] - .5f) * .11f * u, (1 - u) * (.5f + .25f * sin(20 * u - t * 8)))
        }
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
