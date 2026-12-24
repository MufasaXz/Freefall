package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeLayoutTest {
    private fun all(view: View): List<View> =
        listOf(view) +
            if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) }
            else emptyList()

    private fun home(theme: String = "Night", check: Home.() -> Unit) {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("setup", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("setup", true)
            .putBoolean("handsFree", false)
            .putBoolean("metBlu9", true)
            .putString("theme", theme)
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        try {
            Home(host.get(), theme).check()
        } finally {
            host.pause().stop().destroy()
        }
    }

    private inner class Home(val ui: Main, val theme: String) {
        val sky = ui.application as Sky
        val root: ViewGroup = ui.findViewById(android.R.id.content)
        val views
            get() = all(root)

        val box
            get() = views.filterIsInstance<Composer>().single()

        val input
            get() = views.filterIsInstance<EditText>().single()

        fun named(name: String) = views.first { it.contentDescription == name }

        fun keyboard(px: Int) {
            val insets =
                android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.systemBars(), android.graphics.Insets.of(0, 48, 0, 48))
                    .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, px))
                    .setVisible(android.view.WindowInsets.Type.ime(), px > 0)
                    .build()
            root.dispatchApplyWindowInsets(insets)
        }

        fun pass(ms: Long) {
            repeat((ms / 16).toInt()) {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                root.measure(exact(720), exact(1536))
                root.layout(0, 0, 720, 1536)
                root.draw(blank)
            }
        }

        private val blank = Canvas(Bitmap.createBitmap(72, 154, Bitmap.Config.ARGB_8888))

        private fun exact(px: Int) = View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY)

        fun save(name: String) {
            val dir = System.getenv("SKY_RENDER_DIR") ?: return
            val image = Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(image))
            File(dir, "layout-$theme-$name.png").outputStream().use {
                image.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun requestBoxFollowsListeningTypingAndChat() {
        for (mode in listOf("Night", "Day")) home(mode) {
            pass(400)
            save("arriving")
            pass(1600)
            save("home")
            assertEquals(Composer.Mode.SHEET, box.mode)
            assertTrue(named("Compare prices").isShown)

            sky.active = true
            sky.show("Listening…")
            pass(260)
            save("to-listening")
            pass(900)
            save("listening")
            assertEquals(Composer.Mode.LISTEN, box.mode)
            assertFalse(named("Settings").isShown)
            assertFalse(input.isShown)
            assertTrue(named("Stop listening").isShown)
            val mic = named("Pause")
            assertEquals(box.width / 2f, (mic.left + mic.right) / 2f, 2f)

            sky.active = false
            sky.show("")
            pass(1200)
            assertEquals(Composer.Mode.SHEET, box.mode)
            assertTrue(input.isShown)
            assertTrue(named("Settings").isShown)
            assertFalse(named("Stop listening").isShown)
            assertEquals(1f, named("Draw a whale").alpha, .01f)

            ui.chatWithBlu("hello")
            pass(1200)
            save("chat")
            assertEquals(Composer.Mode.ROW, box.mode)
            assertFalse(named("Compare prices").isShown)
            assertFalse(views.first { it is TextView && it.text == "Phones" }.isShown)
            ui.closeChat()
            pass(900)
            assertEquals(Composer.Mode.SHEET, box.mode)
            assertTrue(views.first { it is TextView && it.text == "Phones" }.isShown)
        }
    }

    @Test
    @Config(qualifiers = "w274dp-h590dp-xhdpi")
    fun narrowScreensKeepRoomToType() = home {
        pass(1600)
        save("narrow")
        assertEquals(Composer.Mode.SHEET, box.mode)
        assertTrue(input.width > box.width * .8f)
    }

    @Test
    fun activityScenesMoveThroughTheirWholeStory() {
        val context = RuntimeEnvironment.getApplication()
        val stories =
            mapOf(
                ActivityArt.SHOP to BluScene.SHOP_LOOP,
                ActivityArt.PAINT to BluScene.PAINT_LOOP,
                ActivityArt.SEND to BluScene.SHARE_LOOP,
            )
        for ((art, seconds) in stories) {
            val sheet = Bitmap.createBitmap(1360, 844, Bitmap.Config.ARGB_8888)
            sheet.eraseColor(android.graphics.Color.WHITE)
            var before: IntArray? = null
            for (i in 0 until 16) {
                val now = seconds * i / 16f
                val hero = BluIntro(context, false).apply { timeline = { now } }
                hero.layout(0, 0, 680, 422)
                hero.draw(Canvas(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)))
                hero.timeline = { 0f }
                hero.work(art, 1)
                hero.timeline = { now }
                val frame = Bitmap.createBitmap(680, 422, Bitmap.Config.ARGB_8888)
                hero.draw(Canvas(frame))
                val pixels = IntArray(680 * 422)
                frame.getPixels(pixels, 0, 680, 0, 0, 680, 422)
                before?.let { assertFalse("$art stopped at $i", it.contentEquals(pixels)) }
                before = pixels
                val c = Canvas(sheet)
                c.scale(.5f, .5f)
                c.drawBitmap(frame, (i % 4) * 680f, (i / 4) * 422f, null)
            }
            System.getenv("SKY_RENDER_DIR")?.let { dir ->
                File(dir, "story-$art.png").outputStream().use {
                    sheet.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }

    @Test
    fun aFingerSquishesBluAndLiftingItSettles() {
        val view = BluIntro(RuntimeEnvironment.getApplication(), false)
        var now = 5f
        view.timeline = { now }
        view.layout(0, 0, 680, 680)
        fun shot(): IntArray {
            val image = Bitmap.createBitmap(680, 680, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            return IntArray(680 * 680).also { image.getPixels(it, 0, 680, 0, 0, 680, 680) }
        }
        shot()
        fun send(action: Int) {
            val event = android.view.MotionEvent.obtain(0, 0, action, 420f, 300f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN)
        repeat(12) {
            now += .03f
            shot()
        }
        val pressed = shot()
        System.getenv("SKY_RENDER_DIR")?.let { dir ->
            File(dir, "touch.png").outputStream().use {
                Bitmap.createBitmap(pressed, 680, 680, Bitmap.Config.ARGB_8888)
                    .compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        send(android.view.MotionEvent.ACTION_CANCEL)
        repeat(6) {
            now += .03f
            shot()
        }
        assertFalse(pressed.contentEquals(shot()))
    }

    @Test
    fun everythingFitsAboveTheKeyboard() = home {
        pass(1600)
        input.requestFocus()
        keyboard(598)
        pass(900)
        save("keyboard")
        val scroller = views.filterIsInstance<android.widget.ScrollView>().first { box in all(it) }
        assertFalse(scroller.canScrollVertically(1) || scroller.canScrollVertically(-1))
        assertEquals(Composer.Mode.ROW, box.mode)
        keyboard(0)
        pass(900)
        assertEquals(Composer.Mode.SHEET, box.mode)
        input.clearFocus()
        sky.show("Voice input timed out. Try again or type. Set up offline voice in Settings.")
        pass(900)
        save("message")
        assertFalse(scroller.canScrollVertically(1) || scroller.canScrollVertically(-1))
    }

    @Test
    fun typingKeepsFocusWhileTheBoxChangesShape() = home {
        pass(1600)
        for (touch in listOf(true, false)) {
            org.robolectric.shadows.ShadowView.clickOn(input)
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().setInTouchMode(touch)
            input.requestFocus()
            assertTrue(input.hasFocus())
            input.append("h")
            box.change(Composer.Mode.ROW)
            pass(700)
            assertTrue("touch=$touch focus=${ui.currentFocus}", input.hasFocus())
            input.append("i")
            ui.refresh()
            pass(200)
            assertTrue("touch=$touch focus=${ui.currentFocus}", input.hasFocus())
            input.text.clear()
            box.change(Composer.Mode.SHEET)
            pass(700)
            assertTrue(input.hasFocus())
        }
    }

    @Test
    fun unfinishedCardsWaitForTheRestOfTheRequest() = home {
        pass(1600)
        named("Message someone").performClick()
        assertEquals("Send a message to ", input.text.toString())
        assertEquals(input.length(), input.selectionStart)
        assertFalse(sky.engine.working)
        named("Ask about a photo").performClick()
        assertEquals("image/*", shadowOf(ui).nextStartedActivity.type)
    }

    @Test
    fun spokenWordsStayWhileMoreArrive() {
        val prompt = HomePrompt(RuntimeEnvironment.getApplication())
        prompt.say("Open", live = true)
        prompt.say("Open Telegram and", live = true)
        assertEquals("Open Telegram and", prompt.text.toString())
    }

    @Test
    fun measuredCurvesHitTheirKeysWithoutOvershooting() {
        val track = Track(0f, 0f, 1f, 10f, 2f, 10f, 3f, 0f)
        assertEquals(0f, track.at(-1f), 0f)
        assertEquals(10f, track.at(1f), .001f)
        assertEquals(0f, track.at(9f), 0f)
        for (i in 0..300) assertTrue(track.at(i / 100f) in 0f..10.001f)
        assertEquals(0f, Arrival.climb(2.7f), .001f)
        assertTrue(Arrival.climb(1.4f) < -.35f)
        assertTrue(Arrival.climb(2f) > .07f)
        assertEquals(1f, Arrival.girth(3f), .001f)
    }

    @Test
    fun lightReachesItsFinalPictureEvenWhenFramesAreSkipped() {
        var now = 1000L
        val view = Backdrop(RuntimeEnvironment.getApplication())
        view.intro = true
        view.clock = { now }
        view.layout(0, 0, 360, 800)
        val image = Bitmap.createBitmap(360, 800, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        assertEquals(0, image.getPixel(180, 400) and 0xffffff)
        now += 9000
        view.draw(Canvas(image))
        assertTrue(android.graphics.Color.blue(image.getPixel(180, 400)) > 80)
    }

    @Test
    fun aStalledFrameDoesNotSkipTheOpening() {
        var now = 1000L
        val clock = FrameClock { now }
        assertEquals(0f, clock.seconds(), 0f)
        now += 16
        assertEquals(.016f, clock.seconds(), .0001f)
        now += 400
        assertEquals(.033f, clock.seconds(), .0001f)
        // Several views read one frame.
        assertEquals(.033f, clock.seconds(), .0001f)
        now += 5000
        assertTrue(clock.seconds() > 5f)
    }
}
