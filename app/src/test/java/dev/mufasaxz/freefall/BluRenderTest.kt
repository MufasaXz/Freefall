package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.mufasaxz.freefall.control.BluPose.Move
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
    fun captureMotionSamples() {
        val out = System.getenv("FREEFALL_MOTION_DIR") ?: return
        val frame = Bitmap.createBitmap(720, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(frame)
        val face = context.resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
        val heading =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(face, 640, false)
            }
        var index = 0
        fun emit(title: String) {
            heading.textSize = 26f
            heading.color = 0xffbba4fe.toInt()
            c.drawText("Freefall", 360f, 76f, heading)
            heading.textSize = 32f
            heading.color = Color.WHITE
            c.drawText(title, 360f, 654f, heading)
            File(out, "${index++}.png").outputStream().use {
                frame.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            ShadowSystemClock.advanceBy(Duration.ofNanos(1_000_000_000L / 60))
        }
        for ((art, title, count) in
            listOf(
                Triple(ActivityArt.SEND, "Sharing with two phones", 159),
                Triple(ActivityArt.RECEIVE, "Receiving a file", 159),
                Triple(ActivityArt.PAINT, "Painting", 288),
            )) {
            val hero = BluIntro(context, false)
            hero.work(art, if (art == ActivityArt.SEND) 2 else 1, 0)
            hero.layout(0, 0, 680, 420)
            for (i in 0 until count) {
                hero.timeline = { i / 60f }
                frame.eraseColor(0xff100e1d.toInt())
                c.save()
                c.translate(20f, 150f)
                hero.draw(c)
                c.restore()
                emit(title)
            }
        }
        val board = ChalkBoard(context)
        board.solve(requireNotNull(Study.local("solve 2x + 3 = 11")))
        board.measure(View.MeasureSpec.makeMeasureSpec(614, View.MeasureSpec.EXACTLY), 0)
        board.layout(0, 0, 614, board.measuredHeight)
        repeat(294) {
            frame.eraseColor(0xff100e1d.toInt())
            c.save()
            c.translate(53f, 360f - board.height / 2f)
            board.draw(c)
            c.restore()
            emit("Blackboard")
        }
        frame.recycle()
    }

    @Test
    fun workScenesRenderAtPhoneAndTabletSizes() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        for (mode in ActivityArt.entries) {
            val hero =
                BluIntro(context, false).apply {
                    work(mode, 2, 67)
                    timeline = { 1.9f }
                }
            hero.layout(0, 0, 680, 422)
            render("scene-${mode.name}", 680, 422) { hero.draw(it) }
        }
    }

    @Test
    fun paintingArmsStayOnTheirOwnSides() {
        val hero = BluIntro(context, false).apply { work(ActivityArt.PAINT) }
        hero.layout(0, 0, 680, 422)
        // Waiting, dipping, reaching, two sweeps, the far corner and the proud step back.
        val beats = listOf(.02f, .25f, .56f, .9f, 1.3f, 1.65f, 3.2f, 4.6f, 7.9f)
        render("painting", 680 * 3, 422 * 3) { c ->
            c.drawColor(0xff4b3485.toInt())
            beats.forEachIndexed { i, at ->
                hero.timeline = { at }
                c.save()
                c.translate(680f * (i % 3), 422f * (i / 3))
                hero.draw(c)
                c.restore()
            }
        }
    }

    @Test
    fun dependencyMotionContinuesThroughVerificationAndCheersWhenReady() {
        val sky = context as Sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .putString("theme", "Night")
            .commit()
        val activity = Robolectric.buildActivity(Main::class.java).setup()
        try {
            val root = activity.get().findViewById<ViewGroup>(android.R.id.content)
            val hero = all(root).filterIsInstance<BluIntro>().single()
            val frames = System.getenv("FREEFALL_SETUP_DIR")
            val voice = SetupDownloads.Source.VOICE
            val img = Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)
            val c = Canvas(img)
            val samples =
                mapOf(
                    90 to "setup-mid",
                    211 to "setup-install",
                    244 to "setup-check",
                    282 to "setup-ready",
                )
            var waiting: Bitmap? = null
            for (index in 0..320) {
                ShadowSystemClock.advanceBy(Duration.ofNanos(1_000_000_000L / 60))
                val step =
                    when {
                        index < 206 -> DownloadStep.bytes(index.toLong(), 206)
                        index < 250 -> DownloadStep.finishing()
                        else -> DownloadStep.complete()
                    }
                sky.downloads.report(voice, step)
                if (frames == null && index !in samples && index > 0) continue
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(img.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(img.height, View.MeasureSpec.EXACTLY),
                )
                root.layout(0, 0, img.width, img.height)
                all(root).forEach {
                    it.animate().cancel()
                    it.alpha = 1f
                    it.translationY = 0f
                }
                root.draw(c)
                assertEquals(step.description, hero.contentDescription)
                samples[index]?.let { render(it, img.width, img.height, root::draw) }
                if (index == 211)
                    waiting = Bitmap.createBitmap(img, hero.left, hero.top, hero.width, hero.height)
                if (index == 244) {
                    assertEquals(99, sky.downloads.current?.percent)
                    assertFalse(
                        waiting!!.sameAs(
                            Bitmap.createBitmap(img, hero.left, hero.top, hero.width, hero.height)
                        )
                    )
                }
                if (frames != null)
                    File(frames, "%04d.png".format(java.util.Locale.ROOT, index))
                        .outputStream()
                        .use { check(img.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
            assertTrue(all(root).filterIsInstance<TextView>().any { it.text == "Ready!" })
        } finally {
            activity.pause().stop().destroy()
        }
    }

    @Test
    fun completedDownloadsDoNotClearAnotherJobOrRetry() {
        val downloads = SetupDownloads {}
        val clock = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        val voice = SetupDownloads.Source.VOICE
        val device = SetupDownloads.Source.DEVICE
        downloads.report(device, DownloadStep.bytes(1, 0))
        downloads.report(voice, DownloadStep.complete())
        assertEquals(-1, downloads.current?.percent)
        clock.idleFor(Duration.ofMillis(1300))
        assertEquals(-1, downloads.current?.percent)
        downloads.report(device, DownloadStep.bytes(998, 998))
        assertEquals(99, downloads.current?.percent)
        downloads.report(device, DownloadStep.complete())
        clock.idleFor(Duration.ofMillis(400))
        assertEquals(100, downloads.current?.percent)
        downloads.report(device, DownloadStep(20))
        clock.idleFor(Duration.ofMillis(900))
        assertEquals(20, downloads.current?.percent)
        downloads.report(device, null)
        assertNull(downloads.current)
        downloads.report(voice, DownloadStep.complete())
        clock.idleFor(Duration.ofMillis(1300))
        assertNull(downloads.current)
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
        val options = Robolectric.buildActivity(dev.mufasaxz.freefall.control.PipSettings::class.java).setup()
        val ui = options.get()
        assertTrue(ui.resources.getBoolean(dev.mufasaxz.freefall.control.R.bool.blu_controls))
        assertNotNull(ui.findViewById<View>(dev.mufasaxz.freefall.control.R.id.control_model))
        assertNotNull(ui.findViewById<View>(dev.mufasaxz.freefall.control.R.id.control_access))
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 720, 1536)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(Duration.ofSeconds(1))
        render("control", 720, 1536, root::draw)
        assertFalse(dev.mufasaxz.freefall.control.BluControl.usingMicrophone)
        assertFalse(dev.mufasaxz.freefall.control.BluControl.submit("Open calendar"))
        options.pause().stop().destroy()

        val tools = Robolectric.buildActivity(dev.mufasaxz.freefall.control.MainActivity::class.java).setup()
        val field = tools.get().findViewById<android.widget.EditText>(dev.mufasaxz.freefall.control.R.id.command)
        field.setText("18 × 4")
        assertTrue(
            all(tools.get().window.decorView).filterIsInstance<TextView>().any {
                it.text.contains("72")
            }
        )
        assertFalse(dev.mufasaxz.freefall.control.BluControl.usingMicrophone)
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
        draw("day-opening")
        ShadowSystemClock.advanceBy(Duration.ofMillis(1160))
        draw("day")
        val wordmark = all(root).filterIsInstance<TextView>().single { it.text == "Freefall" }
        assertTrue((wordmark.parent as ViewGroup).getChildAt(0) === wordmark)
        assertEquals(1, wordmark.lineCount)
        assertTrue(wordmark.compoundDrawables.all { it == null })
        val app = ui.application as Sky
        app.engine.run("guide mode")
        app.engine.run("open telegram and find the Cricket group")
        assertTrue(app.status.startsWith("Open Telegram"))
        assertNull(org.robolectric.Shadows.shadowOf(ui).nextStartedActivity)
        app.engine.run("drive mode")
        assertFalse(app.guide)
        draw("mode-drive")
        val sample =
            all(root).filterIsInstance<TextView>().first {
                it.text == "Compare prices for a blue shirt"
            }
        assertNull(org.robolectric.Shadows.shadowOf(ui).nextStartedActivity)
        sample.performClick()
        val editor = all(root).filterIsInstance<android.widget.EditText>().single()
        assertEquals("Compare prices for a blue shirt", editor.text.toString())
        assertNull(org.robolectric.Shadows.shadowOf(ui).nextStartedActivity)
        editor.text.clear()
        all(root).filterIsInstance<TextView>().first { it.text == "Connect AI" }.performClick()
        draw("providers-day")
        fun press(text: String) =
            all(root).filterIsInstance<TextView>().first { it.text == text }.performClick()
        fun choose(text: String) {
            val label = all(root).filterIsInstance<TextView>().first { it.text == text }
            (label.parent as View).performClick()
            press("Connect $text")
        }
        press("Connect Gemini")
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
        ui.onBackPressedDispatcher.onBackPressed()
        choose("Muse")
        draw("muse-setup")
        ui.onBackPressedDispatcher.onBackPressed()
        choose("AgentRouter")
        draw("agentrouter-setup")
        ui.onBackPressedDispatcher.onBackPressed()
        choose("ChatGPT")
        draw("openai")
        val openAiKey = all(root).filterIsInstance<android.widget.EditText>().single()
        assertFalse(openAiKey.isSaveEnabled)
        openAiKey.setText("AIza-fake-wrong-provider")
        all(root).filterIsInstance<TextView>().first { it.text == "Connect OpenAI" }.performClick()
        assertNotNull(openAiKey.error)
        all(root)
            .filterIsInstance<TextView>()
            .first { it.text == "Get an OpenAI API key" }
            .performClick()
        assertEquals(
            "https://platform.openai.com/api-keys",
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

    @Test
    fun eightDistinctTapGesturesAndRestingHands() {
        var now = 0f
        val view =
            BluIntro(context, false).apply {
                timeline = { now }
                layout(0, 0, 360, 324)
            }
        val frames = mutableListOf<Bitmap>()
        render("blu-rest", view.width, view.height, view::draw)
        for (move in Move.entries) {
            assertTrue(view.performClick())
            now +=
                move.seconds *
                    when (move) {
                        Move.PEEK -> .38f
                        Move.DANCE -> .36f
                        else -> .5f
                    }
            val frame = render("move-${move.name}", view.width, view.height, view::draw)
            assertTrue(frames.none { frame.sameAs(it) })
            frames.add(frame)
            now += move.seconds
            view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))
        }
        assertEquals(8, frames.size)
        render("gestures", view.width * 4, view.height * 2) { canvas ->
            canvas.drawColor(Palette.NIGHT.base)
            for ((index, frame) in frames.withIndex()) canvas.drawBitmap(
                frame,
                (index % 4) * view.width.toFloat(),
                (index / 4) * view.height.toFloat(),
                null,
            )
        }
    }

    @Test
    fun pairedTaskMotionInDayAndNight() {
        val directory = System.getenv("FREEFALL_TASK_DIR")
        val sky = context as Sky
        for (mode in listOf("Night", "Day")) {
            sky.prefs
                .edit()
                .putBoolean("setup", true)
                .putBoolean("metBlu9", true)
                .putBoolean("handsFree", false)
                .putString("theme", mode)
                .commit()
            val service = Robolectric.buildService(Session::class.java).create()
            val mesh = service.get().mesh
            var packet: org.json.JSONObject? = null
            mesh.peers["Phone 2"] =
                Mesh.Link("animation", "Wi-Fi", { packet = org.json.JSONObject(it) }, {})
            val host = Robolectric.buildActivity(Main::class.java).setup()
            try {
                val root = host.get().findViewById<ViewGroup>(android.R.id.content)
                val art = all(root).filterIsInstance<BluIntro>().single()
                var index = 0
                art.timeline = { 2.5f + index / 60f }
                fun layout() {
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
                }
                val image = Bitmap.createBitmap(720, 1536, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(image)
                val samples =
                    mapOf(0 to "rest", 46 to "throw", 92 to "wait", 129 to "start", 214 to "pause")
                fun draw() {
                    layout()
                    root.draw(canvas)
                    val sample = samples[index]
                    if (sample != null && System.getenv("SKY_RENDER_DIR") != null)
                        File(System.getenv("SKY_RENDER_DIR"), "task-$mode-$sample.png")
                            .outputStream()
                            .use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    if (directory != null && mode == "Night")
                        File(directory, "%04d.png".format(java.util.Locale.ROOT, index))
                            .outputStream()
                            .use { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                }
                fun reply(state: String) {
                    val id = requireNotNull(packet).getString("id")
                    mesh.receive(
                        "Phone 2",
                        org.json
                            .JSONObject()
                            .put("type", "receipt")
                            .put("value", state)
                            .put("id", id)
                            .toString(),
                    )
                }
                layout()
                root.draw(canvas)
                ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
                for (frame in 0..279) {
                    index = frame
                    ShadowSystemClock.advanceBy(Duration.ofNanos(1_000_000_000L / 60))
                    when (frame) {
                        14 -> {
                            sky.engine.run(
                                "Open YouTube and GitHub in separate tabs on my other phone"
                            )
                            assertEquals(PhoneSignal.SENDING, sky.phoneSignal)
                        }
                        62 -> {
                            reply("review")
                            assertEquals(PhoneSignal.WAITING, sky.phoneSignal)
                        }
                        110 -> {
                            reply("started")
                            assertEquals(PhoneSignal.STARTED, sky.phoneSignal)
                        }
                        154 -> sky.engine.run("On Phone 2, open Chrome")
                        160 -> reply("declined")
                        232 -> {
                            sky.show("")
                            assertNull(sky.phoneSignal)
                            art.performing = true
                        }
                    }
                    if (directory != null && mode == "Night" || frame in samples || frame % 12 == 0)
                        draw()
                }
                val mini = TaskBlu(host.get())
                mini.layout(0, 0, 128, 128)
                render("mini-$mode", 128, 128) {
                    it.drawColor(context.palette().card)
                    mini.drawFrame(it, 128f, 128f)
                }
                all(root).filterIsInstance<TextView>().first { it.text == "Phones" }.performClick()
                layout()
                render("paired-$mode", 720, 1536, root::draw)
            } finally {
                host.pause().stop().destroy()
                service.destroy()
            }
        }
    }

    @Test
    fun exportHomeGestures() {
        val directory = System.getenv("FREEFALL_GESTURE_DIR") ?: return
        context
            .getSharedPreferences("setup", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("metBlu9", true)
            .putBoolean("setup", true)
            .putBoolean("handsFree", false)
            .putString("theme", "Night")
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val root = host.get().findViewById<ViewGroup>(android.R.id.content)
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
        val art = all(root).filterIsInstance<BluIntro>().single()
        var index = 0
        art.timeline = { index / 60f }
        val bitmap = Bitmap.createBitmap(540, 1152, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(.75f, .75f)
        fun frames(count: Int) {
            repeat(count) {
                ShadowSystemClock.advanceBy(Duration.ofNanos(1_000_000_000L / 60))
                root.draw(canvas)
                File(directory, "%04d.png".format(java.util.Locale.ROOT, index++))
                    .outputStream()
                    .use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            }
        }
        frames(80)
        for (move in Move.entries) {
            art.performClick()
            frames((move.seconds * 60f).toInt() + 14)
        }
        val input = all(root).filterIsInstance<android.widget.EditText>().single()
        input.setText("Draw a sleeping kitten")
        frames(58)
        all(root).first { it.contentDescription == "Send request" }.performClick()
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
        frames(573)
        host.pause().stop().destroy()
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
    fun splitWindowCoordinatesScaleWithoutMovingOntoAnotherApp() {
        val frame = ScreenFrame("store", 4, 0, Rect(0, 800, 1080, 2080), Rect(0, 0, 1080, 2160))
        assertEquals(Rect(0, 400, 540, 1040), frame.crop(540, 1080))
        assertEquals(Rect(80, 1020, 280, 1480), frame.map(Rect(40, 110, 140, 340), 540, 640))
        assertNull(frame.map(Rect(100, 90, 560, 600), 540, 640))
        assertNull(frame.map(Rect(1, 2, 10, 30), 0, 0))
        assertNotEquals(frame, frame.copy(rotation = 2))
        assertNotEquals(frame, frame.copy(window = 7))
        assertNull(frame.copy(bounds = Rect(-10, 400, 800, 1000)).crop(540, 1080))
    }

    @Test
    fun actionablePriceResults() {
        val sample =
            Page(
                12,
                listOf(
                    Control("Indigo linen shirt ₹1,299"),
                    Control("Blue cotton shirt ₹750"),
                    Control("Light blue checked shirt ₹899"),
                ),
            )
        val data = PriceList(Shop.FLIPKART.pkg, 12, "shirt", Offers.ranked(sample, "shirt"))
        var selected = 0
        var add = false
        var shop: Shop? = null
        var closed = false
        val card =
            PriceCard(
                context,
                data,
                { position, bag ->
                    selected = position
                    add = bag
                },
                { shop = it },
                { closed = true },
            )
        card.measure(
            View.MeasureSpec.makeMeasureSpec(660, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1400, View.MeasureSpec.AT_MOST),
        )
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)
        render("prices", card.measuredWidth + 48, card.measuredHeight + 48) { c ->
            c.drawColor(context.palette().base)
            c.translate(24f, 24f)
            card.draw(c)
        }
        assertEquals(0, selected)
        card.getChildAt(2).performClick()
        assertEquals(2, selected)
        assertFalse(add)
        val buttons = all(card).filterIsInstance<TextView>()
        buttons.first { it.text == "Amazon" }.performClick()
        assertEquals(Shop.AMAZON, shop)
        assertFalse(add)
        buttons.first { it.text == "Review for bag" }.performClick()
        assertTrue(add)
        assertEquals(1, selected)
        buttons.first { it.contentDescription == "Close prices" }.performClick()
        assertTrue(closed)
    }

    @Test
    fun scanAnimationAndCircleMask() {
        val scan = NearbyRadar(context, true, listOf("left", "right"))
        scan.layout(0, 0, 520, 440)
        scan.clock = { 1250L }
        render("radar", 520, 440) { c ->
            c.drawColor(Palette.NIGHT.base)
            scan.draw(c)
        }
        val source = Bitmap.createBitmap(580, 500, Bitmap.Config.ARGB_8888)
        val photo = Canvas(source)
        photo.drawColor(0xffe6e2fa.toInt())
        dev.mufasaxz.freefall.control.BluFigure(context).draw(photo, 290f, 250f, 270f)
        val app = context.applicationContext as Sky
        VisualSearch.open(app, Shopping("Blu", visual = true), source)
        val intent = org.robolectric.Shadows.shadowOf(app).nextStartedActivity
        assertNull(intent.extras)
        val host = Robolectric.buildActivity(VisualSearch::class.java, intent).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1536, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, 720, 1536)
        val selection = all(root).filterIsInstance<CircleSelection>().single()
        selection.locate(listOf(110, 130, 890, 870))
        ShadowSystemClock.advanceBy(Duration.ofMillis(650))
        render("circle", 720, 1536, root::draw)
        val crop = selection.crop()!!
        assertEquals(Color.WHITE, crop.getPixel(0, 0))
        assertNotEquals(Color.WHITE, crop.getPixel(crop.width / 2, crop.height / 2))
        assertTrue(crop.width < source.width)
        assertTrue(
            ui.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
        )
        all(root).filterIsInstance<TextView>().first { it.text == "Compare prices" }.performClick()
        val next = org.robolectric.Shadows.shadowOf(ui).nextStartedActivity
        assertEquals(ResearchPage::class.java.name, next.component!!.className)
        assertEquals("Blu", next.getStringExtra("q"))
        host.pause().stop().destroy()
    }

    @Test
    fun setupScreens() {
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val root = host.get().findViewById<ViewGroup>(android.R.id.content)
        fun tap(label: String) =
            all(root).filterIsInstance<TextView>().first { it.text == label }.performClick()
        for ((index, button) in
            listOf("Continue", "Continue", "Continue", "Continue without hands-free", "Continue").withIndex()) {
            tap(button)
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
            all(root).forEach { it.scaleX = 1f }
            all(root).filterIsInstance<BluIntro>().forEach { it.timeline = { 1.1f } }
            render("step${index+1}", 720, 1536, root::draw)
            assertNotNull(
                all(root).filterIsInstance<TextView>().first { it.text == "Step ${index+1} of 5" }
            )
        }
        assertFalse(all(root).filterIsInstance<TextView>().any { it.text == "Finish setup" })
        for (choice in ProviderChoice.entries.drop(1)) {
            val label = all(root).filterIsInstance<TextView>().first { it.text == choice.title }
            (label.parent as View).performClick()
            ShadowSystemClock.advanceBy(Duration.ofMillis(560))
            render("choice-${choice.name}", 720, 1536, root::draw)
        }
        dev.mufasaxz.freefall.control.CloudVoice().connect("offline-test-credential", "gemini-4-hydrogen", false)
        host.get().onBackPressedDispatcher.onBackPressed()
        tap("Continue")
        tap("Finish setup")
        tap("Skip")
        dev.mufasaxz.freefall.control.CloudVoice.disconnect()
        assertTrue(all(root).any { it.contentDescription == "Microphone" })
        host.pause().stop().destroy()
    }

    @Test
    fun repeatedTapsReactInOrderAndTheConnectedShortcutDisappears() {
        val app = context as Sky
        app.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .putString("theme", "Night")
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        fun layout() {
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
        }
        layout()
        val action = all(root).filterIsInstance<TextView>().single { it.text == "Connect AI" }
        val brand = all(root).filterIsInstance<TextView>().single { it.text == "Freefall" }
        val art = all(root).filterIsInstance<BluIntro>().single()
        val words = mutableListOf<String>()
        art.onReaction = { words.add(it) }
        assertTrue(action.top >= brand.height)
        assertTrue(action.bottom <= art.top)
        val looper = org.robolectric.Shadows.shadowOf(ui.mainLooper)
        var time = 2.2f
        art.timeline = { time }
        val bitmap = Bitmap.createBitmap(540, 1152, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(.75f, .75f) }
        val directory = System.getenv("FREEFALL_TICKLE_DIR")
        var frame = 0
        // Frame invalidation normally advances Robolectric's clock on every draw.
        // Only the test clock should advance the delayed speech and the animation.
        org.robolectric.shadows.ShadowChoreographer.setPaused(true)
        val epoch = android.os.SystemClock.uptimeMillis()
        fun frames(n: Int) {
            repeat(n) {
                val next = (frame + 1) * 1000L / 60
                time = 2.2f + next / 1000f
                looper.idleFor(Duration.ofMillis(next - frame * 1000L / 60))
                if (directory != null) {
                    root.draw(canvas)
                    File(directory, "%04d.png".format(java.util.Locale.ROOT, frame))
                        .outputStream()
                        .use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                }
                assertEquals(epoch + next, android.os.SystemClock.uptimeMillis())
                frame++
            }
        }
        frames(8)
        // A single tap first shows the smooth wave. A later burst produces the whole reaction.
        art.performClick()
        frames(133)
        assertTrue(words.isEmpty())
        repeat(8) {
            art.performClick()
            frames(6)
        }
        for (reaction in dev.mufasaxz.freefall.control.BluPose.Reaction.entries) {
            val line = requireNotNull(art.line)
            assertEquals(reaction, line.reaction)
            assertEquals(line.words, art.contentDescription)
            render("tickle-$reaction", 720, 1536, root::draw)
            frames((line.millis * 60 / 1000).toInt())
        }
        frames(12)
        assertNull(art.line)
        assertEquals(4, words.size)
        assertEquals("Now I’m getting angry!", words[2])
        repeat(3) { art.performClick() }
        assertNotNull(art.line)
        art.endPlay()
        frames(1)
        assertNull(art.line)
        try {
            dev.mufasaxz.freefall.control
                .CloudVoice(dev.mufasaxz.freefall.control.CloudVoice.Provider.GEMINI)
                .connect("offline-test-value-for-ui", "gemini-4-hydrogen", false)
            ui.refresh()
            layout()
            assertEquals(View.GONE, action.visibility)
            render("connected-home", 720, 1536, root::draw)
            assertFalse(
                all(root).filterIsInstance<TextView>().any {
                    it.visibility == View.VISIBLE && it.text.contains("Gemini")
                }
            )
        } finally {
            dev.mufasaxz.freefall.control.CloudVoice.disconnect()
            host.pause().stop().destroy()
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1024dp-h720dp-land-mdpi")
    fun tabletWorkAndApprovalStayInsideTheWindow() {
        val prefs = context.getSharedPreferences("setup", Context.MODE_PRIVATE)
        prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .putString("theme", "Day")
            .commit()
        val activity = Robolectric.buildActivity(Main::class.java).setup()
        val ui = activity.get()
        val root = ui.findViewById<ViewGroup>(android.R.id.content)
        fun frame(file: String) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1024, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, 1024, 720)
            all(root).forEach {
                it.animate().cancel()
                it.alpha = 1f
                it.translationY = 0f
            }
            render(file, 1024, 720, root::draw)
        }
        val sky = ui.application as Sky
        sky.downloads.report(SetupDownloads.Source.VOICE, DownloadStep(77))
        ui.refresh()
        frame("tablet-work")
        ShadowSystemClock.advanceBy(Duration.ofMillis(1200))
        frame("tablet-work")
        sky.downloads.report(SetupDownloads.Source.VOICE, null)
        ui.refresh()
        frame("tablet-main")
        val composer = all(root).filterIsInstance<Composer>().single()
        val location = IntArray(2)
        composer.getLocationOnScreen(location)
        assertTrue(location[1] + composer.height <= 720)
        var refused = false
        ui.confirmPhone(
            null,
            "Pair with Phone 3?",
            "Check that both phones show 0427.",
            { refused = true },
            { fail() },
        )
        frame("tablet-approve")
        ui.onBackPressedDispatcher.onBackPressed()
        assertTrue(refused)
        activity.pause().stop().destroy()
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
        frame("chat-start")
        ShadowSystemClock.advanceBy(Duration.ofMillis(1150))
        frame("home")
        val input = all(root).filterIsInstance<android.widget.EditText>().single()
        input.setText("Draw a cat")
        ShadowSystemClock.advanceBy(Duration.ofMillis(350))
        frame("typing")
        assertTrue(all(root).filterIsInstance<Composer>().single().active)
        assertNotNull(all(root).first { it.contentDescription == "Send request" })
        input.text.clear()
        val app = ui.application as Sky
        app.active = true
        app.show("Listening…")
        app.syncStatus()
        ShadowSystemClock.advanceBy(Duration.ofMillis(350))
        frame("listening")
        app.show("Understanding…")
        ShadowSystemClock.advanceBy(Duration.ofMillis(400))
        assertTrue(all(root).filterIsInstance<BluIntro>().single().thinking)
        repeat(6) {
            ShadowSystemClock.advanceBy(Duration.ofMillis(70))
            frame("thinking")
        }
        app.active = false
        app.syncStatus()
        app.show("")
        all(root).first { it.contentDescription == "Attach image" }.performClick()
        val picker = org.robolectric.Shadows.shadowOf(ui).nextStartedActivity
        assertEquals(android.content.Intent.ACTION_GET_CONTENT, picker.action)
        assertEquals("image/*", picker.type)
        val photo =
            Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.rgb(245, 217, 204))
                Canvas(this)
                    .drawCircle(76f, 84f, 51f, Paint().apply { color = Color.rgb(130, 87, 226) })
            }
        val uri = android.net.Uri.parse("content://photos/private/sample.jpg")
        input.setText("Find similar products and compare prices")
        ui.attachImage(uri, photo)
        frame("attachment")
        assertTrue(
            ui.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
        )
        assertEquals("Find similar products and compare prices", input.text.toString())
        assertNull(org.robolectric.Shadows.shadowOf(ui).nextStartedActivity)
        all(root).first { it.contentDescription == "Remove attachment" }.performClick()
        assertFalse(
            ui.window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
        )
        assertEquals(View.VISIBLE, find("Phones").visibility)
        ui.attachImage(uri, photo)
        all(root).first { it.contentDescription == "Send request" }.performClick()
        val direct = org.robolectric.Shadows.shadowOf(ui).nextStartedActivity
        assertNull(direct)
        assertTrue(ui.replying || ui.chatting)
        assertTrue(all(root).none { it is CircleSelection })
        frame("inline-lookup")
        ui.cancelModel()
        ui.closeChat()
        ui.attachImage(uri, photo)
        assertFalse(all(root).filterIsInstance<TextView>().any { it.text == "Circle to Search" })
        ui.submitVoice("CTS")
        val lookup = org.robolectric.Shadows.shadowOf(ui).nextStartedActivity
        assertEquals(VisualSearch::class.java.name, lookup.component?.className)
        assertNull(lookup.data)
        val visual = Robolectric.buildActivity(VisualSearch::class.java, lookup).setup()
        val target = all(visual.get().window.decorView).filterIsInstance<CircleSelection>().single()
        assertSame(photo, target.photo)
        assertNull(org.robolectric.Shadows.shadowOf(visual.get()).nextStartedActivity)
        assertEquals(Color.WHITE, target.crop()!!.getPixel(0, 0))
        assertEquals(photo.getPixel(0, 0), target.crop(fullPhoto = true)!!.getPixel(0, 0))
        visual.pause().stop().destroy()
        ui.attachImage(uri, photo)
        ui.submitVoice("what is this")
        val ask = org.robolectric.Shadows.shadowOf(ui).nextStartedActivity
        assertEquals(ImageStudio::class.java.name, ask.component?.className)
        assertNull(ask.data)
        assertTrue(all(root).none { it.contentDescription == "Remove attachment" })
        ui.attachImage(uri, photo)
        app.engine.forgetOnLock()
        assertFalse(ui.handleAttachment("what is this"))
        app.engine.run("generate an image of a violet flower")
        assertEquals(
            ImageStudio::class.java.name,
            org.robolectric.Shadows.shadowOf(ui).nextStartedActivity.component?.className,
        )
        assertFalse(
            all(root).filterIsInstance<TextView>().any {
                it.text == "Draw" || it.text == "Float Blu"
            }
        )
        assertNotNull(find("Phones"))
        all(root).first { it.contentDescription == "Settings" }.performClick()
        frame("settings")
        assertNotNull(find("Float Blu"))
        assertNotNull(find("Phone tools"))
        assertFalse(
            all(root).filterIsInstance<TextView>().any {
                it.text == "Shopping country" || it.text == "Gemini Nano"
            }
        )
        fun openSetting(name: String) {
            ((find(name).parent as View).parent as View).performClick()
        }
        openSetting("Voice & listening")
        frame("voice-settings")
        assertEquals(1, all(root).filterIsInstance<MicMeter>().count())
        assertNull(app.session)
        for (gone in listOf("Test spoken replies", "Voice examples", "Who taps", "Take the tour"))
            assertFalse(gone, all(root).filterIsInstance<TextView>().any { it.text.toString() == gone })
        ui.onBackPressedDispatcher.onBackPressed()
        openSetting("Phone tools")
        frame("phone-tools")
        for (gone in listOf("Device shortcuts", "Circle to Search"))
            assertFalse(gone, all(root).filterIsInstance<TextView>().any { it.text.toString() == gone })
        ui.onBackPressedDispatcher.onBackPressed()
        all(root).first { it.contentDescription == "Settings" }.performClick()
        openSetting("Voice & listening")
        ui.onBackPressedDispatcher.onBackPressed()
        openSetting("Android controls")
        frame("android-controls")
        assertNotNull(find("Excluded apps"))
        assertNotNull(find("Recent actions"))
        assertNotNull(find("Add Quick Settings tile"))
        ui.onBackPressedDispatcher.onBackPressed()
        openSetting("AI & models")
        frame("models")
        assertNotNull(find("More providers"))
        val models = find("Models & access")
        ((models.parent as View).parent as View).performClick()
        assertEquals(
            dev.mufasaxz.freefall.control.PipSettings::class.java.name,
            org.robolectric.Shadows.shadowOf(ui).nextStartedActivity.component?.className,
        )
        assertFalse(
            all(root).filterIsInstance<TextView>().any {
                it.text == "Meet Blu" || it.text == "Floating assistant"
            }
        )
        ui.onBackPressedDispatcher.onBackPressed()
        ui.onBackPressedDispatcher.onBackPressed()
        find("Phones").performClick()
        frame("phones")
        find("Nearby").performClick()
        frame("nearby")
        assertNotNull(find("Scan for phones"))
        assertNotNull(find("Make visible"))
        find("Local Wi-Fi").performClick()
        assertNotNull(find("Show pairing code"))
        ui.onBackPressedDispatcher.onBackPressed()
        all(root).filterIsInstance<android.widget.EditText>().single().setText("draw a whale")
        all(root).first { it.contentDescription == "Send request" }.performClick()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(12))
        frame("canvas")
        assertNotNull(find("Save PNG"))
        assertFalse(
            all(root).filterIsInstance<TextView>().any {
                it.text in setOf("Kitten", "Blank", "Replay", "Clear", "Sketchbook")
            }
        )
        ui.sketch("kitten", strokes = SketchExamples.kitten())
        ShadowSystemClock.advanceBy(Duration.ofSeconds(12))
        frame("kitten-canvas")
        find("Ink").performClick()
        ShadowSystemClock.advanceBy(Duration.ofMillis(1250))
        frame("kitten-mono")
        assertTrue(all(root).filterIsInstance<DotSketch>().single().monochrome)
        find("Color").performClick()
        assertFalse(all(root).filterIsInstance<DotSketch>().single().monochrome)
        controller.pause().stop().destroy()
    }
}
