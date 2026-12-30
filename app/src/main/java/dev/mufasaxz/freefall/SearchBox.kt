package dev.mufasaxz.freefall

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.inputmethod.EditorInfo
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Every control on a page is a call into the other app. Those calls stay off the drawing thread. */
internal object Reading {
    @Volatile
    var thread: CoroutineDispatcher =
        if (android.os.Build.FINGERPRINT == "robolectric") Dispatchers.Unconfined
        else Dispatchers.Default.limitedParallelism(1)

    /** The keyboard can block while it asks the app, so it gets a thread that may wait. */
    val keys: CoroutineDispatcher =
        if (android.os.Build.FINGERPRINT == "robolectric") Dispatchers.Unconfined else Dispatchers.IO

    /** How long the last page took to read. Busy pages are read less often. */
    @Volatile
    var cost = 0L
        private set

    suspend fun <T> read(block: () -> T): T =
        withContext(thread) {
            val began = android.os.SystemClock.elapsedRealtime()
            block().also { cost = android.os.SystemClock.elapsedRealtime() - began }
        }

    /** The other app draws its page on the thread that answers us, so leave it at least half. */
    fun rest(cost: Long = this.cost) = cost.coerceIn(25L, 160L)
}

/** Everything here that opens a search, the likeliest first. */
internal fun searchOpeners(nodes: List<Node>): List<Node> =
    nodes
        .filter {
            !it.isEditable && it.isEnabled && it.isVisibleToUser && !it.rect().isEmpty &&
                (Words.searchBar(it.label()) || Words.searchId(it.viewIdResourceName.orEmpty().substringAfterLast('/')))
        }
        .sortedWith(
            compareBy(
                { if (Words.search(it.label())) 0 else 1 },
                { if (it.presses() != null) 0 else 1 },
                { it.rect().top },
            )
        )

/** Lines on screen that read like a search box, for apps that draw one without describing it. */
internal suspend fun Screen.seenSearch(): Rect? {
    // Blu’s own card is black in a capture, and most search boxes are right under it.
    if (clear(Rect(0, 0, resources.displayMetrics.widthPixels, dp(60)))) awaitUpdate(120)
    val lines =
        withTimeoutOrNull(4000) {
            suspendCancellableCoroutine<List<Pair<String, Rect>>> { wait ->
                ocr { if (wait.isActive) wait.resume(it) }
            }
        } ?: return null
    return lines.filter { Words.searchBar(it.first) }.minByOrNull { it.second.top }?.second
}

/** The box that has the cursor, if the keyboard is ready for it. */
private fun Screen.cursorBox(): Node? =
    root()?.let { nodes(it) }.orEmpty().firstOrNull { it.isEditable && it.isFocused && !it.isPassword }

/**
 * Opens a search bar the way a finger does. Some bars take words while they are closed and never
 * search for them, so typing waits until a box really has the cursor.
 */
internal suspend fun Screen.openBox(node: Node): Boolean {
    if (node.isFocused) return true
    val root = root() ?: return false
    val at = node.rect()
    // Left of the middle, away from the camera, microphone and clear buttons at the end.
    val x = at.left + at.width() * 2 / 5
    val touched =
        !at.isEmpty && inject(Touch("tap", listOf(x, at.centerY()), 60L), root.windowId, root.packageName?.toString().orEmpty())
    if (touched && settle(1500) { Reading.read { cursorBox() } != null }) return true
    if (!Reading.read { node.refresh() }) return Reading.read { cursorBox() } != null
    acted()
    if (!node.performAction(Node.ACTION_CLICK) && !node.performAction(Node.ACTION_FOCUS)) return false
    return settle(700) { Reading.read { cursorBox() } != null }
}

/**
 * Types through the keyboard connection, for boxes that refuse text or don’t describe themselves.
 * Only an empty box that the app itself marks as a search is used, unless [known] is true.
 */
