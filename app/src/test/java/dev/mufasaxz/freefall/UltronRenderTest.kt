package dev.mufasaxz.freefall

import android.graphics.*
import dev.mufasaxz.freefall.control.CoreMood
import dev.mufasaxz.freefall.control.NeuralCore
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Sky::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UltronRenderTest {
    private val side = 460

    private fun frame(core: NeuralCore, set: CoreMood.() -> Unit): Bitmap {
        val image = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        image.eraseColor(0xff0a0304.toInt())
        core.draw(Canvas(image), side / 2f, side / 2f, side * .33f, 0f, 0f, 0f, CoreMood().apply(set))
        return image
    }

    private fun light(image: Bitmap, x: Float, y: Float, half: Int = 6): Double {
        val cx = (side * (.5f + .33f * x)).toInt()
        val cy = (side * (.5f + .33f * y)).toInt()
        var sum = 0.0
        for (i in -half..half) for (j in -half..half) sum += Color.green(image.getPixel(cx + i, cy + j))
        return sum / ((2 * half + 1) * (2 * half + 1))
    }

    private fun save(name: String, images: List<Bitmap>, columns: Int = 4) {
        val dir = System.getenv("SKY_RENDER_DIR") ?: return
        val sheet = Bitmap.createBitmap(side * columns, side * ((images.size + columns - 1) / columns), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        images.forEachIndexed { i, b -> canvas.drawBitmap(b, (i % columns * side).toFloat(), (i / columns * side).toFloat(), null) }
        File(dir, name).outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theGrainsBecomeAFaceWithBurningEyesThatSpeaks() {
        val core = NeuralCore()
        val shots = mutableListOf<Bitmap>()
        frame(core) {}
        ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
        shots += frame(core) {}
        for (t in listOf(.2f, .35f, .6f, 1.2f, 1.9f, 2.6f, 3.3f)) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(150))
            shots += frame(core) { threaten(2, t, 5f) }
        }
        save("ultron-face.png", shots)
        val face = frame(core) { mask = 1f; anger = .5f }
        for (x in listOf(-.31f, .31f)) assertTrue("eye at $x", light(face, x, -.1f) > 90)
        assertTrue("The armour around the eyes is darker", light(face, .31f, -.1f) > 1.6 * light(face, .31f, .2f))
        val shut = frame(core) { mask = 1f }
        val open = frame(core) { mask = 1f; jaw = 1f }
        assertTrue("The mouth opens", light(open, .03f, .68f, 5) > light(shut, .03f, .68f, 5) + 20)
    }

    @Test
    fun everyMoveIsSeenAndEndsWhereItBegan() {
        for (act in CoreMood.Act.entries) {
            val shots = mutableListOf<Bitmap>()
            val core = NeuralCore()
            frame(core) {}
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            for (i in 0..7) {
                ShadowSystemClock.advanceBy(Duration.ofMillis(60))
                shots += frame(core) { play(act, act.seconds * i / 7f) }
            }
            save("ultron-${act.name.lowercase()}.png", shots)
            val rest = CoreMood()
            val end = CoreMood().apply { play(act, act.seconds * .9995f) }
            for ((a, b) in listOf(rest.mask to end.mask, rest.split to end.split, rest.helix to end.helix, rest.storm to end.storm, rest.loom to end.loom, rest.yaw to end.yaw))
                assertTrue("$act ends calmly", kotlin.math.abs(a - b) < .03f)
        }
    }

    @Test
    fun threatsGrowWithEveryPoke() {
        val loom = (0..3).map { CoreMood().apply { threaten(it, 2f, 5f) } }
        assertTrue(loom.zipWithNext().all { (a, b) -> b.loom > a.loom && b.anger > a.anger })
        assertTrue(loom.all { it.mask > .95f })
    }

    /** Eight quick taps on the page: every threat is shown and spoken in turn, and nobody giggles. */
    @Test
    fun pokingHimOnThePageBringsThreats() {
        val sky = org.robolectric.RuntimeEnvironment.getApplication() as Sky
        sky.become(Persona.ULTRON)
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        try {
            val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup()
            val art = BluIntro(activity.get())
            val said = mutableListOf<String>()
            art.onReaction = { said += it }
            activity.get().setContentView(art)
            art.measure(android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY))
            art.layout(0, 0, 720, 720)
            var time = 4f
            art.timeline = { time }
            val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            val shots = mutableListOf<Bitmap>()
            fun run(seconds: Float, shoot: Boolean = false) {
                repeat((seconds * 20).toInt()) {
                    time += .05f
                    looper.idleFor(Duration.ofMillis(50))
                    val full = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
                    full.eraseColor(0xff0a0304.toInt())
                    art.draw(Canvas(full))
                    if (shoot && it % 24 == 23) shots += Bitmap.createScaledBitmap(full, side, side, true)
                }
            }
            run(1f)
            repeat(8) { art.performClick(); run(.15f) }
            run(19f, true)
            save("ultron-page.png", shots)
            assertEquals(Tickle.threats.take(4).map { it.first }, said)
        } finally {
            sky.become(Persona.BLU)
            org.robolectric.shadows.ShadowChoreographer.setPaused(false)
        }
    }
}
