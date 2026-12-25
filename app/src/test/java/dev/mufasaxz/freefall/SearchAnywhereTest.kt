package dev.mufasaxz.freefall

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.time.Duration
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Search and follow in apps that rename, replace, animate or never describe their search box. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchAnywhereTest {
    private val host = Robolectric.buildService(Screen::class.java).create()
    private val screen: Screen = host.get()
    private val sky = (screen.application as Sky).also {
        it.screen = screen
        it.prefs.edit().putBoolean("review", false).commit()
    }
    private val clock = shadowOf(Looper.getMainLooper())
    private val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
    private val log = mutableListOf<String>()

    @After
    fun close() {
        host.destroy()
    }

    private fun node(label: String, y: Int, x: Int = 10, id: String = "", kids: List<Node> = emptyList(), tap: (() -> Unit)? = null): Node =
        Node.obtain().apply {
            packageName = "example.place"
            if (label.isNotEmpty()) text = label
            if (id.isNotEmpty()) viewIdResourceName = "example.place:id/$id"
            isVisibleToUser = true
            isEnabled = true
            isClickable = tap != null
            setBoundsInScreen(Rect(x, y, x + 300, y + 60))
            shadowOf(this).setRefreshReturnValue(true)
            shadowOf(this).setOnPerformActionListener { action, _ ->
                (action == Node.ACTION_CLICK && tap != null).also { if (it) { log += "press $label$id"; tap!!() } }
            }
            kids.forEach { shadowOf(this).addChild(it); seal.invoke(it, true) }
        }

    private fun box(value: String, hint: String = "Search", typed: (String) -> Unit) =
        node(value, 30).apply {
            isEditable = true
            isFocused = true
            hintText = hint
            shadowOf(this).setOnPerformActionListener { action, args ->
                if (action == Node.ACTION_SET_TEXT) {
                    val words = args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString()
                    log += "type $words"
                    typed(words)
                }
                action == Node.ACTION_SET_TEXT || action == Node.ACTION_FOCUS
            }
        }

    private fun show(vararg items: Node) {
        val root = node("", 0, kids = items.toList())
        root.setBoundsInScreen(Rect(0, 0, 720, 1600))
        seal.invoke(root, true)
        shadowOf(screen).setRootInActiveWindow(root)
    }

    private fun <T> wait(block: suspend () -> T): Result<T> {
        val job = CoroutineScope(Dispatchers.Main).async { runCatching { block() } }
        repeat(400) { if (!job.isCompleted) clock.idleFor(Duration.ofMillis(100)) }
        assertTrue("$log", job.isCompleted)
        @OptIn(ExperimentalCoroutinesApi::class) return job.getCompleted()
    }

    private fun click(text: String) = wait { Clicker(sky, screen).run(requireNotNull(ClickTask.parse(text))) }

    private fun profile(following: Boolean = false) {
        show(
            node("velvet.quill", 20, id = "title"),
            node("", 120, kids = listOf(node("210", 120), node("following", 150))) {},
            node(if (following) "Following" else "Follow", 300) { log += if (following) "UNFOLLOW" else "followed"; profile(!following) },
            // Other people to follow sit under the profile's own button.
            node("", 700, kids = listOf(node("Someone Else", 700), node("Follow", 700, 330) { log += "WRONG" })),
        )
    }

    /** The home tab, a page with a box that is swapped, then rows without any Follow button and no Search key. */
    private fun social(account: String, full: String, keepFirst: Boolean = true) {
        var lost = !keepFirst
        fun results(value: String) = show(
            box(value) { results@{ } },
            node("", 200, kids = listOf(node(value, 200))) { log += "suggestion"; },
            node("", 300, kids = listOf(node("velvet.quilt", 300), node("Velvet Quilt", 330))) { log += "WRONG" },
            node("", 400, kids = listOf(node(account, 400), node(full, 430))) { profile() },
        )
        fun field(): Unit = show(box("") { words ->
            if (lost) { lost = false; field() }
            else { show(box(words) {}); Handler(Looper.getMainLooper()).postDelayed({ results(words) }, 700) }
        })
        show(node("Search and explore", 1500, id = "search_tab") { show(node("Search", 30) { field() }, node("Search and explore", 1500, id = "search_tab") {}) })
    }

    @Test
    fun aNameIsSearchedOpenedAndFollowedOnce() {
        for ((said, full) in listOf("velvet quill" to "Vee Q", "Vee Q" to "Vee Q", "velvetquill" to "Vee Q", "वीना" to "वीना")) {
            log.clear()
            social("velvet.quill", full)
            assertEquals("$said $log", "Followed.", click("search $said and follow them").getOrElse { it.message })
            assertEquals("$log", 1, log.count { it == "followed" })
            assertTrue("$log", log.none { it == "WRONG" || it == "UNFOLLOW" })
        }
    }

    /** An app that ignores every request to search except the key on the keyboard. */
    private fun keyboardOnly(described: Boolean): Result<String> {
        shadowOf(screen).setCanDispatchGestures(true)
        fun window(kind: Int, area: Rect, root: Node?) =
            android.view.accessibility.AccessibilityWindowInfo.obtain().also {
                shadowOf(it).apply { setType(kind); setBoundsInScreen(area); setRoot(root) }
            }
        val board = Rect(0, 1000, 720, 1600)
        val keys = Node.obtain().apply { setBoundsInScreen(board); isVisibleToUser = true; packageName = "example.keys" }
        fun key(name: String, x: Int, y: Int) = node(name, y, x).apply { setBoundsInScreen(Rect(x, y, x + 70, y + 60)) }
        if (described) listOf(key("Search", 640, 1010), key("?123", 0, 1450), key(",", 80, 1450), key(".", 560, 1450), key("↵", 640, 1450))
            .forEach { shadowOf(keys).addChild(it); seal.invoke(it, true) }
        val open = window(2, board, if (described) keys else null)
        fun keyboard(up: Boolean) = shadowOf(screen).setWindows(if (up) listOf(open) else emptyList())
        keyboard(true)
        fun typed(value: String): Unit = show(
            box(value) { typed(it) },
            // Suggestions keep changing the page, which isn't a search.
            node("suggestion ${log.size}", 200) { log += "WRONG" },
            node("Search and explore", 1500, id = "search_tab") { log += "WRONG" },
        )
        typed("")
        var seen = shadowOf(screen).gesturesDispatched.size
        val job = CoroutineScope(Dispatchers.Main).async { runCatching { Clicker(sky, screen).run(requireNotNull(ClickTask.parse("search velvet quill and follow them"))) } }
        repeat(600) {
            if (job.isCompleted) return@repeat
            clock.idleFor(Duration.ofMillis(50))
            val sent = shadowOf(screen).gesturesDispatched
            while (seen < sent.size) {
                val gesture = sent[seen++]
                val at = android.graphics.RectF().also { gesture.description().getStroke(0).path.computeBounds(it, true) }
                gesture.callback()?.onCompleted(gesture.description())
                if (at.left > 620 && at.top > 1400) {
                    log += "key"
                    keyboard(false)
                    show(
                        node("velvet quill", 30, id = "action_bar_search_edit_text").apply { isEditable = true; hintText = "Search" },
                        node("", 400, kids = listOf(node("velvet.quill", 400), node("Vee Q", 430))) { profile() },
                    )
                } else log += "WRONG key ${at.left},${at.top}"
            }
        }
        assertTrue("$log", job.isCompleted)
        @OptIn(ExperimentalCoroutinesApi::class) return job.getCompleted()
    }

    @Test
    fun theRealKeyOnTheKeyboardRunsTheSearch() {
        for (described in listOf(true, false)) {
            log.clear()
            val said = keyboardOnly(described).getOrElse { it.message }
            assertEquals("$described $log", "Followed.", said)
            assertEquals("$log", 1, log.count { it == "key" })
            assertTrue("$log", log.none { it.startsWith("WRONG") })
        }
    }

    @Test
    fun theEnterKeyIsFoundInAnyLanguageAndNeverSends() {
        val board = Rect(0, 1000, 720, 1600)
        fun key(name: String, x: Int, y: Int) = KeyboardKey.Key(name, Rect(x, y, x + 70, y + 60))
        val row = listOf(key("?123", 0, 1450), key(",", 80, 1450), key(".", 560, 1450))
        val upper = listOf(key("z", 100, 1380), key("x", 180, 1380), key("⌫", 640, 1380))
        assertEquals(1450, KeyboardKey.find(upper + row + key("जाएं", 640, 1450), board)?.rect?.top)
        assertEquals("Go", KeyboardKey.find(upper + row + key("Go", 640, 1450), board)?.label)
        assertNull(KeyboardKey.find(upper + row + key("Send", 640, 1450), board))
        assertNull(KeyboardKey.find(listOf(key("Search", 640, 1010)), board))
    }

    /** A bar that shows a box and accepts words, but searches only after it has been opened. */
    private fun sleepingBar(open: () -> Unit) {
        fun draw(value: String): Unit = show(
            node(value, 30, id = "bar_edit_text").apply {
                isEditable = true
                isClickable = true
                hintText = "Search"
                shadowOf(this).setOnPerformActionListener { action, args ->
                    when (action) {
                        Node.ACTION_SET_TEXT -> { log += "asleep"; draw(args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString()) }
                        Node.ACTION_CLICK -> { log += "opened"; open() }
                    }
                    true
                }
            },
            node("91K", 300) { log += "WRONG" },
        )
        draw("")
    }

    @Test
    fun aBarThatLooksReadyIsOpenedBeforeTyping() {
        fun results(value: String) = show(
            box(value) {},
            node("", 200, kids = listOf(node(value, 200))) { log += "suggestion" },
            node("", 300, kids = listOf(node("velvetquill", 300), node("Vee Q", 330))) { profile() },
            node("", 400, kids = listOf(node("fan.page", 400), node("Velvetquill", 430))) { log += "WRONG" },
        )
        sleepingBar { show(box("") { results(it) }) }
        assertEquals("$log", "Followed.", click("search velvetquill and follow").getOrElse { it.message })
        assertTrue("$log", "asleep" !in log && "WRONG" !in log && "UNFOLLOW" !in log)
        log.clear()
        var found = ""
        sleepingBar { show(box("") { found = it; results(it) }) }
        wait { Navigation(screen, "example.place").search("blue mug") }.getOrThrow()
        assertEquals("$log", "blue mug", found)
        assertTrue("$log", "asleep" !in log)
    }

    @Test
    fun aPromptWrittenAsOrdinaryTextIsStillASearchBox() {
        for (prompt in listOf("Search Lumo Store", "What are you looking for?", "Marken und mehr")) {
            var found = ""
            fun field(value: String): Unit = show(
                node("Back", 30, 0) {},
                box(value, "") { found = it; field(it) }.apply { hintText = null },
            )
            show(node("Search for products", 30) { field(prompt) })
            wait { Navigation(screen, "example.place").search("blue mug") }.getOrThrow()
            assertEquals(prompt, "blue mug", found)
            // The page may already be open, as on a second try.
            found = ""
            field(prompt)
            wait { Navigation(screen, "example.place").search("red lamp") }.getOrThrow()
            assertEquals(prompt, "red lamp", found)
        }
        // A message that starts with the same word stays a message.
        assertFalse(Control("Search for my keys", editable = true, value = "Search for my keys").search)
    }

    @Test
    fun wordsLostWithTheOldBoxAreTypedAgain() {
        social("velvet.quill", "Vee Q", keepFirst = false)
        assertEquals("$log", "Followed.", click("search velvet quill and follow them").getOrElse { it.message })
        assertEquals(2, log.count { it.startsWith("type ") })
    }

    @Test
    fun anAccountAlreadyFollowedIsLeftAlone() {
        profile(true)
        assertEquals("You already follow them.", click("follow velvet quill").getOrElse { it.message })
        assertTrue("$log", log.isEmpty())
    }

    @Test
    fun aRotatingSearchBarIsFoundInAnyApp() {
        val hints = listOf("Search for lamps", "Search for umbrellas", "Search for kettles")
        var turn = 0
        var open = false
        var found = ""
        fun field(value: String): Unit = show(box(value, "Search for products") { found = it; field(it) })
        fun home() {
            if (open) return
            show(
                node(hints[turn++ % 3], 30) { open = true; field("") },
                node("Search by image", 30, 400) { log += "WRONG" },
                node("Offer ${turn % 5}", 300) { log += "WRONG" },
            )
            Handler(Looper.getMainLooper()).postDelayed({ home() }, 800)
        }
        home()
        wait { Navigation(screen, "example.place").search("blue mug", chat = false) }.getOrThrow()
        assertEquals("blue mug", found)
        assertTrue("$log", "WRONG" !in log)
        open = false; found = ""
        home()
        click("open Example then search blue mug and click on Offer 1").exceptionOrNull()
        assertEquals("blue mug", found)
    }

    @Test
    fun searchBarsAreRecognisedInManyWordsAndLanguages() {
        for (t in listOf("Search for products", "Search “kettles”", "Search in Files", "Search restaurants, dishes", "What are you looking for?", "उत्पाद खोजें", "Buscar productos", "Cari barang", "搜索商品", "Search"))
            assertTrue(t, Words.searchBar(t))
        for (t in listOf("Voice search", "Search history", "Clear search", "Research papers", "Search by image", "Recent searches", "Offers for you", ""))
            assertFalse(t, Words.searchBar(t))
    }

    @Test
    fun theAppIsReadOutOfTheName() {
        assertEquals("Velvet Quill" to "Sparkgram", Requests.onApp("Velvet Quill on Sparkgram"))
        assertEquals("Velvet Quill" to "Sparkgram", Requests.onApp("Velvet Quill ko Sparkgram par"))
        assertEquals("Velvet Quill" to "Sparkgram", Requests.onApp("Sparkgram par Velvet Quill ko"))
        assertEquals("Velvet Quill" to null, Requests.onApp("Velvet Quill"))
    }

    @Test
    fun bluTalksOnlyWhenItMatters() {
        for (t in listOf("Followed.", "You already follow them.", "Sent.", "Done.", "Clicked Library.", "Opening Maps.", "Copied.", "I entered your search in Maps.", "Finished the requested steps."))
            assertFalse(t, Aloud.needed(t))
        for (t in listOf("Which one?", "I couldn’t find Search in this app.", "It’s 22 degrees in Pune.", "I pressed Follow, but it didn’t change. Please check.", "I can’t see Library here.", "Sent it? I couldn’t confirm.", "The capital of Peru is Lima.", "The screen changed. I stopped.", "Enable screen assistance first."))
            assertTrue(t, Aloud.needed(t))
    }

    @Test
    fun pagesAreReadAwayFromTheDrawingThread() {
        val usual = Reading.thread
        try {
            Reading.thread = Dispatchers.IO.limitedParallelism(1)
            val here = Thread.currentThread()
            assertNotSame(here, runBlocking { Reading.read { Thread.currentThread() } })
            assertEquals(25L, Reading.rest(3))
            assertEquals(160L, Reading.rest(900))
        } finally {
            Reading.thread = usual
        }
    }

    @Test
    fun theWorkingCardMovesOffWhateverBluPresses() {
        sky.active = true
        try {
            screen.progress()
            val search = Rect(0, 10, 700, 70)
            assertTrue(screen.clear(search))
            assertFalse(screen.clear(search))
            // A Send button at the bottom is just as important.
            val height = screen.resources.displayMetrics.heightPixels
            val send = Rect(0, height - 60, 200, height)
            assertTrue(screen.clear(send))
            assertFalse(screen.clear(send))
        } finally {
            sky.active = false
            screen.progress()
        }
    }
}