internal suspend fun Screen.typeSearch(query: String, known: Boolean = false): Boolean {
    if (android.os.Build.VERSION.SDK_INT < 33) return false
    val pkg = root()?.packageName?.toString() ?: return false
    return withContext(Reading.keys) {
        runCatching {
                val ime = inputMethod
                val info = ime?.currentInputEditorInfo
                val line = ime?.currentInputConnection
                val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
                val hint = info?.hintText?.toString().orEmpty()
                if (
                    info == null || line == null || !ime.currentInputStarted || info.packageName != pkg ||
                        secretInput(info.inputType) || ClickTask.secret(hint) ||
                        action == EditorInfo.IME_ACTION_SEND ||
                        !known && action != EditorInfo.IME_ACTION_SEARCH && !Words.searchBar(hint) ||
                        line.getSurroundingText(200, 200, 0)?.text?.isEmpty() != true ||
                        root()?.packageName?.toString() != pkg
                )
                    false
                else {
                    acted()
                    line.commitText(query, 1, null)
                    val typed = line.getSurroundingText(200, 200, 0)?.text?.let { Words.same(it.toString(), query) } == true
                    if (typed && action in setOf(EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_GO))
                        line.performEditorAction(action)
                    typed
                }
            }
            .getOrDefault(false)
    }
}

/** Something only the person can answer is on top: a permission, a fingerprint or the notification shade. */
internal fun Screen.askingPerson(): Boolean {
    val front = rootInActiveWindow?.packageName?.toString() ?: return false
    return front.endsWith("permissioncontroller") || front.endsWith("packageinstaller") || front == "com.android.systemui"
}

/** Google’s sign-in and account sheets, which slide over any app. */
internal const val SHEETS = "com.google.android.gms"

/** Something that [clearTop] deals with is in front of the app. */
internal fun Screen.covered() = askingPerson() || rootInActiveWindow?.packageName?.toString() == SHEETS

/** Waits while a question is open that only the person can answer, and closes a sign-in sheet unanswered. */
internal suspend fun Screen.clearTop() {
    if (askingPerson()) {
        (application as Sky).show("Answer the question on the screen and I’ll carry on.")
        settle(30_000) { !askingPerson() }
        awaitUpdate(160)
    }
    if (rootInActiveWindow?.packageName?.toString() == SHEETS) {
        acted()
        performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        settle(1200) { rootInActiveWindow?.packageName?.toString() != SHEETS }
    }
}

/**
 * Runs a search that is already typed: the keyboard’s own key, then the button beside the box.
 * Running one search twice changes nothing. False means the page offers neither, as with live results.
 */
