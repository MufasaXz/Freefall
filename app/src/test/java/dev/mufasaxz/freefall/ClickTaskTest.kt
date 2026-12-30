package dev.mufasaxz.freefall

import android.graphics.*
import android.os.Looper
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.io.File
import java.time.Duration
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClickTaskTest {
    private fun names(text: String) =
        ClickTask.parse(text)?.steps?.map {
            when (it) {
                is ClickTask.Click -> it.name
                is ClickTask.Scroll -> if (it.down) "<down>" else "<up>"
                is ClickTask.Write -> "<${it.text}>"
                ClickTask.Back -> "<back>"
                is ClickTask.Submit -> if (it.search) "<go search>" else "<enter>"
                is ClickTask.Search -> "<find ${it.query}>"
                is ClickTask.Follow -> "<follow ${it.name}>"
                is ClickTask.Launch -> "<open ${it.app}>"
                is ClickTask.Unfollow -> "<unfollow ${it.name}>"
                is ClickTask.Keys -> it.signs.joinToString("", "<keys ", ">")
                is ClickTask.Switch -> "<${if (it.on) "on" else "off"} ${it.name}>"
                is ClickTask.Do -> "<${it.verb} ${it.thing}>"
                is ClickTask.Play -> "<play ${it.name}>"
                ClickTask.Close -> "<close>"
                is ClickTask.Visit -> "<page of ${it.name}>"
                is ClickTask.Go -> "<go ${it.title}>"
                is ClickTask.Choose -> "<choose ${it.order}${if (it.cheapest) " cheapest" else ""}>"
                is ClickTask.Remove -> "<remove ${it.name} from ${it.place}>"
                ClickTask.Checkout -> "<checkout>"
                is ClickTask.Add -> "<add ${it.name} to ${it.place}>"
                ClickTask.Message -> "<message>"
                ClickTask.Send -> "<send>"
            }
        }

    @Test
    fun oneRequestCanHoldSeveralClicks() {
        assertEquals(listOf("Library", "Albums"), names("click on Library then click on Albums"))
        assertEquals(listOf("Library", "Albums"), names("Click on Library, then on Albums."))
        assertEquals(listOf("Compose", "Subject"), names("tap the Compose and press Subject"))
        assertEquals(
            listOf("Search", "<lo-fi beats>", "<down>", "<back>"),
            names("click Search then type lo-fi beats then scroll down and go back"),
        )
        assertEquals(listOf("Terms and conditions"), names("click on Terms and conditions"))
        assertEquals(listOf("Reply"), names("Reply pe click karo"))
        assertEquals(listOf(""), names("click on this"))
        assertEquals(ClickTask.Click("Follow", 2), ClickTask.parse("click the second Follow")!!.steps.single())
        assertEquals(ClickTask.Kind.HOLD, (ClickTask.parse("long press on Notes")!!.steps.single() as ClickTask.Click).kind)
        for (other in
            listOf(
                "click a picture",
                "click a selfie and send it to Noor",
                "tap three",
                "tap 210 450",
                "press enter",
                "click on WhatsApp and send hello to Noor",
                "open Chrome and open YouTube",
                "open camera and click a pic",
                "open Photos then tap Albums then switch to Camera",
                "what is a click",
            )) assertNull(other, ClickTask.parse(other))
    }

    @Test
    fun typingSearchingFollowingAndSendingJoinTheSameRequest() {
        for ((text, steps) in
            mapOf(
                "click on Search then type lo-fi beats and press enter" to listOf("Search", "<lo-fi beats>", "<enter>"),
                "click Search, type Nova Lane and click search on the keyboard" to listOf("Search", "<Nova Lane>", "<go search>"),
                "type Nova Lane and search" to listOf("<Nova Lane>", "<go search>"),
                "type this name: Nova Lane then click search" to listOf("<Nova Lane>", "<go search>"),
                "search" to listOf("<go search>"),
                "search Nova Lane and follow this user" to listOf("<find Nova Lane>", "<follow >"),
                "open Instagram then search Nova Lane then follow them" to listOf("<open Instagram>", "<find Nova Lane>", "<follow >"),
                "follow this user" to listOf("<follow >"),
                "open Clock and click on Timer" to listOf("<open Clock>", "Timer"),
                "open Maps then tap Search" to listOf("<open Maps>", "Search"),
                "follow Nova Lane" to listOf("<follow Nova Lane>"),
                "Nova Lane ko follow karo" to listOf("<follow Nova Lane>"),
                "open message and type Are you free and send" to listOf("<message>", "<Are you free>", "<send>"),
                "follow this user and message them then type hi and send it" to listOf("<follow >", "<message>", "<hi>", "<send>"),
                "click on Dev then send see you at six" to listOf("Dev", "<see you at six>", "<send>"),
                "click Search then type rock and open air then press enter" to listOf("Search", "<rock and open air>", "<enter>"),
            )) assertEquals(text, steps, names(text))
        for (other in
            listOf(
                "follow up with Maya", "follow the recipe", "send it", "send", "press enter",
                "open Maps", "search for tall mountains", "message Maya hello", "open messages",
                "what does follow mean", "open Google and search for Lonavala then open the first result",
            )) assertNull(other, ClickTask.parse(other))
        assertEquals(2, ClickTask.followState("Follow @nova"))
        assertEquals(1, ClickTask.followState("Following"))
        assertEquals(0, ClickTask.followState("Followers 210"))
        assertTrue(ClickTask.sendButton("", "app:id/send_button"))
        assertFalse(ClickTask.sendButton("Send money", "app:id/send_money"))
        assertFalse(ClickTask.sendButton("Send gift", "app:id/send"))
        assertTrue(PhoneTask.allowed("open message and type hi and send"))
        assertTrue(PhoneTask.allowed("follow this user"))
    }

    @Test
    fun visibleNamesAreMatchedTheWayPeopleSayThem() {
        assertTrue(ClickTask.score("Sign in", "sign in button") > 90)
        assertTrue(ClickTask.score("Ananya Rao", "Ananya") > ClickTask.score("Lunch with Ananya and Dev at 2", "Ananya"))
        assertTrue(ClickTask.score("", "send", "app:id/send_button").let { it == 0 })
        assertTrue(ClickTask.score("", "send", "app:id/send") > 0)
        assertTrue(ClickTask.score("Notifications", "notification") > 0)
        assertEquals(0, ClickTask.score("Settings", "Library"))
    }

    @Test
    fun anotherPhoneReceivesTheSameClicks() {
        val phones = listOf("Desk", "Tablet")
        val slots = mapOf("Phone 2" to "Desk", "Phone 3" to "Tablet")
        for ((text, peer, command) in
            listOf(
                Triple("click on Photos then click on Albums on phone 2", "Desk", "Photos"),
                Triple("On phone 3, click on Reply", "Tablet", "Reply"),
                Triple("click on Reply on phone 3", "Tablet", "Reply"),
            )) {
            val task = PhoneTask.resolve(text, phones, phones, slots)
            assertEquals(text, peer, task?.peer)
            assertEquals(command, names(task!!.command)?.first())
            assertTrue(PhoneTask.allowed(task.command))
        }
        assertTrue(PhoneTask.allowed("click on Continue"))
        assertFalse(PhoneTask.allowed("click on Pay now"))
        assertFalse(PhoneTask.allowed("click on Drafts then click on Send"))
    }

    @Test
    fun blurredLabelsScrollAndChainWithoutPressingTheWrongThing() {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", false).apply()
        val clock = shadowOf(Looper.getMainLooper())
        val pkg = "example.reader"
        val pressed = mutableListOf<String>()
        fun item(label: String, y: Int, click: (() -> Unit)? = null) =
            Node.obtain().apply {
                packageName = pkg
                text = label
                isVisibleToUser = true
                isEnabled = true
                isClickable = click != null
                setBoundsInScreen(Rect(10, y, 300, y + 60))
                shadowOf(this).setRefreshReturnValue(true)
                shadowOf(this).setOnPerformActionListener { action, _ ->
                    if (action == Node.ACTION_CLICK && click != null) {
                        pressed += label
                        click()
                    }
                    action == Node.ACTION_CLICK
                }
            }
        fun page(vararg rows: Node, more: (() -> Unit)? = null) {
            val root = item("", 0)
            root.setBoundsInScreen(Rect(0, 0, 720, 1600))
            if (more != null) {
                root.isScrollable = true
                root.addAction(Node.AccessibilityAction.ACTION_SCROLL_FORWARD)
                shadowOf(root).setOnPerformActionListener { action, _ ->
                    if (action == Node.ACTION_SCROLL_FORWARD) more()
                    action == Node.ACTION_SCROLL_FORWARD
                }
            }
            rows.forEach { shadowOf(root).addChild(it) }
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            for (node in rows.toList() + root) seal.invoke(node, true)
            shadowOf(screen).setRootInActiveWindow(root)
        }
        fun chapters() =
            page(item("Chapter one", 200) {}, item("Notes", 300) {}) {
                page(item("Chapter nine", 200) { page(item("The end", 200)) }, item("Notes", 300) {})
            }
        page(item("Library shelf open since May", 100) {}, item("Library", 300) { chapters() })
        val task = requireNotNull(ClickTask.parse("click on Library then on Chapter nine"))
        val result = CoroutineScope(Dispatchers.Main).async { Clicker(sky, screen).run(task) }
        repeat(90) { if (!result.isCompleted) clock.idleFor(Duration.ofMillis(200)) }
        assertTrue(result.isCompleted)
        assertEquals("Done.", runBlocking { result.await() })
        assertEquals(listOf("Library", "Chapter nine"), pressed)
        page(item("Settings", 100) {})
        val miss =
            CoroutineScope(Dispatchers.Main).async {
                runCatching { Clicker(sky, screen).run(ClickTask.parse("click on Billing")!!) }
            }
        repeat(120) { if (!miss.isCompleted) clock.idleFor(Duration.ofMillis(200)) }
        assertTrue(runBlocking { miss.await() }.exceptionOrNull() is Clicker.Stop)
        assertEquals(2, pressed.size)
        host.destroy()
    }

    @Test
    fun searchFollowMessageAndSendRunOnThePagesTheyOpen() {
        val screen = Robolectric.buildService(Screen::class.java).create().get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", false).apply()
        val clock = shadowOf(Looper.getMainLooper())
        val log = mutableListOf<String>()
        val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
        fun node(label: String, y: Int, x: Int = 10, edit: Boolean = false, id: String? = null, tap: (() -> Unit)? = null): Node {
            val n = Node.obtain()
            n.packageName = "example.social"
            if (!edit) n.text = label else n.hintText = label
            n.viewIdResourceName = id
            n.isVisibleToUser = true
            n.isEnabled = true
            n.isEditable = edit
            n.isFocused = edit
            n.isClickable = tap != null || edit
            n.setBoundsInScreen(Rect(x, y, x + 290, y + 60))
            shadowOf(n).setRefreshReturnValue(true)
            shadowOf(n).setOnPerformActionListener { action, args ->
                when {
                    action == Node.ACTION_CLICK && tap != null -> { log += label; tap(); true }
                    action == Node.ACTION_SET_TEXT && edit -> {
                        seal.invoke(n, false)
                        n.text = args!!.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)
                        n.isShowingHintText = false
                        seal.invoke(n, true)
                        log += "typed ${n.text}"
                        true
                    }
                    else -> action == Node.ACTION_FOCUS
                }
            }
            return n
        }
        fun page(vararg rows: List<Node>) {
            val root = node("", 0)
            root.setBoundsInScreen(Rect(0, 0, 720, 1600))
            for (row in rows) {
                val box = node("", row.minOf { it.rect().top })
                box.setBoundsInScreen(Rect(0, row.minOf { it.rect().top }, 720, row.maxOf { it.rect().bottom }))
                row.forEach { shadowOf(box).addChild(it); seal.invoke(it, true) }
                shadowOf(root).addChild(box)
                seal.invoke(box, true)
            }
            seal.invoke(root, true)
            shadowOf(screen).setRootInActiveWindow(root)
        }
        fun chat(sent: Boolean = false) {
            page(listOf(node("Message…", 1400, edit = true), node("", 1400, 400, id = "app:id/send_button") { chat(true) }),
                listOf(node("Send money", 1300) { log += "WRONG" }))
            if (sent) log += "sent"
        }
        fun profile(following: Boolean) {
            page(listOf(node("Nova Lane", 200)),
                listOf(node(if (following) "Following" else "Follow", 300) { profile(true) }, node("Message", 300, 400) { chat() }))
        }
        fun results() =
            page(
                listOf(node("Search", 60, edit = true), node("Search", 60, 400) {}),
                listOf(node("Nova Lake", 200) {}, node("Follow", 200, 400) { log += "WRONG" }),
                listOf(node("Nova Lane", 300) { profile(false) }, node("Follow", 300, 400) { log += "right"; profile(true) }),
            )
        fun run(text: String): Result<String> {
            val job = CoroutineScope(Dispatchers.Main).async {
                runCatching { Clicker(sky, screen).run(requireNotNull(ClickTask.parse(text))) }
            }
            repeat(150) { if (!job.isCompleted) clock.idleFor(Duration.ofMillis(200)) }
            assertTrue(text, job.isCompleted)
            @OptIn(ExperimentalCoroutinesApi::class) return job.getCompleted()
        }
        page(listOf(node("Search", 60, 400) { results() }))
        assertEquals("Followed.", run("click on Search then type Nova Lane and search then follow Nova Lane").getOrThrow())
        assertTrue(log.toString(), "typed Nova Lane" in log && "right" in log && "WRONG" !in log)
        assertEquals("You already follow them.", run("follow this user").getOrThrow())
        log.clear()
        assertEquals("Sent.", run("open message and type Are you free and send").getOrThrow())
        assertEquals(listOf("Message", "typed Are you free", "", "sent"), log)
        // A name Blu can’t see becomes a question, and the answer finishes the same request.
        log.clear()
        page(listOf(node("Library", 200) { page(listOf(node("Done", 300) {})) }))
        val asked = mutableListOf<String>()
        val job = CoroutineScope(Dispatchers.Main).async {
            Clicker(sky, screen) { asked += it; Reply.read("I said Library") }
                .run(requireNotNull(ClickTask.parse("click on Archive then click on Done")))
        }
        repeat(250) { if (!job.isCompleted) clock.idleFor(Duration.ofMillis(200)) }
        assertTrue(job.isCompleted)
        assertEquals(listOf("Library", "Done"), log)
        assertTrue(asked.single(), "Archive" in asked.single())
    }

    @Test
    fun floatingBluBecomesAPointerAndBack() {
        val c = RuntimeEnvironment.getApplication()
        var now = 1000L
        var gone = false
        val pointer = Pointer(c, PointF(640f, 300f)) { gone = true }
        pointer.clock = { now }
        pointer.layout(0, 0, 720, 500)
        val sheet = Bitmap.createBitmap(720 * 3, 1000, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(0xff2a2f3d.toInt())
        pointer.fly(160f, 220f)
        for ((i, at) in listOf(1030L, 1110L, 1200L, 1480L, 2280L, 2700L).withIndex()) {
            while (now < at) {
                now += 10
                if (now == 1450L) pointer.press()
                if (now == 1500L) pointer.home()
                pointer.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)))
            }
            canvas.save()
            canvas.translate(i % 3 * 720f, i / 3 * 500f)
            canvas.clipRect(0, 0, 720, 500)
            pointer.draw(canvas)
            canvas.restore()
        }
        shadowOf(Looper.getMainLooper()).idle()
        System.getenv("SKY_RENDER_DIR")?.let {
            File(it, "cursor.png").outputStream().use { o -> sheet.compress(Bitmap.CompressFormat.PNG, 100, o) }
        }
        assertTrue(gone)
    }

    @Test
    fun aSecondPressIsOnlyForHarmlessButtons() {
        for (label in listOf("Send", "Buy now", "Like", "Add to cart", "Follow Mira", "Confirm order")) assertTrue(label, ClickTask.once(label) || ClickTask.serious(label))
        for (label in listOf("Settings", "Blue mug", "Chats", "Search")) assertFalse(label, ClickTask.once(label))
    }

    @Test
    @Config(qualifiers = "es")
    fun aPhoneInAnotherLanguageGetsNoSecondPress() {
        for (label in listOf("Enviar", "Comprar", "Ajustes")) assertTrue(label, ClickTask.once(label))
    }
}
