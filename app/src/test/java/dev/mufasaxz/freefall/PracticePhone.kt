package dev.mufasaxz.freefall

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Window
import java.time.Duration
import kotlinx.coroutines.Job
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** How a control answers. Real apps have all of these. */
internal enum class Press {
    CLICK,
    /** Says yes to a click and does nothing. Only a finger works. */
    DEAF,
    /** Says no to a click. Only a finger works. */
    REFUSES,
    /** Never says it can be clicked. */
    FINGER,
}

internal class Item(
    val text: String = "",
    val at: Rect,
    val id: String = "",
    val desc: String? = null,
    val hint: String? = null,
    val edit: Boolean = false,
    val focused: Boolean = false,
    val selected: Boolean = false,
    val on: Boolean? = null,
    val press: Press = Press.CLICK,
    val kids: List<Item> = emptyList(),
    val scroll: ((Boolean) -> Boolean)? = null,
    val focus: (() -> Unit)? = null,
    val type: ((String) -> Unit)? = null,
    val tap: (() -> Unit)? = null,
) {
    val key = if (edit) "$id|$at" else "$id|$text|$desc|$at"

    fun all(): Sequence<Item> = sequenceOf(this) + kids.asSequence().flatMap { it.all() }
}

internal fun r(x: Int, y: Int, w: Int, h: Int) = Rect(x, y, x + w, y + h)

/** A phone with one practice app, a keyboard, a Back gesture and things that open on top. 720 × 1600, xhdpi. */
internal class PracticePhone(val app: String, label: String, private val cold: Long = 500) {
    private val host = Robolectric.buildService(Screen::class.java).create()
    val screen: Screen = host.get()
    val sky = (screen.application as Sky).also {
        it.screen = screen
        it.prefs.edit().putBoolean("review", false).commit()
    }
    private val looper = shadowOf(Looper.getMainLooper())
    private val handler = Handler(Looper.getMainLooper())
    private val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
    val log = mutableListOf<String>()

    private var front = false
    private var page = emptyList<Item>()
    private var window = 10
    private var keyboard = false
    private var made = mutableListOf<Pair<Node, Item>>()
    private var cover: Triple<String, List<Item>, () -> Unit>? = null
    private var gestures = 0
    private var globals = 0

    /** What the page does with Enter, Back and a launch. */
    var enter: () -> Unit = {}
    var back: () -> Unit = {}
    var open: (Intent) -> Unit = {}
    var keysDescribed = true
    /** Off for apps that never report that their page changed. */
    var reports = true
    var trace = false
    /** How long the app takes to react to a press. */
    var lag = 0L
    /** The first press is swallowed, as happens while a page is still loading. */
    var loses = false
    /** A clock on the page that changes twice a second. */
    var ticking = false
    private var beat = 0
    private var clicks = 0

