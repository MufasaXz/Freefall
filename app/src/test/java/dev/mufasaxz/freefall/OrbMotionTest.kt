package dev.mufasaxz.freefall

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import dev.mufasaxz.freefall.control.NeuralCore
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrbMotionTest {
    /** The orb used to jump to a new angle whenever it began to think, worse the longer the phone was on. */
    @Test
    fun theOrbNeverJumpsWhenItStartsThinkingOrListening() {
        ShadowSystemClock.advanceBy(Duration.ofMinutes(50))
        val core = NeuralCore()
        val sheet = Bitmap.createBitmap(1500, 300, Bitmap.Config.ARGB_8888)
        fun frame(effort: Float, voice: Float): IntArray {
            ShadowSystemClock.advanceBy(Duration.ofMillis(16))
            val image = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
            image.eraseColor(Color.BLACK)
            core.draw(Canvas(image), 150f, 150f, 118f, effort, voice)
            return IntArray(300 * 300).also { image.getPixels(it, 0, 300, 0, 0, 300, 300) }
        }
        // Average over 20-pixel tiles, so this follows the shape and light rather than single grains.
        fun tiles(a: IntArray) =
            DoubleArray(225) { t ->
                var sum = 0.0
                for (y in 0 until 20) for (x in 0 until 20) sum += Color.red(a[(t / 15 * 20 + y) * 300 + t % 15 * 20 + x])
                sum / 400
            }
        fun change(a: IntArray, b: IntArray) = tiles(a).zip(tiles(b).asIterable()) { p, q -> kotlin.math.abs(p - q) }.average()
        var before = frame(0f, 0f)
        val still = mutableListOf<Double>()
        val switching = mutableListOf<Double>()
        for (i in 0 until 60) {
            val now = if (i < 20) frame(0f, 0f) else if (i < 40) frame(1f, 0f) else frame(0f, 1f)
            (if (i in 1..19) still else if (i in 20..23 || i in 40..43) switching else null)?.add(change(before, now))
            before = now
            if (i % 12 == 11) sheet.setPixels(now, 0, 300, i / 12 * 300, 0, 300, 300)
        }
        assertTrue("The orb moves", still.average() > .01)
        assertTrue("$switching against ${still.max()}", switching.max() < 4)
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "orb.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
    }
}
