package dev.mufasaxz.freefall

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo as Node
import kotlinx.coroutines.delay

/** No Settings tree is exposed to the general screen agent. Resolve only this local request. */
internal data class DisplayRequest(val label: String, val option: String? = null) {
    companion object {
        private val rate =
            Regex(
                """^(?:(?:open |go to |in )?(?:phone |android |system )?(?:display )?settings[, ]+(?:(?:and then|then|and) )?)?(?:(?:set|change|switch|adjust|open|find|show|go to|search for|increase|lower|turn on|turn off) )?(?:my |the )?(?:screen |display )?(refresh rate|motion smoothness|smooth display)(?: (?:to |at )?(\d{2,3} *(?:hz|hertz)?|adaptive|high|standard|auto|on|off))?(?: in (?:phone )?settings)?$"""
            )
        private val find =
            Regex(
                """^(?:(?:open |go to |in )?(?:phone |android |system )?settings[, ]+(?:(?:and then|then|and) )?(?:open|go to|show|find|search(?: for)?|look for) (.{2,54})|(?:open|show|find|search(?: for)?|look for) (.{2,54}) in (?:my |the )?(?:phone |android |system )?settings)$"""
            )
        private val titles =
            setOf(
                "refresh rate",
                "screen refresh rate",
                "display refresh rate",
                "motion smoothness",
                "smooth display",
                "screen refresh speed",
            )

        fun parse(words: String): DisplayRequest? {
            val text = Commands.clean(words).trimEnd('.', '!', '?')
            val m = rate.matchEntire(text)
            if (m != null) {
                val raw = m.groupValues[2].replace("hertz", "hz").replace(" ", "")
                val value =
                    if (raw.firstOrNull()?.isDigit() == true) {
                        val hz =
                            raw.removeSuffix("hz").toIntOrNull()?.takeIf { it in 24..360 }
                                ?: return null
                        "${hz}hz"
                    } else
                        raw.ifEmpty {
                            when {
                                text.startsWith("turn on ") -> "on"
                                text.startsWith("turn off ") -> "off"
                                else -> null
                            }
                        }
                return DisplayRequest(m.groupValues[1], value)
            }
            val f = find.matchEntire(text)?.groupValues ?: return null
            val query = f[1] + f[2]
            if (
                !query.matches(Regex("[a-z0-9 -]{2,54}")) ||
                    Goal.blocked(query) ||
                    Regex(
                            """\b(?:then|tap|click|toggle|enable|disable|grant|turn|erase|reset|install|accessibility|admin|developer|account|security|lock|usb|debug|vpn|payment|unlock|factory|delete|password|fingerprint|pin|biometric)\b"""
                        )
                        .containsMatchIn(query)
            )
                return null
            return DisplayRequest(query)
        }
    }

    private val refresh
        get() = label in titles

    val intent
        get() = Intent(if (refresh) Settings.ACTION_DISPLAY_SETTINGS else Settings.ACTION_SETTINGS)

    fun matches(text: String) =
        Commands.clean(text).let {
            it == label ||
                refresh && it in titles ||
                label == "dolby atmos" && Apps.key(it.removeSuffix("™")) == "dolbyatmos"
        }

    fun selection(text: String) =
        option != null && text.trim().lowercase().replace(" ", "").replace("hertz", "hz") == option

