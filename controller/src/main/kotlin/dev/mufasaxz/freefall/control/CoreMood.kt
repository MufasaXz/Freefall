package dev.mufasaxz.freefall.control

import kotlin.math.*

/** What the machine character is doing beyond resting: his face, his temper and his moves. All from 0 to 1. */
class CoreMood {
    /** The grains gather into a face. */
    var mask = 0f
    /** How far the mouth is open. */
    var jaw = 0f
    /** Narrow, bright eyes and lightning. */
    var anger = 0f
    var storm = 0f
    /** How far he leans toward the person. */
    var loom = 0f
    /** Seconds since the last shock wave, or negative. */
    var shock = -1f
    /** Place of the scanning line from top to bottom, or negative. */
    var scan = -1f
    /** The two halves move apart and show the core. */
    var split = 0f
    /** Grains drawn out into a turning double thread. */
    var helix = 0f
    /** Rings of light around him. */
    var rings = 0f
    var yaw = 0f
    var pitch = 0f
    /** A finger near him, in units of his radius. */
    var press = 0f
    var touchX = 0f
    var touchY = 0f

    fun reset() {
        mask = 0f; jaw = 0f; anger = 0f; storm = 0f; loom = 0f; shock = -1f; scan = -1f
        split = 0f; helix = 0f; rings = 0f; yaw = 0f; pitch = 0f; press = 0f; touchX = 0f; touchY = 0f
    }

    /** Carries a moment over into the next one, so an interrupted move never snaps back. */
    fun blend(o: CoreMood, w: Float) {
        mask += (o.mask - mask) * w
        jaw += (o.jaw - jaw) * w
        anger += (o.anger - anger) * w
        storm += (o.storm - storm) * w
        loom += (o.loom - loom) * w
        split += (o.split - split) * w
        helix += (o.helix - helix) * w
        rings += (o.rings - rings) * w
        yaw += (o.yaw - yaw) * w
        pitch += (o.pitch - pitch) * w
    }

    enum class Act(val seconds: Float) { GLARE(3.8f), SCAN(2.6f), SPLIT(2.8f), HELIX(3.4f), PULSE(2.4f), STORM(3f), LOOK(4.4f), RINGS(3.2f) }

    fun play(act: Act, t: Float, weight: Float = 1f) {
        if (t <= 0f || t >= act.seconds || weight <= 0f) return
        val on = envelope(t, .45f, act.seconds, .7f) * weight
        when (act) {
            Act.GLARE -> { mask = max(mask, on); anger = max(anger, on * step((t - 1.3f) / .3f)); yaw += .34f * sin(t * 1.5f) * on; loom += .05f * on }
            Act.SCAN -> { scan = ((t - .2f) / 2f).takeIf { it in 0f..1f } ?: -1f; rings = max(rings, .6f * on) }
            Act.SPLIT -> { split = max(split, envelope(t, .8f, act.seconds, .5f) * weight); storm = max(storm, .5f * on); if (t > 2.32f) shock = t - 2.32f }
            Act.HELIX -> { helix = max(helix, envelope(t, 1f, act.seconds, 1f) * weight); rings = max(rings, .5f * on) }
            Act.PULSE -> { shock = t % .78f; loom += .05f * sin(t * 8f).coerceAtLeast(0f) * on }
            Act.STORM -> { storm = max(storm, on); anger = max(anger, on); rings = max(rings, on); loom += .06f * on }
            Act.LOOK -> {
                mask = max(mask, on)
                // The head turns in quick, exact movements and then holds still.
                yaw += on * (.55f * step((t - .9f) / .22f) - 1.1f * step((t - 2f) / .26f) + .55f * step((t - 3.1f) / .22f))
                pitch += on * .12f * sin(t * 1.1f)
            }
            Act.RINGS -> { rings = max(rings, on); storm = max(storm, .3f * on) }
        }
    }

    /** A threat grows with each poke. [stage] is 0 to 3 and [t] the seconds since he began to speak. */
    fun threaten(stage: Int, t: Float, duration: Float) {
        val on = envelope(t, .5f, duration, .55f)
        if (on <= 0f) return
        mask = max(mask, on)
        val talking = envelope(t, .55f, duration - .35f, .2f)
        jaw = max(jaw, talking * speech(t))
        anger = max(anger, on * (.3f + .23f * stage))
        rings = max(rings, on * (if (stage >= 1) .75f else .35f))
        loom += on * (.04f + .035f * stage)
        yaw += on * (if (stage == 1) .3f * sin(t * .9f) else .12f * sin(t * .8f))
        pitch += on * (if (stage == 0) -.1f else .08f)
        if (stage == 1) scan = ((t - .8f) / 1.7f).takeIf { it in 0f..1f } ?: -1f
        if (stage >= 2) storm = max(storm, on * (if (stage == 3) 1f else .55f))
        if (stage == 3) shock = if (t < 1f) t else if (t > duration - .5f) t - (duration - .5f) else (t % 1.6f)
    }

    companion object {
        fun step(value: Float): Float { val v = value.coerceIn(0f, 1f); return v * v * (3 - 2 * v) }

        fun envelope(t: Float, rise: Float, end: Float, fall: Float) = step(t / rise) * step((end - t) / fall)

        /** The rhythm of slow speech: syllables that open quickly, close softly and sometimes rest. */
        fun speech(t: Float): Float {
            val word = .5f + .5f * sin(t * 2.3f + 1.4f * sin(t * .9f))
            return (abs(sin(t * 8.6f + .8f * sin(t * 3.1f))) * step((word - .16f) / .24f)).coerceIn(0f, 1f)
        }
    }
}
