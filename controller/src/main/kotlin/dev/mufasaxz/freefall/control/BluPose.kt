package dev.mufasaxz.freefall.control

import kotlin.math.*

/** Independently positioned hands and facial features in the artwork's 160-unit viewport. */
class BluPose {
    enum class Move(val seconds: Float) {
        WAVE(1.89f),
        PEEK(1.85f),
        CLAP(1.66f),
        DANCE(2.1f),
        STRETCH(1.95f),
        WINK(1.46f),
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
    var pout = 0f
    var grin = 0f
    /** How hard it is thinking, and how much sound it hears. */
    var effort = 0f
    var voice = 0f
    /** The same moment for the machine character, who has no hands. */
    val core = CoreMood()

    fun reset() {
        core.reset()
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
        pout = 0f
        grin = 0f
        effort = 0f
        voice = 0f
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
        pout += (other.pout - pout) * weight
        grin += (other.grin - grin) * weight
        core.blend(other.core, weight)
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

    // The hands swing out around the body on the way up, then take a shorter path down.
    // Position depends on time, so a missed frame cannot alter the pose or the next gesture.
    private fun arc(left: Boolean, x: Float, y: Float, reach: Float, bend: Float, weight: Float) {
        val u = reach.coerceIn(0f, 1f)
        val curved = 4f * u * (1f - u) * bend
        val amount = weight * u
        if (left) {
            leftX += (x - leftX) * amount - curved * weight
            leftY += (y - leftY) * amount
        } else {
            rightX += (x - rightX) * amount + curved * weight
            rightY += (y - rightY) * amount
        }
    }

    /** A smooth rise, hold and release. */
    private fun beat(t: Float, start: Float, top: Float, leave: Float, end: Float) =
        ease((t - start) / (top - start)) * ease((end - t) / (end - leave))

    fun play(move: Move, seconds: Float, weight: Float = 1f) {
        core.play(CoreMood.Act.entries[move.ordinal % CoreMood.Act.entries.size], seconds, weight)
        val t = seconds / move.seconds
        if (t <= 0f || t >= 1f || weight <= 0f) return
        val envelope = beat(t, 0f, .24f, .74f, 1f) * weight
        val phase = t * 2f * PI.toFloat()
        when (move) {
            Move.WAVE -> {
                val wrist = beat(t, .056f, .295f, .692f, .944f)
                val u = ((t - .255f) / .46f).coerceIn(0f, 1f)
                val sweep = cos(3f * PI.toFloat() * u) * (1 - .26f * u)
                val windup = beat(t, 0f, .082f, .092f, .19f)
                val settle = beat(t, .809f, .927f, .932f, 1f)
                arc(
                    false,
                    150.5f + 12f * sweep,
                    56f + 7f * sweep * sweep + 2.1f * sin(u * 6.28f),
                    wrist,
                    if (t < .5f) 8f else 2.8f,
                    weight,
                )
                rightX -= weight * (3f * windup + 2f * settle)
                rightY += weight * (4f * windup + 3f * settle)
                leftX -= envelope * (2.8f + 1.4f * sweep)
                leftY += envelope * (3f - 2f * sweep)
                stretch += weight * (.023f * wrist - .041f * windup - .018f * settle)
                roll -= (7 + sweep) * envelope
                gazeX += 4 * envelope
                lift += 4 * envelope
                grin = .68f * envelope
            }
            Move.PEEK -> {
                val a = beat(t, 0f, .256f, .486f, .714f)
                val b = beat(t, .049f, .305f, .55f, .77f)
                val open = beat(t, .54f, .737f, .773f, 1f)
                val cover = (a + b) * .5f * weight
                gazeY += 5 * cover
                arc(true, 55f + gazeX, 61f + gazeY, a, 10f, weight)
                arc(false, 105f + gazeX, 61f + gazeY, b, 10f, weight)
                hands(9f, 84f, open * weight)
                stretch += .045f * (open * weight - cover)
                lift += 9 * open * weight - 3 * cover
                grin = open * weight
            }
            Move.CLAP -> {
                val clap = beat(t, .16f, .326f, .351f, .487f) + beat(t, .505f, .661f, .686f, .861f)
                val swing = beat(t, 0f, .19f, .798f, 1f) * weight
                hands(43f + 23.5f * clap, 96f + 4.5f * clap, swing)
                stretch -= .043f * clap * weight
                lift += 4 * (1f - clap) * envelope
                grin = (.48f + .45f * clap) * envelope
            }
            Move.DANCE -> {
                val swing = sin(phase * 2)
                val rhythm = sin(phase * 2 - .55f)
                lean = 10 * swing * envelope
                roll += 10 * rhythm * envelope
                leftX -= (9f + 5.3f * cos(phase * 2)) * envelope
                rightX += (9f - 5.3f * cos(phase * 2 - .41f)) * envelope
                leftY -= (33 + 26 * sin(phase * 2 - .27f)) * envelope
                rightY -= (33 - 26 * sin(phase * 2 - .68f)) * envelope
                lift += 8 * swing * swing * envelope
                gazeX -= 7 * rhythm * envelope
                grin = .8f * envelope
            }
            Move.STRETCH -> {
                val a = beat(t, .01f, .382f, .608f, .925f)
                val b = beat(t, .062f, .445f, .677f, .98f)
                val reach = (a + b) * .5f * weight
                arc(true, 17f, 48f, a, 13f, weight)
                arc(false, 143f, 45f, b, 12f, weight)
                openLeft *= 1 - reach
                openRight *= 1 - reach
                stretch += .09f * reach
                gazeY -= 5 * reach
                roll += 6 * sin(phase) * reach
            }
            Move.WINK -> {
                val close = beat(t, .22f, .34f, .63f, .79f) * weight
                val salute = beat(t, .02f, .322f, .668f, .973f)
                openRight *= 1 - close
                arc(
                    false,
                    126f + 3 * sin(phase),
                    46f + 3 * cos(phase * 2),
                    salute,
                    if (t < .5f) 17f else 10f,
                    weight,
                )
                leftX += 3 * envelope
                leftY += 3 * envelope
                roll += 9f * envelope
                gazeX -= 3 * envelope
                grin = .58f * envelope
            }
            Move.BOW -> {
                val nod = beat(t, .06f, .33f, .56f, .87f) * weight
                val tuck = beat(t, .02f, .31f, .683f, .99f)
                hands(42f + 3f * nod, 109f + 8f * nod, tuck * weight)
                gazeY += 17f * nod
                openLeft *= 1 - nod
                openRight *= 1 - nod
                stretch -= .12f * nod
                lift -= 9f * nod
            }
            Move.CHEER -> {
                val u = ((t - .19f) / .53f).coerceIn(0f, 1f)
                val air = 4 * u * (1 - u)
                val crouch = beat(t, 0f, .125f, .132f, .23f)
                val land = beat(t, .66f, .76f, .774f, 1f)
                arc(true, 15f, 48f, beat(t, .148f, .418f, .502f, .774f), 9f, weight)
                arc(false, 145f, 50f, beat(t, .18f, .45f, .53f, .80f), 10f, weight)
                leftY += (5 * crouch + 4 * land) * weight
                rightY += (5 * crouch + 4 * land) * weight
                lift += (19 * air - 6 * (crouch + land)) * weight
                stretch += (.055f * air - .115f * (crouch + land)) * weight
                roll -= 6 * air * weight
                grin = air * weight
            }
        }
    }

    enum class Reaction {
        GIGGLE,
        PROTEST,
        POUT,
        LAUGH,
    }

    /** Short, interruptible expressions. A hand at each cheek, then a mock frown. */
    fun react(reaction: Reaction, seconds: Float, duration: Float) {
        val amount = beat(seconds, 0f, .21f, duration - .26f, duration)
        if (amount <= 0f) return
        val wave = seconds * PI.toFloat()
        when (reaction) {
            Reaction.GIGGLE,
            Reaction.LAUGH -> {
                val big = reaction == Reaction.LAUGH
                val chuckle = sin(wave * 5.1f)
                val bob = chuckle * chuckle
                val intensity = if (big) 1f else .73f
                val at = (if (big) 79f else 92f)
                arc(true, 46f + 4 * chuckle, at - 5 * bob, amount, 8f, 1f)
                arc(false, 114f + 4 * chuckle, at - 5 * sin(wave * 5.1f - .47f), amount, 9f, 1f)
                openLeft *= 1 - amount
                openRight *= 1 - amount
                grin = (.78f + .22f * chuckle) * amount
                roll += sin(wave * 2.7f) * 7f * amount * intensity
                lift += (1 + 7 * bob) * amount * intensity
                stretch += (bob - .5f) * .125f * amount
            }
            Reaction.PROTEST -> {
                arc(true, 23f + 7 * cos(wave * 3), 77f - 5 * sin(wave * 3), amount, 6f, 1f)
                arc(false, 137f + 7 * cos(wave * 3), 77f + 5 * sin(wave * 3), amount, 6f, 1f)
                roll -= sin(wave * 3) * 6 * amount
                grin = .48f * amount
                openRight *= 1 - .92f * amount
            }
            Reaction.POUT -> {
                pout = amount
                hands(36f, 110f, amount)
                roll -= 3.8f * amount
                gazeY += 4 * amount
                stretch -= .062f * amount
                lean += 1.9f * sin(wave * 8) * amount
            }
        }
    }

    fun think(seconds: Float, weight: Float) {
        effort = weight
        val sway = sin(seconds * 1.9f)
        val glance = 7 + 3 * sin(seconds * 1.2f)
        arc(false, 96f + sway * 2f, 91f + 2f * sway, weight, 5f, 1f)
        leftY += (122 - leftY) * weight
        gazeX += (glance - gazeX) * weight
        gazeY += (-9 - gazeY) * weight
        roll += (-8 + sway * 3 - roll) * weight
        lift += 2 * sway * weight
    }

    fun listen(level: Float, weight: Float) {
        val amount = level.coerceIn(0f, 1f)
        voice = weight * (.25f + .75f * amount)
        arc(false, 136f + 3f * amount, 74f - 8f * amount, weight, 10f, 1f)
        leftX -= amount * 2 * weight
        leftY -= 7 * amount * weight
        roll += (8 - amount * 4) * weight
        gazeX += 4 * weight
        lift += 4 * amount * weight
    }
}