    suspend fun run(screen: Screen, owner: String): String {
        var search = false
        var typed = false
        var current = owner
        fun page(): List<Node> {
            val root = screen.settingsPanel(owner, search) ?: return emptyList()
            current = root.packageName.toString()
            val nodes = screen.nodes(root, true)
            if (nodes.any { it.isPassword || it.packageName?.toString() != current })
                return emptyList()
            return nodes
        }
        fun clickable(node: Node) =
            generateSequence(node) { it.parent }
                .take(4)
                .firstOrNull {
                    it.isEnabled &&
                        it.isClickable &&
                        !it.isEditable &&
                        !it.isPassword &&
                        it.packageName?.toString() == current
                }
        fun active(node: Node) =
            screen.settingsPanel(owner, search)?.let {
                it.windowId == node.windowId && it.packageName?.toString() == current
            } == true

        fun tap(node: Node): Boolean {
            val label = node.label()
            val target = clickable(node) ?: return false
            if (
                !node.refresh() ||
                    node.label() != label ||
                    !target.refresh() ||
                    !target.isVisibleToUser ||
                    !active(node) ||
                    clickable(node) != target
            )
                return false
            screen.acted()
            return target.performAction(Node.ACTION_CLICK)
        }
        var scrolling = 0
        var selected = false
        var opened = false
        var wait = 0
        repeat(32) {
            delay(if (it == 0) 100 else 185)
            val nodes = page()
            if (nodes.isEmpty()) return@repeat
            val query =
                nodes.singleOrNull {
                    it.isEditable &&
                        !it.isPassword &&
                        (it.viewIdResourceName?.contains("search") == true ||
                            it.hintText?.contains("Search", true) == true)
                }
            if (search && typed && (query == null || !query.text?.toString().equals(label, true)))
                return "The Settings search changed. Check the results."
            val rows =
                if (search && !typed) emptyList()
                else nodes.filter { !it.isEditable && matches(it.label()) && clickable(it) != null }
            if (!opened && rows.size == 1) {
                val row = rows.single()
                if (option in setOf("on", "off")) {
                    val control = clickable(row) ?: return "Check $label in Settings."
                    if (!control.isCheckable) return "Choose the switch in Settings."
                    if (control.isChecked == (option == "on")) return "$label is already $option."
                } else if (clickable(row)?.isCheckable == true)
                    return "Choose the switch in Settings."
                if (!tap(row)) return "The setting changed. Please check it."
                opened = true
                if (option == null) return "Opened $label in Settings."
                return@repeat
            }
            if (opened) {
                if (option in setOf("on", "off")) {
                    if (
                        rows
                            .singleOrNull()
                            ?.let { clickable(it) }
                            ?.let { it.isCheckable && it.isChecked == (option == "on") } == true
                    )
                        return "$label is $option."
                    return@repeat
                }
                val choice =
                    nodes.singleOrNull {
                        selection(it.label()) && !it.isEditable && clickable(it) != null
                    }
                if (choice != null && nodes.any { matches(it.label()) }) {
                    val control = clickable(choice)
                    if (
                        control?.isChecked == true ||
                            control?.isSelected == true ||
                            choice.isSelected
                    )
                        return "Selected $option. Check Settings for an Apply button."
                    if (!selected) selected = tap(choice)
                }
                return@repeat
            }
            if (refresh) {
                if (++wait % 3 == 0 && scrolling < 5) {
                    val list = nodes.firstOrNull { it.isScrollable } ?: return@repeat
                    if (
                        active(list) &&
                            list.refresh() &&
                            list.performAction(Node.ACTION_SCROLL_FORWARD)
                    )
                        scrolling++
                }
            } else if (!search) {
                val button =
                    nodes.firstOrNull {
                        (it.label().lowercase() in
                            setOf("search settings", "search", "search in settings") ||
                            it.viewIdResourceName?.endsWith("/search_action_bar") == true) &&
                            !it.isEditable
                    }
                if (button != null) search = tap(button)
                else if (
                    nodes.any { it.isEditable && it.hintText?.contains("Search", true) == true }
                )
                    search = true
            } else if (!typed) {
                val field = query ?: return@repeat
                if (
                    field.refresh() &&
                        (field.text.isNullOrBlank() || field.isShowingHintText) &&
                        active(field)
                )
                    typed =
                        field.performAction(
                            Node.ACTION_SET_TEXT,
                            Bundle().apply {
                                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, label)
                            },
                        )
            }
        }
        return when {
            selected -> "Tapped $option. Check the selected rate in Settings."
            opened -> "Choose an available refresh rate on this phone."
            typed -> "Check the Settings results for $label."
            else -> "I couldn’t verify $label on this phone. Settings is open."
        }
    }
}
