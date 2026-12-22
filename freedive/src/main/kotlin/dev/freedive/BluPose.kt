package dev.freedive

import kotlin.math.*

/** Independently positioned hands and facial features in the artwork's 160-unit viewport. */
class BluPose {
    enum class Move(val seconds: Float) {
        WAVE(1.65f),
        PEEK(1.85f),
        CLAP(1.48f),
        DANCE(2.1f),
        STRETCH(1.95f),
        WINK(1.25f),
        BOW(1.48f),
        CHEER(1.6f),
    }

    var leftX = 20f
    var leftY = 118f
    var rightX = 140f
    var rightY = 118f
    var roll = 0f
    var lift = 0f
    var lean = 0f
    var stretch = 0f
    var gazeX = 0f
    var gazeY = 0f
    var openLeft = 1f
    var openRight = 1f
    var grin = 0f

    fun reset() {
        leftX = 20f
        leftY = 118f
        rightX = 140f
        rightY = 118f
        roll = 0f
        lift = 0f
        lean = 0f
        stretch = 0f
        gazeX = 0f
        gazeY = 0f
        openLeft = 1f
        openRight = 1f
        grin = 0f
    }

    /** Carry the pose across an interruption, including a tap during another gesture. */
    fun blend(other: BluPose, weight: Float) {
        leftX += (other.leftX - leftX) * weight
        leftY += (other.leftY - leftY) * weight
        rightX += (other.rightX - rightX) * weight
        rightY += (other.rightY - rightY) * weight
        roll += (other.roll - roll) * weight
        lift += (other.lift - lift) * weight
        lean += (other.lean - lean) * weight
        stretch += (other.stretch - stretch) * weight
        gazeX += (other.gazeX - gazeX) * weight
        gazeY += (other.gazeY - gazeY) * weight
        openLeft += (other.openLeft - openLeft) * weight
        openRight += (other.openRight - openRight) * weight
        grin += (other.grin - grin) * weight
    }

    private fun ease(value: Float): Float {
        val v = value.coerceIn(0f, 1f)
        return v * v * (3 - 2 * v)
    }

    private fun hands(x: Float, y: Float, weight: Float) {
        leftX += (x - leftX) * weight
        rightX += (160 - x - rightX) * weight
        leftY += (y - leftY) * weight
        rightY += (y - rightY) * weight
    }

    /** Seconds into one gesture. Both ends return to the caller's resting pose. */
    fun play(move: Move, seconds: Float, weight: Float = 1f) {
        val t = seconds / move.seconds
        if (t <= 0f || t >= 1f || weight <= 0f) return
        val envelope = ease(t / .24f) * ease((1f - t) / .26f) * weight
        val phase = t * 2f * PI.toFloat()
        when (move) {
            Move.WAVE -> {
                val sweep = sin(phase * 2.4f - .71f)
                val windup = ease(t / .09f) * ease((.2f - t) / .11f) * weight
                val wrist = ease((t - .07f) / .23f) * ease((1f - t) / .32f) * weight
                val settle = ease((t - .79f) / .13f) * ease((1f - t) / .08f) * weight
                rightX += (151 + 12 * sweep - rightX) * wrist - 4 * windup
                rightY += (58 + 6 * sweep * sweep - rightY) * wrist + 4 * windup + 2 * settle
                stretch += .023f * wrist - .041f * windup - .018f * settle
                leftY += 4f * envelope
                roll -= (7 + sweep) * envelope
                gazeX += 4 * envelope
                lift += 4 * envelope
                grin = .68f * envelope
            }
            Move.PEEK -> {
                val cover = ease(t / .22f) * ease((.69f - t) / .16f) * weight
                val release = ease((t - .51f) / .18f) * ease((1f - t) / .24f) * weight
                gazeY += 5 * cover
                hands(55f, 61f + gazeY, cover)
                leftX += gazeX * cover
                rightX += gazeX * cover
                hands(6f, 83f, release)
                stretch += .045f * (release - cover)
                lift += 9 * release - 3 * cover
                grin = release
            }
            Move.CLAP -> {
                val clap = (.5f - .5f * cos(phase * 3f)).pow(2)
                hands(42 + 23 * clap, 100 - 5 * clap, envelope)
                stretch -= .043f * clap * envelope
                lift += 4 * (1f - clap) * envelope
                grin = (.48f + .45f * clap) * envelope
            }
            Move.DANCE -> {
                val swing = sin(phase * 2)
                val beat = sin(phase * 2 - .55f)
                lean = 12 * swing * envelope
                roll += 12 * beat * envelope
                leftX -= 15 * envelope
                rightX += 15 * envelope
                leftY -= (34 + 29 * swing) * envelope
                rightY -= (34 - 29 * swing) * envelope
                lift += 8 * swing * swing * envelope
                gazeX -= 7 * beat * envelope
                grin = .8f * envelope
            }
            Move.STRETCH -> {
                val reach = ease(t / .4f) * ease((.96f - t) / .3f) * weight
                hands(-2f + 16 * reach, 108 - 63 * reach, envelope)
                openLeft *= 1 - reach
                openRight *= 1 - reach
                stretch += .09f * reach
                gazeY -= 5 * reach
                roll += 6 * sin(phase) * reach
            }
            Move.WINK -> {
                val close = ease((t - .18f) / .12f) * ease((.68f - t) / .15f) * weight
                openRight *= 1f - close
                rightX += (126 - rightX) * envelope
                rightY += (43 - rightY) * envelope
                roll += 9f * envelope
                gazeX -= 3 * envelope
                grin = .58f * envelope
            }
            Move.BOW -> {
                val nod = ease((t - .06f) / .27f) * ease((.87f - t) / .31f) * weight
                hands(41f, 114f, envelope)
                gazeY += 17f * nod
                openLeft *= 1 - nod
                openRight *= 1 - nod
                stretch -= .12f * nod
                lift -= 9f * nod
            }
            Move.CHEER -> {
                // Crouch before takeoff, then trace a ballistic arc and absorb the landing.
                val u = ((t - .19f) / .53f).coerceIn(0f, 1f)
                val air = 4 * u * (1 - u)
                val crouch = ease(t / .13f) * ease((.23f - t) / .1f)
                val land = ease((t - .66f) / .1f) * ease((1 - t) / .24f)
                hands(10f, 121f - 70 * air, envelope)
                lift += (19 * air - 6 * (crouch + land)) * weight
                stretch += (.055f * air - .115f * (crouch + land)) * weight
                roll -= 6 * air * weight
                grin = air * weight
            }
        }
    }

    fun think(seconds: Float, weight: Float) {
        val sway = sin(seconds * 1.9f)
        val glance = 7 + 3 * sin(seconds * 1.2f)
        rightX += (94 + sway * 2 - rightX) * weight
        rightY += (91 + 2 * sway - rightY) * weight
        leftY += (122 - leftY) * weight
        gazeX += (glance - gazeX) * weight
        gazeY += (-9 - gazeY) * weight
        roll += (-8 + sway * 3 - roll) * weight
        lift += 2 * sway * weight
    }

    fun listen(level: Float, weight: Float) {
        val amount = level.coerceIn(0f, 1f)
        rightX += (136 - rightX) * weight
        rightY += (74 - 8 * amount - rightY) * weight
        leftY -= 7 * amount * weight
        roll += (8 - amount * 4) * weight
        gazeX += 4 * weight
        lift += 4 * amount * weight
    }
}