    init {
        val pm = shadowOf(sky.packageManager)
        val name = ComponentName(app, "$app.Main")
        pm.addActivityIfNotPresent(name).also {
            it.exported = true
            it.nonLocalizedLabel = label
        }
        pm.addIntentFilterForActivity(name, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER); addCategory(Intent.CATEGORY_DEFAULT) })
        shadowOf(screen).setCanDispatchGestures(true)
        sky.engine.refreshApps()
        draw()
    }

    fun later(ms: Long, then: () -> Unit) = handler.postDelayed(then, ms)

    /** Shows [items] as the app's page. [fresh] is a page in a window of its own. */
    fun show(items: List<Item>, fresh: Boolean = false, keys: Boolean = items.any { i -> i.all().any { it.edit && it.focused } }) {
        page = items
        if (fresh) window++
        keyboard = keys
        draw()
    }

    private fun beat() {
        if (!ticking) return
        beat++
        draw()
        later(500) { beat() }
    }

    fun tickClock() {
        ticking = true
        beat()
    }

    fun start(items: () -> Unit) {
        front = true
        items()
    }

    fun leave() {
        front = false
        keyboard = false
        draw()
    }

    /** Something from another app, or the system, sits on top until [closed]. */
    fun cover(pkg: String, items: List<Item>, closed: () -> Unit = {}) {
        cover = Triple(pkg, items, closed)
        draw()
    }

    fun uncover() {
        val old = cover ?: return
        cover = null
        old.third()
        draw()
    }

    private fun act(key: String, own: Boolean, action: Int, value: String): Boolean {
        val items = if (own) page else cover?.second.orEmpty()
        if (own && (!front || cover != null)) return false
        val item = items.asSequence().flatMap { it.all() }.firstOrNull { it.key == key } ?: return false
        if (action == Node.ACTION_CLICK) clicks++
        return when (action) {
            Node.ACTION_CLICK ->
                when {
                    item.edit && item.tap == null -> true.also { if (!item.focused) later(20) { item.focus?.invoke() } }
                    item.tap == null || item.press == Press.REFUSES || item.press == Press.FINGER -> false
                    item.press == Press.DEAF -> true
                    loses -> true.also { loses = false }
                    else -> true.also { later(30 + lag) { item.tap.invoke() } }
                }
            Node.ACTION_FOCUS -> item.edit.also { if (it && !item.focused) later(20) { item.focus?.invoke() } }
            Node.ACTION_SET_TEXT -> (item.type != null).also { if (it) later(20) { item.type?.invoke(value) } }
            Node.ACTION_SCROLL_FORWARD, Node.ACTION_SCROLL_BACKWARD ->
                item.scroll?.invoke(action == Node.ACTION_SCROLL_FORWARD) == true
            else -> false
        }
    }

    private fun draw() {
        val over = cover
        val own = front && over == null
        val pkg = over?.first ?: if (front) app else "home.launcher"
        val items = (over?.second ?: if (front) page else emptyList()) +
            if (own && ticking) listOf(Item("0:%02d".format(beat % 60), r(300, 10, 100, 40))) else emptyList()
        val id = if (over != null) 900 else if (front) window else 1
        val info = Window.obtain().also {
            shadowOf(it).apply { setId(id); setType(Window.TYPE_APPLICATION); setLayer(1); setDisplayId(0); setBoundsInScreen(r(0, 0, 720, 1600)) }
        }
        val now = items.flatMap { it.all() }.associateBy { it.key }
        // A page that is drawn again keeps the controls that are still on it.
        made = made.filter { (node, item) ->
            val same = now[item.key].takeIf { node.windowId == id && node.packageName == pkg }
            shadowOf(node).setRefreshReturnValue(same != null)
            if (same != null) {
                seal.invoke(node, false)
                node.isFocused = same.focused
                node.isSelected = same.selected
                node.isChecked = same.on == true
                node.text = same.text
                node.isShowingHintText = false
                seal.invoke(node, true)
            }
            same != null
        }.takeLast(1500).toMutableList()
        fun build(item: Item): Node =
            Node.obtain().apply {
                packageName = pkg
                if (item.text.isNotEmpty()) text = item.text
                item.desc?.let { contentDescription = it }
                item.hint?.let { hintText = it }
                if (item.id.isNotEmpty()) viewIdResourceName = "$pkg:id/${item.id}"
                isEnabled = true
                isVisibleToUser = Rect.intersects(item.at, r(0, 0, 720, 1600))
                isClickable = item.edit || item.tap != null && item.press != Press.FINGER
                isEditable = item.edit
                isFocused = item.focused
                isFocusable = item.edit
                isSelected = item.selected
                isCheckable = item.on != null
                isChecked = item.on == true
                isScrollable = item.scroll != null
                if (item.scroll != null) {
                    addAction(Node.AccessibilityAction.ACTION_SCROLL_FORWARD)
                    addAction(Node.AccessibilityAction.ACTION_SCROLL_BACKWARD)
                }
                if (item.edit) addAction(Node.AccessibilityAction.ACTION_FOCUS)
                setBoundsInScreen(item.at)
                shadowOf(this).setAccessibilityWindowInfo(info)
                shadowOf(this).setRefreshReturnValue(true)
                shadowOf(this).setOnPerformActionListener { action, args ->
                    act(item.key, own, action, args?.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)?.toString().orEmpty())
                }
                item.kids.forEach { shadowOf(this).addChild(build(it)) }
                made += this to item
                seal.invoke(this, true)
            }
        val root = build(Item(at = r(0, 0, 720, 1600), kids = items))
        shadowOf(info).setRoot(root)
        shadowOf(screen).setRootInActiveWindow(root)
        val board = if (!own || !keyboard) null else Window.obtain().also {
            shadowOf(it).apply { setId(800); setType(Window.TYPE_INPUT_METHOD); setLayer(5); setDisplayId(0); setBoundsInScreen(keys); setRoot(if (keysDescribed) letters() else null) }
        }
        shadowOf(screen).setWindows(listOfNotNull(info, board))
        if (reports)
            screen.onAccessibilityEvent(AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED).apply { packageName = pkg })
    }

    private val keys = r(0, 1050, 720, 550)
    private val enterAt = r(620, 1400, 90, 90)

    private fun letters(): Node {
        fun key(name: String, at: Rect) = Node.obtain().apply {
            packageName = "practice.keys"; text = name; isVisibleToUser = true; isEnabled = true; setBoundsInScreen(at); seal.invoke(this, true)
        }
        return Node.obtain().apply {
            packageName = "practice.keys"; isVisibleToUser = true; isEnabled = true; setBoundsInScreen(keys)
            listOf(key("?123", r(0, 1400, 90, 90)), key(",", r(100, 1400, 60, 90)), key(".", r(540, 1400, 60, 90)), key("Search", enterAt))
                .forEach { shadowOf(this).addChild(it) }
            seal.invoke(this, true)
        }
    }

    private fun finger(x: Int, y: Int) {
        if (cover == null && front && keyboard && keys.contains(x, y)) {
            if (enterAt.contains(x, y)) enter() else log += "typed a stray key"
            return
        }
        val items = cover?.second ?: if (front) page else return
        val hit = items.flatMap { it.all() }.filter { it.at.contains(x, y) && (it.tap != null || it.edit) }.minByOrNull { it.at.width() * it.at.height() } ?: return
        if (hit.tap != null) later(lag) { hit.tap.invoke() } else if (!hit.focused) hit.focus?.invoke()
    }

    /** The simulator leaves out which edge a window hangs on, so put Blu’s card where a phone shows it. */
    private fun hang() {
        fun own(name: String): Any? = Screen::class.java.getDeclaredField(name).apply { isAccessible = true }.get(screen)
        val card = own("pill") as android.view.View? ?: return
        val place = own("place") as android.view.WindowManager.LayoutParams? ?: return
        val info = android.view.View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(card) ?: return
        fun put(name: String, value: Int) = info.javaClass.getDeclaredField(name).apply { isAccessible = true }.setInt(info, value)
        val low = place.gravity and android.view.Gravity.BOTTOM == android.view.Gravity.BOTTOM
        put("mWindowLeft", (720 - card.width) / 2)
        put("mWindowTop", if (low) 1600 - place.y - card.height else place.y)
    }

    /** One step of 50 ms, with whatever Freefall did to the phone in it. */
    fun tick() {
        if (trace) println("STEP ${SystemClock.elapsedRealtime()} ${sky.status} | keys=$keyboard ${page.flatMap { it.all() }.filter { it.edit || it.text.isNotEmpty() || it.desc != null }.take(5).map { it.text.ifEmpty { it.desc ?: "[${it.hint}]" } }} back=${shadowOf(screen).globalActionsPerformed.size} touch=${shadowOf(screen).gesturesDispatched.size} clicks=$clicks")
        looper.idleFor(Duration.ofMillis(50))
        hang()
        val sent = shadowOf(screen).gesturesDispatched
        while (gestures < sent.size) {
            val gesture = sent[gestures++]
            val at = RectF().also { gesture.description().getStroke(0).path.computeBounds(it, true) }
            gesture.callback()?.onCompleted(gesture.description())
            finger(at.left.toInt(), at.top.toInt())
        }
        val asked = shadowOf(screen).globalActionsPerformed
        while (globals < asked.size) {
            if (asked[globals++] != 1) continue
            when {
                cover != null -> uncover()
                !front -> {}
                keyboard -> { keyboard = false; draw() }
                else -> back()
            }
        }
        while (true) {
            val intent = shadowOf(sky).nextStartedActivity ?: break
            if ((intent.component?.packageName ?: intent.`package`) != app) continue
            if (front) open(intent)
            else later(cold) { front = true; open(intent) }
        }
    }

    private fun field(name: String): Any? = Engine::class.java.getDeclaredField(name).apply { isAccessible = true }.get(sky.engine)

    /** Says [request] and waits until Freefall finishes, asks something or gives up. Returns the time it took. */
    /** What the person answers when Blu asks which one is meant. */
    var answers: (String) -> String = { "first" }
    val questions = mutableListOf<String>()

    fun say(request: String, limit: Long = 90_000): Long {
        val began = SystemClock.elapsedRealtime()
        sky.engine.run(request)
        var quiet = 0
        var end = began
        while (SystemClock.elapsedRealtime() - began < limit && quiet < 20) {
            tick()
            if (screen.choosing) {
                questions += screen.asked
                sky.engine.run(answers(screen.asked))
            }
            val busy = (field("sequence") as Job?)?.isActive == true && field("question") == null
            if (busy) { quiet = 0; end = SystemClock.elapsedRealtime() } else quiet++
        }
        return end - began
    }

    fun close() {
        sky.engine.cancel()
        handler.removeCallbacksAndMessages(null)
        host.destroy()
    }
}
