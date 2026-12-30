package dev.mufasaxz.freefall

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Apps open where they were left: on a product, in a chat, half way down a list or under an offer.
 * This finds the way from there to a page that has Search, one step at a time, as a person would.
 * It closes notices, goes up and goes back. It never agrees to anything.
 */
internal class WayBack(private val screen: Screen, private val pkg: String, private val chat: Boolean = false) {
    private val sky
        get() = screen.application as Sky

    val messenger = pkg in SocialApps.chats
    private var backs = 0
    private var rolls = 0
    private var reopened = false
    private val closed = mutableSetOf<String>()

    private suspend fun read(): List<Node> =
        Reading.read {
            screen.root()?.takeIf { it.packageName?.toString() == pkg }?.let(screen::nodes).orEmpty()
                .filter { it.isEnabled && !it.rect().isEmpty }
        }

    private fun shape(all: List<Node>) = all.map { it.label() to it.rect() }

    private fun live() = sky.unlocked && !sky.guide && sky.screen === screen

    private suspend fun changed(before: List<Pair<String, Rect>>, limit: Long) =
        screen.settle(limit) { read().let { now -> Reading.read { shape(now) } } != before }

    /** One step nearer. False means there is nothing sensible left to try on this page. */
    suspend fun step(): Boolean {
        currentCoroutineContext().ensureActive()
        if (!live()) return false
        val all = read()
        if (all.isEmpty()) return false
        return notice(all) || chat && tab(all) || roll(all) || up(all)
    }

    /** Closes an offer or a reminder that covers the page. */
    suspend fun notice(all: List<Node>? = null): Boolean {
        val page = all ?: read()
        val cross =
            Reading.read {
                if (page.any { it.isEditable }) return@read null
                val controls = page.count { it.isClickable }
                page.firstOrNull { controls <= 14 && Words.dismiss(it.label()) && it.presses() != null }
                    ?: page.firstOrNull {
                        controls <= 6 && Words.close(it.label(), it.viewIdResourceName.orEmpty().substringAfterLast('/')) && it.presses() != null
                    }
            } ?: return false
        if (!closed.add(cross.label() + cross.viewIdResourceName + cross.rect())) return false
        return press(cross, page)
    }

    /** Calls and Updates have a search of their own, which never finds a chat. */
    suspend fun tab(all: List<Node>? = null): Boolean {
        val page = all ?: read()
        val tab =
            Reading.read {
                val area = screen.root()?.rect() ?: return@read null
                page.firstOrNull { n ->
                    val y = n.rect().centerY() - area.top
                    if (!Words.chats(n.label()) || y in area.height() * 3 / 10..area.height() * 3 / 4) return@firstOrNull false
                    val item = n.presses() ?: return@firstOrNull false
                    val row = item.parent ?: return@firstOrNull false
                    row.childCount >= 3 && !item.chosen() &&
                        (0 until row.childCount).any { row.getChild(it)?.takeIf { other -> other != item }?.chosen() == true }
                }
            } ?: return false
        return press(tab, page)
    }

    private fun Node.chosen(depth: Int = 0): Boolean =
        isSelected || isCheckable && isChecked ||
            depth < 2 && (0 until minOf(6, childCount)).any { getChild(it)?.chosen(depth + 1) == true }

    /** Many search bars scroll away with the list below them. */
    private suspend fun roll(all: List<Node>): Boolean {
        if (rolls >= 6) return false
        val list =
            Reading.read {
                if (arrow(all) != null) null
                else
                    all.filter { it.isScrollable && it.actionList.any { a -> a.id == Node.ACTION_SCROLL_BACKWARD } }
                        .maxByOrNull { it.rect().let { r -> r.width() * r.height() } }
            }
        rolls++
        if (list == null) return false
        val before = Reading.read { shape(all) }
        screen.acted()
        if (list.performAction(Node.ACTION_SCROLL_BACKWARD) && changed(before, 700)) return true
        rolls = 6
        return false
    }

    private fun arrow(all: List<Node>): Node? {
        val area = screen.root()?.rect() ?: return null
        return all.firstOrNull {
            it.rect().centerY() <= area.top + screen.dp(120) && !it.isEditable && it.presses() != null &&
                (Words.back(it.label()) || Words.backId(it.viewIdResourceName.orEmpty().substringAfterLast('/')) ||
                    it.rect().centerX() < area.left + area.width() / 4 && Words.close(it.label(), ""))
        }
    }

    suspend fun hasArrow(): Boolean = read().let { all -> Reading.read { arrow(all) != null } }

    /** One of the app’s main pages. Going back from there would leave the app. */
    private fun main(all: List<Node>): Boolean {
        val area = screen.root()?.rect() ?: return false
        return all.any {
            it.isSelected && it.rect().top > area.top + area.height() * 3 / 4 &&
                generateSequence(it) { n -> n.parent }.take(4).any { n -> n.childCount >= 3 && n.rect().height() < area.height() / 5 }
        }
    }

    /** Something the person has written and not sent. Only messengers are known to keep it. */
    private fun draft(all: List<Node>) =
        all.any {
            val text = it.text?.toString().orEmpty()
            it.isEditable && !it.isShowingHintText && text.isNotBlank() && !text.contentEquals(it.hintText ?: "") &&
                !Words.composer(text) && !ChatEditor.prompt(text) && !Words.searchBar(text) &&
                !Words.searchId(it.viewIdResourceName.orEmpty().substringAfterLast('/')) && !Words.searchBar(it.hintText?.toString().orEmpty())
        }

    /** Up with the page’s own arrow, or Back when it has none. */
    suspend fun up(all: List<Node>? = null): Boolean {
        val page = all ?: read()
        if (backs >= 5 || page.isEmpty() || !live()) return false
        val (own, stay) = Reading.read { arrow(page).let { it to (it == null && main(page) || !chat && draft(page)) } }
        if (stay) return false
        backs++
        if (own != null && press(own, page)) return true
        val keyboard = screen.keyboardOpen
        val before = Reading.read { shape(page) }
        screen.acted()
        screen.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        val moved = screen.settle(1200) { keyboard && !screen.keyboardOpen || read().let { now -> Reading.read { shape(now) } } != before }
        if (moved && screen.rootInActiveWindow?.packageName?.toString() != pkg) return reopen()
        return moved
    }

    /** Back from the first page closes the app. It opens again on a page that has everything. */
    private suspend fun reopen(): Boolean {
        if (reopened || !live()) return false
        reopened = true
        val intent = screen.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        screen.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return screen.settle(6000) { read().size > 3 }
    }

    private suspend fun press(node: Node, page: List<Node>): Boolean {
        val before = Reading.read { shape(page) }
        val at = node.rect()
        val window = node.windowId
        screen.cursor.fly(at)
        screen.cursor.press()
        screen.acted()
        if (node.presses()?.performAction(Node.ACTION_CLICK) == true && changed(before, 1100)) return true
        if (!live() || !node.refresh() || node.rect() != at) return changed(before, 200)
        return screen.inject(Touch("tap", listOf(at.centerX(), at.centerY()), 60L), window, pkg) && changed(before, 900)
    }
}

/** The control that answers when these words are pressed: this one or a box around it. */
internal fun Node.presses(outside: Rect? = null): Node? =
    generateSequence(this) { it.parent }
        .take(7)
        .takeWhile { it.windowId == windowId && it.isEnabled && !it.isPassword && (outside == null || !it.rect().contains(outside)) }
        .firstOrNull { it.isVisibleToUser && (it.isClickable || it.actionList.any { a -> a.id == Node.ACTION_CLICK }) }
