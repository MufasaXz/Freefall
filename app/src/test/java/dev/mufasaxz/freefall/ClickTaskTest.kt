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
                "open Maps then tap Search",
                "what is a click",
            )) assertNull(other, ClickTask.parse(other))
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
}