internal suspend fun Screen.submitSearch(query: String): Boolean {
    fun page() = root()?.let { nodes(it) }.orEmpty().filter { it.isEnabled && it.isVisibleToUser }
    fun box(all: List<Node>) =
        all.filter {
            it.isEditable && !it.isPassword && !it.isShowingHintText && Words.same(it.text?.toString().orEmpty(), query)
        }.let { same -> same.firstOrNull { it.isFocused } ?: same.firstOrNull() }
    fun look(all: List<Node>) = all.map { it.label() to it.rect() }
    suspend fun moved(before: List<Pair<String, Rect>>, limit: Long) = settle(limit) { Reading.read { look(page()) } != before }

    // Suggestions change the page too. A search that ran closes the keyboard or leaves the box.
    suspend fun ran(limit: Long) =
        settle(limit) { !keyboardOpen || Reading.read { box(page())?.isFocused != true } }

    /** The button a person would press: beside the box, or right under it on a web page. */
    fun button(all: List<Node>, field: Node): Node? {
        val at = field.rect()
        val u = resources.displayMetrics.density
        fun named(n: Node) = Words.search(n.label()) || Words.searchId(n.viewIdResourceName.orEmpty().substringAfterLast('/'))
        val able = all.filter { !it.isEditable && !it.rect().isEmpty && it.presses(at) != null }
        val row = able.filter { abs(it.rect().centerY() - at.centerY()) < 40 * u }
        val after = row.filter { it.rect().centerX() > at.centerX() }
        return after.firstOrNull(::named)
            // Drawn by the app itself and never described as a button, but plainly named.
            ?: all.firstOrNull {
                !it.isEditable && it.childCount == 0 && it.rect().left >= at.right - 60 * u &&
                    abs(it.rect().centerY() - at.centerY()) < 40 * u && named(it)
            }
            ?: after.firstOrNull { it.rect().left >= at.right - 60 * u && Words.go(it.label()) }
            ?: row.firstOrNull(::named)
            ?: able.firstOrNull {
                it.rect().top >= at.bottom && it.rect().top - at.bottom < 200 * u &&
                    it.className?.endsWith("Button") == true && Words.search(it.label())
            }
    }
    var buttons = 0
    suspend fun press(): Boolean {
        val (node, before) =
            Reading.read { page().let { all -> box(all)?.let { button(all, it) } to look(all) } }
        if (node == null || buttons++ > 1) return false
        val at = node.rect()
        val open = keyboardOpen
        // Late suggestions also change the page, so an open keyboard is the better witness.
        suspend fun worked(limit: Long) = if (open) ran(limit) else moved(before, limit)
        cursor.fly(at)
        cursor.press()
        acted()
        if (node.presses()?.performAction(Node.ACTION_CLICK) == true && worked(1700)) return true
        // Some buttons say yes to a click and only answer to a finger.
        val root = root() ?: return true
        if (!Reading.read { node.refresh() } || node.rect() != at) return worked(300)
        return inject(Touch("tap", listOf(at.centerX(), at.centerY()), 60L), root.windowId, root.packageName?.toString().orEmpty()) &&
            worked(1300)
    }

    var pressed = false
    var asked = 0
    var keyed = false
    var tapped = false
    for (round in 0..5) {
        val (field, before) = Reading.read { page().let { box(it) to look(it) } }
        if (field == null) return pressed
        if (!field.isFocused) {
            // A box that ignores two requests has already handed over to its results.
            if (asked++ == 2) break
            acted()
            if (!field.performAction(Node.ACTION_FOCUS) && !field.performAction(Node.ACTION_CLICK)) break
            awaitUpdate(80)
            continue
        }
        // The key a person would press, on the keyboard itself.
        if (!keyed) {
            if (!keyboardOpen && press()) return true
            if (raiseKeyboard(field)) {
                keyed = true
                tapped = tapEnterKey()
                if (tapped && ran(1000)) return true
                if (press()) return true
            }
        }
        if (submitEditor(field, field.text?.toString().orEmpty(), searchOnly = true)) {
            if (moved(before, 1500) && (!keyboardOpen || ran(500))) return true
            pressed = true
            break
        }
        // The real key was pressed and there is no other way in, so the results are already here.
        if (tapped) return pressed
        // The keyboard needs a moment to attach before its Search key exists.
        awaitUpdate(140)
    }
    if (!tapped && keyboardOpen && Reading.read { box(page())?.isFocused == true } && tapEnterKey(guess = true)) {
        if (ran(1500)) return true
        // A layout with something else in that corner may have typed a character.
        Reading.read { page().firstOrNull { it.isEditable && it.isFocused && !it.isPassword } }
            ?.takeIf { it.text?.toString().orEmpty().startsWith(query) && !Words.same(it.text.toString(), query) }
            ?.setTextAction(query)
    }
    return press() || pressed
}

/** Blu shows what it did. It only talks for answers, questions and problems. */
internal object Aloud {
    private val routine =
        Regex(
            """(?i)^(?:opening|opened|done\b|clicked|tapped|sent\b|requested|following|followed|you already follow|follow request|finished the|i (?:searched|scrolled|tapped|entered|filled|turned)|searched|entered|enter pressed|copied|pasted|highlighted|on it|paused|resumed|playing|skipped|draft ready|text ready|okay, i left it|stopped\.|saved|drawing ready|shared|flashlight o).*"""
        )
    private val matters = Regex("""(?i)\?|couldn|can[’']t|didn[’']t|isn[’']t|\bnot\b|enable|allow|\bsay\b|tell me""")

    /** Something went wrong or needs an answer, so the next step has to wait. */
    fun stuck(line: String) = matters.containsMatchIn(line)

    fun needed(line: String) = matters.containsMatchIn(line) || !routine.containsMatchIn(line.trim())
}
