package dev.mufasaxz.freefall

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Numbers are temporary references to a specific set of visible controls. */
internal sealed interface NumberCommand {
    data object Show : NumberCommand

    data object Hide : NumberCommand

    data class Tap(val index: Int) : NumberCommand

    companion object {
        private val base =
            ("zero one two three four five six seven eight nine ten eleven twelve " +
                    "thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty")
                .split(" ")
        private val numbers = base + base.subList(1, 10).map { "twenty $it" } + "thirty"
        private val show =
            Regex(
                """(?:show|display) (?:me )?(?:the )?(?:numbers|controls|numbered controls)|number (?:the )?(?:buttons|controls|screen)|numbers dikhao"""
            )
        private val hide =
            Regex(
                """(?:hide|clear|remove) (?:the )?(?:numbers|numbered controls|controls)|numbers hatao"""
            )
        private val tap =
            Regex(
                """(?:click|tap|press)(?: on)? (?:the )?(?:number |button |# ?)?([a-z -]+|[0-9]{1,2})"""
            )

        fun parse(text: String): NumberCommand? {
            val s = Commands.clean(text).trimEnd('.', '!', '?')
            if (show.matches(s)) return Show
            if (hide.matches(s)) return Hide
            val digit = tap.matchEntire(s)?.groupValues?.get(1) ?: return null
            val number = digit.toIntOrNull() ?: numbers.indexOf(digit.replace('-', ' '))
            if (number !in 1..30) return null
            return Tap(number)
        }
    }
}

internal class NumberedControls
private constructor(
    val entries: List<Entry>,
    private val started: Long = SystemClock.elapsedRealtime(),
) {
    data class Entry(
        val node: Node,
        val pkg: String,
        val window: Int,
        val area: Rect,
        val id: String?,
        val kind: String?,
        val label: String,
        val checked: Boolean?,
        val selected: Boolean,
        val x: Int,
        val y: Int,
    )

    fun review(item: Entry, reviews: Boolean) =
        reviews ||
            item.checked != null ||
            item.label.isBlank() ||
            Goal.blocked(item.label) ||
            Dictation.requiresReview(item.label, false, null) ||
            Goal.blocked(item.id.orEmpty().substringAfterLast('/').replace('_', ' ')) ||
            entries.count { it.label.equals(item.label, true) } != 1 ||
            Regex(
                    """(?i)\b(follow|join|reply|upload|comment|forward|like|invite|dial|sign|log|connect|pair|enable|disable|start trial)\b"""
                )
                .containsMatchIn(item.label)

    fun valid(screen: Screen): Boolean =
        SystemClock.elapsedRealtime() - started < LIFETIME && scan(screen)?.entries == entries

    /** Never fall back to tapping a coordinate if Android has replaced a node. */
    fun take(screen: Screen, number: Int): Entry? {
        if (SystemClock.elapsedRealtime() - started >= LIFETIME) return null
        val now = scan(screen) ?: return null
        if (entries != now.entries) return null
        val live = now.entries.getOrNull(number - 1) ?: return null
        val n = live.node
        if (
            !n.refresh() ||
                !eligible(n, live.pkg, live.window) ||
                n.rect() != live.area ||
                n.label() != live.label ||
                n.viewIdResourceName != live.id ||
                n.isSelected != live.selected ||
                (if (n.isCheckable) n.isChecked else null) != live.checked ||
                screen.blocks(live.area)
        )
            return null
        return live
    }

    companion object {
        const val LIFETIME = 25000L

        private fun eligible(n: Node, pkg: String, window: Int) =
            n.windowId == window &&
                n.packageName?.toString() == pkg &&
                n.isVisibleToUser &&
                n.isEnabled &&
                !n.isPassword &&
                !n.isEditable &&
                n.isClickable &&
                !n.rect().isEmpty &&
                ChatIntent.safe(n.label())

        fun scan(screen: Screen): NumberedControls? {
            val root = screen.root() ?: return null
            val pkg = root.packageName?.toString() ?: return null
            val all = screen.nodes(root, true)
            if (all.any { it.isPassword || secretInput(it.inputType) }) return null
            val metrics = screen.resources.displayMetrics
            val frame = Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
            val radius = screen.dp(13)
            if (frame.width() < 2 * radius || frame.height() < 2 * radius) return null
            val targets =
                all.filter {
                        eligible(it, pkg, root.windowId) &&
                            frame.contains(it.rect()) &&
                            !screen.blocks(it.rect())
                    }
                    .sortedWith(
                        compareBy({ it.rect().top }, { it.rect().left }, { it.rect().width() })
                    )
            val bounds = targets.groupingBy { it.rect() }.eachCount()
            val entries = mutableListOf<Entry>()
            for (n in targets) {
                val r = n.rect()
                if (bounds[r] != 1) continue
                val x1 = minOf(r.centerX(), r.left + radius).coerceIn(radius, frame.right - radius)
                val x2 = maxOf(r.centerX(), r.right - radius).coerceIn(radius, frame.right - radius)
                val y = minOf(r.centerY(), r.top + radius).coerceIn(radius, frame.bottom - radius)
                val x =
                    listOf(x1, x2).firstOrNull { px ->
                        entries.none {
                            kotlin.math.abs(it.x - px) < radius * 2 &&
                                kotlin.math.abs(it.y - y) < radius * 2
                        }
                    } ?: continue
                entries.add(
                    Entry(
                        n,
                        pkg,
                        root.windowId,
                        r,
                        n.viewIdResourceName,
                        n.className?.toString(),
                        n.label(),
                        if (n.isCheckable) n.isChecked else null,
                        n.isSelected,
                        x,
                        y,
                    )
                )
                if (entries.size == 30) break
            }
            return entries.takeIf { it.isNotEmpty() }?.let { NumberedControls(it) }
        }
    }
}
