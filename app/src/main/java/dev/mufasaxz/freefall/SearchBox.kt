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
                { if (it.opener() != null) 0 else 1 },
                { it.rect().top },
            )
        )

private fun Node.opener(field: Rect? = null): Node? =
    generateSequence(this) { it.parent }
        .take(5)
        .takeWhile { it.isEnabled && !it.isPassword && (field == null || !it.rect().contains(field)) }
        .firstOrNull { it.isVisibleToUser && it.isClickable }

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
    return withContext(Dispatchers.IO) {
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
    suspend fun moved(before: List<Pair<String, Rect>>, limit: Long) = settle(limit) { look(page()) != before }

    // Suggestions change the page too. A search that ran closes the keyboard or leaves the box.
    suspend fun ran(limit: Long) =
        settle(limit) { !keyboardOpen || Reading.read { box(page())?.isFocused != true } }

    var pressed = false
    var asked = 0
    var keyed = false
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
        if (!keyed && raiseKeyboard(field)) {
            keyed = true
            if (tapEnterKey() && ran(1500)) return true
        }
        if (submitEditor(field, field.text?.toString().orEmpty(), searchOnly = true)) {
            if (moved(before, 1500) && (!keyboardOpen || ran(500))) return true
            pressed = true
            break
        }
        // The keyboard needs a moment to attach before its Search key exists.
        awaitUpdate(140)
    }
    if (keyboardOpen && Reading.read { box(page())?.isFocused == true } && tapEnterKey(guess = true)) {
        if (ran(1500)) return true
        // A layout with something else in that corner may have typed a character.
        Reading.read { page().firstOrNull { it.isEditable && it.isFocused && !it.isPassword } }
            ?.takeIf { it.text?.toString().orEmpty().startsWith(query) && !Words.same(it.text.toString(), query) }
            ?.setTextAction(query)
    }
    val (field, all) = Reading.read { page().let { box(it) to it } }
    if (field == null) return pressed
    val at = field.rect()
    val before = Reading.read { look(all) }
    val near = resources.displayMetrics.density * 40
    val button = Reading.read {
        all.firstOrNull { n ->
            !n.isEditable &&
                abs(n.rect().centerY() - at.centerY()) < near &&
                (Words.search(n.label()) || Words.searchId(n.viewIdResourceName.orEmpty().substringAfterLast('/'))) &&
                n.opener(at) != null
        }?.opener(at)
    }
    if (button == null) return pressed
    acted()
    return (button.performAction(Node.ACTION_CLICK) && moved(before, 1500)) || pressed
}

/** Blu shows what it did. It only talks for answers, questions and problems. */
internal object Aloud {
    private val routine =
        Regex(
            """(?i)^(?:opening|opened|done\b|clicked|tapped|sent\b|requested|following|followed|you already follow|follow request|finished the|i (?:searched|scrolled|tapped|entered|filled|turned)|searched|entered|enter pressed|copied|pasted|highlighted|on it|paused|resumed|playing|skipped|draft ready|text ready|okay, i left it|stopped\.|saved|drawing ready|shared|flashlight o).*"""
        )
    private val matters = Regex("""(?i)\?|couldn|can[’']t|didn[’']t|isn[’']t|\bnot\b|enable|allow|\bsay\b|tell me""")

    fun needed(line: String) = matters.containsMatchIn(line) || !routine.containsMatchIn(line.trim())
}
