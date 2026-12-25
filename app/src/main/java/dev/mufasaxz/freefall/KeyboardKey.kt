package dev.mufasaxz.freefall

import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Window
import android.view.inputmethod.EditorInfo

/** The real Enter, Search or Go key at the end of the keyboard's last row. */
internal object KeyboardKey {
    class Key(val label: String, val rect: Rect)

    private val names =
        Regex(
            """(?i)(?:search|enter|return|go|done|next|खोजें|खोज|एंटर|buscar|ir|intro|aceptar|pesquisar|rechercher|entrée|suchen|eingabe|cari|cerca|invio)(?: (?:key|button))?"""
        )
    private val sends = Regex("""(?i)\b(?:send|भेजें|enviar|envoyer|senden|kirim|invia)\b""")

    /**
     * Matches the name in any row of keys, but not in the strip above them, which has its own Search.
     * Without a known name it is the last key of the lowest row, in every common layout.
     */
    fun find(keys: List<Key>, board: Rect): Key? {
        val low = keys.filter { !it.rect.isEmpty && it.rect.centerY() > board.top + board.height() * .5f && it.rect.width() < board.width() / 2 }
        val right = low.filter { it.rect.centerX() > board.left + board.width() * .75f }
        val named = right.filter { names.matches(it.label.trim()) }.maxByOrNull { it.rect.bottom }
        if (named != null) return named
        // The space bar is too wide for [low], so three more keys make a row.
        val rows = low.groupBy { key -> low.filter { kotlin.math.abs(it.rect.centerY() - key.rect.centerY()) < key.rect.height() / 2 }.minOf { it.rect.top } }
        val last = rows.values.filter { it.size >= 3 }.maxByOrNull { row -> row.maxOf { it.rect.centerY() } } ?: return null
        return last.maxBy { it.rect.right }
            .takeIf { it.rect.right > board.left + board.width() * .85f && !sends.containsMatchIn(it.label) }
    }

    /** Where that key sits when a keyboard doesn't describe its keys at all. */
    fun guess(board: Rect, density: Float, inset: Int): Rect {
        val x = board.right - (28 * density).toInt()
        val y = board.bottom - maxOf(inset, (48 * density).toInt()) - (29 * density).toInt()
        return Rect(x - 1, y - 1, x + 1, y + 1)
    }
}

private fun Screen.board(): Pair<Window, Rect>? =
    windows.firstOrNull { it.type == Window.TYPE_INPUT_METHOD }?.let { window ->
        val area = Rect()
        if (Build.VERSION.SDK_INT >= 33) {
            val touchable = android.graphics.Region()
            window.getRegionInScreen(touchable)
            area.set(touchable.bounds)
        }
        if (area.isEmpty) window.getBoundsInScreen(area)
        (window to area).takeIf { area.height() > resources.displayMetrics.density * 120 }
    }

internal val Screen.keyboardOpen
    get() = board() != null

private fun Screen.sendsMessages() =
    Build.VERSION.SDK_INT >= 33 &&
        inputMethod?.currentInputEditorInfo?.let {
            it.imeOptions and EditorInfo.IME_MASK_ACTION == EditorInfo.IME_ACTION_SEND
        } == true

/** Opens the keyboard with a tap on [field] if it is closed. */
internal suspend fun Screen.raiseKeyboard(field: Node): Boolean {
    if (keyboardOpen) return true
    val root = root() ?: return false
    val at = field.rect()
    if (at.isEmpty) return false
    val touch = Touch("tap", listOf(at.left + at.width() * 2 / 5, at.centerY()), 60L)
    return inject(touch, root.windowId, root.packageName?.toString().orEmpty()) && settle(1200) { keyboardOpen }
}

/**
 * Taps the key itself, as a finger does. Some apps ignore every other way of asking for a search.
 * With [guess] it uses the usual place of the key, for keyboards that don't describe their keys.
 */
internal suspend fun Screen.tapEnterKey(guess: Boolean = false, search: Boolean = true): Boolean {
    val app = root()?.packageName?.toString() ?: return false
    if (search && sendsMessages()) return false
    val (window, area) = board() ?: return false
    val spot =
        if (guess) KeyboardKey.guess(area, resources.displayMetrics.density, bottomInset())
        else
            Reading.read {
                window.root?.let { nodes(it) }.orEmpty()
                    .filter { it.childCount == 0 && it.isVisibleToUser }
                    .map { KeyboardKey.Key(it.label(), it.rect()) }
                    .let { KeyboardKey.find(it, area) }
            }?.rect ?: return false
    if (!area.contains(spot.centerX(), spot.centerY())) return false
    cursor.fly(spot)
    cursor.press()
    return tapKey(spot, app)
}

private fun Screen.bottomInset(): Int {
    if (Build.VERSION.SDK_INT < 30) return 0
    val metrics = getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics
    return metrics.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom
}
