package dev.mufasaxz.skydive

import android.content.Context
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import java.io.File
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BluRenderTest {
    private val context
        get() = RuntimeEnvironment.getApplication() as Context

    private fun render(name: String, width: Int, height: Int, draw: (Canvas) -> Unit): Bitmap {
        val frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(frame))
        System.getenv("SKY_RENDER_DIR")?.let { dir ->
            File(dir, "$name.png").outputStream().use {
                check(frame.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        return frame
    }

    @Test
    fun adaptiveIconMasksKeepFaceAndHeartVisible() {
        val icon = context.getDrawable(R.drawable.icon) as AdaptiveIconDrawable
        val masks =
            render("blu-icons", 768, 256) { canvas ->
                for (i in 0..2) {
                    canvas.save()
                    canvas.translate(i * 256f, 0f)
                    val radius = if (i == 1) 56f else 128f
                    canvas.clipPath(
                        Path().apply {
                            addRoundRect(0f, 0f, 256f, 256f, radius, radius, Path.Direction.CW)
                        }
                    )
                    if (i == 2) {
                        canvas.drawColor(Color.rgb(25, 55, 81))
                        icon.monochrome!!.apply {
                            setBounds(-64, -64, 320, 320)
                            draw(canvas)
                        }
                    } else {
                        for (layer in listOf(icon.background, icon.foreground)) {
                            layer.setBounds(-64, -64, 320, 320)
                            layer.draw(canvas)
                        }
                    }
                    canvas.restore()
                }
            }
        assertEquals(0, Color.alpha(masks.getPixel(0, 0)))
        for (i in 0..2) {
            val x = 256 * i
            val eye = masks.getPixel(x + 92, 101)
            val cheek = masks.getPixel(x + 121, 94)
            val heart = masks.getPixel(x + 128, 180)
            assertTrue(Color.red(eye) < 80)
            assertTrue(Color.red(cheek) > 160)
            if (i == 2) assertTrue(Color.red(heart) < 70) else assertTrue(Color.red(heart) > 230)
        }
    }

    @Test
    fun avatarAndDartRenderAndDrawingsReplay() {
        val intro = BluIntro(context)
        intro.layout(0, 0, 640, 650)
        val a = render("seed", 640, 650, intro::draw)
        ShadowSystemClock.advanceBy(Duration.ofMillis(1850))
        val b = render("blu", 640, 650, intro::draw)
        assertFalse(a.sameAs(b))
        context
            .getSharedPreferences("setup", Context.MODE_PRIVATE)
            .edit()
            .putString("theme", "Night")
            .commit()
        val orb = Particles(context)
        orb.layout(0, 0, 640, 550)
        val frames = mutableListOf<Bitmap>()
        for (id in 0..2) {
            if (id > 0) orb.performClick()
            frames.add(
                render("scene$id", 640, 550) { c ->
                    for (i in 1..23) {
                        c.drawColor(0xff09142e.toInt())
                        orb.time += .05f
                        orb.drawFrame(c, 640f, 550f)
                    }
                }
            )
        }
        assertFalse(frames[0].sameAs(frames[1]))
        assertFalse(frames[0].sameAs(frames[2]))
        val pad = DotSketch(context)
        pad.layout(0, 0, 640, 640)
        for (shape in listOf("whale", "blu", "dart")) {
            pad.load(Markings.illustration(shape))
            ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
            render("draw-$shape", 640, 640, pad::draw)
            assertNotNull(pad.export())
            pad.undo()
            assertNull(pad.export())
        }
    }

    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @Test
    fun modelOptionsAndPhoneToolsOpenWithoutAModelOrMic() {
        val options = Robolectric.buildActivity(dev.freedive.PipSettings::class.java).setup()
        val ui = options.get()
        assertTrue(ui.resources.getBoolean(dev.freedive.R.bool.blu_controls))
        assertNotNull(ui.findViewById<View>(dev.freedive.R.id.control_model))
        assertNotNull(ui.findViewById<View>(dev.freedive.R.id.control_access))
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 720, 1536)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(Duration.ofSeconds(1))
        render("control", 720, 1536, root::draw)
        assertFalse(dev.freedive.BluControl.usingMicrophone)
        assertFalse(dev.freedive.BluControl.submit("Open calendar"))
        options.pause().stop().destroy()

        val tools = Robolectric.buildActivity(dev.freedive.MainActivity::class.java).setup()
        val field = tools.get().findViewById<android.widget.EditText>(dev.freedive.R.id.command)
        field.setText("18 × 4")
        assertTrue(
            all(tools.get().window.decorView).filterIsInstance<TextView>().any {
                it.text.contains("72")
            }
        )
        assertFalse(dev.freedive.BluControl.usingMicrophone)
        tools.pause().stop().destroy()
    }

    @Test
    fun dayModeAndPrivateGeminiSetup() {
        val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
        prefs
            .edit()
            .putString("theme", "Day")
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        fun draw(name: String) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, 1536)
            all(root).forEach {
                it.animate().cancel()
                it.alpha = 1f
                it.translationY = 0f
            }
            render(name, 720, 1536, root::draw)
        }
        draw("day")
        val app = ui.application as Sky
        app.engine.run("guide mode")
        app.engine.run("open telegram and find the Cricket group")
        assertTrue(app.status.startsWith("Open Telegram"))
        assertNull(org.robolectric.Shadows.shadowOf(ui).nextStartedActivity)
        app.engine.run("drive mode")
        assertFalse(app.guide)
        all(root).filterIsInstance<TextView>().first { it.text == "Connect Gemini" }.performClick()
        draw("gemini")
        val field = all(root).filterIsInstance<android.widget.EditText>().single()
        assertFalse(field.isSaveEnabled)
        assertTrue(
            ui.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
        )
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, field.importantForAutofill)
        all(root)
            .filterIsInstance<TextView>()
            .first { it.text == "Sign in to Google AI Studio" }
            .performClick()
        assertEquals(
            "https://aistudio.google.com/apikey",
            org.robolectric.Shadows.shadowOf(ui).nextStartedActivity.dataString,
        )
        host.pause().stop().destroy()
    }

    @Test
    fun intentGrantsAccessOnlyToSelectedImage() {
        val uri = android.net.Uri.parse("content://test/images/5")
        val intent = attachment(context, uri, "image/*")
        assertEquals("image/*", intent.type)
        assertEquals(uri, intent.clipData!!.getItemAt(0).uri)
        assertEquals(
            uri,
            intent.getParcelableExtra(
                android.content.Intent.EXTRA_STREAM,
                android.net.Uri::class.java,
            ),
        )
        assertEquals(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
    }

    // Optional fixed-clock optical review of the real Android view hierarchy.
    @Test
    fun exportIntroMotion() {
        val directory = System.getenv("FREEFALL_MOTION_DIR") ?: return
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val root = host.get().findViewById<ViewGroup>(android.R.id.content)
        val background = all(root).filterIsInstance<Backdrop>().single()
        val bitmap = Bitmap.createBitmap(540, 1152, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(.75f, .75f)
        var now = 0L
        background.clock = { now }
        for (index in 0 until 472) {
            now = index * 1000L / 60
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, 1536)
            root.draw(canvas)
            File(directory, "%04d.png".format(java.util.Locale.ROOT, index)).outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        host.pause().stop().destroy()
    }

    @Test
    fun homeAndTools() {
        val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
        prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("handsFree", false)
            .putBoolean("metBlu9", false)
            .putString("theme", "Night")
            .commit()
        val controller = Robolectric.buildActivity(Main::class.java).setup()
        val ui = controller.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        fun find(label: String) = all(root).filterIsInstance<TextView>().first { it.text == label }
        fun frame(file: String) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 720, 1536)
            all(root).forEach {
                it.animate().cancel()
                it.alpha = 1f
                it.translationY = 0f
            }
            render(file, 720, 1536, root::draw)
        }
        frame("first")
        ShadowSystemClock.advanceBy(Duration.ofMillis(3450))
        frame("welcome")
        find("Continue").performClick()
        frame("home")
        val app = ui.application as Sky
        app.active = true
        app.show("Listening…")
        app.border.sync()
        frame("listening")
        app.active = false
        app.border.sync()
        app.show("")
        all(root).first { it.contentDescription == "More options" }.performClick()
        val menu = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val choices = all(menu.window!!.decorView).filterIsInstance<TextView>()
        assertTrue(choices.any { it.text == "Phone tools" })
        val models = choices.first { it.text == "Models & access" }
        ((models.parent as View).parent as View).performClick()
        assertEquals(
            dev.freedive.PipSettings::class.java.name,
            org.robolectric.Shadows.shadowOf(ui).nextStartedActivity.component?.className,
        )
        assertFalse(menu.isShowing)
        assertNotNull(find("Float Blu"))
        assertNotNull(find("Phones"))
        all(root).first { it.contentDescription == "Settings" }.performClick()
        frame("settings")
        assertFalse(
            all(root).filterIsInstance<TextView>().any {
                it.text == "Meet Blu" || it.text == "Floating assistant"
            }
        )
        ui.onBackPressedDispatcher.onBackPressed()
        find("Draw").performClick()
        find("Whale").performClick()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        frame("canvas")
        assertNotNull(find("Save PNG"))
        controller.pause().stop().destroy()
    }
}
