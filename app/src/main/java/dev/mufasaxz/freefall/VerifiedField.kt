package dev.mufasaxz.freefall

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo as Node
import dev.mufasaxz.freefall.control.editorEnter
import dev.mufasaxz.freefall.control.tryEmptyEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal object KeyboardRequest {
    private val combined =
        Regex(
            """(?i)^(?:type|enter|write|input)(?: on (?:the )?keyboard)?[,:]? +(.+?)[, ]+(?:(?:and then|then|and) )?(?:press|hit|tap) (?:the )?(?:keyboard )?(?:enter|return)(?: key)?[.!?]*$"""
        )

    fun text(input: String) =
        combined
            .matchEntire(input.trim())
            ?.groupValues
            ?.get(1)
            ?.trim()
            ?.removeSurrounding("\"")
            ?.takeIf {
                it.length in 1..650 &&
                    ChatIntent.safe(it) &&
                    !Regex("""(?i)\b(?:never|not|don't|don’t|cancel|stop)$""").containsMatchIn(it)
            }

    fun only(input: String) =
        input in
            setOf(
                "keyboard enter",
                "press enter",
                "tap enter",
                "submit search",
                "hit enter",
                "press return",
                "press enter key",
                "press the enter key",
            )
}

internal fun Screen.submitEditor(
    node: Node,
    expected: String,
    searchOnly: Boolean = false,
): Boolean {
    val sky = application as Sky
    val root = root() ?: return false
    if (
        sky.screen !== this ||
            !sky.unlocked ||
            sky.guide ||
            !node.refresh() ||
            !node.isFocused ||
            !node.isVisibleToUser ||
            !node.isEnabled ||
            !node.isEditable ||
            node.isPassword ||
            secretInput(node.inputType) ||
            node.isShowingHintText ||
            node.windowId != root.windowId ||
            node.packageName != root.packageName ||
            node.text?.toString().orEmpty() != expected
    )
        return false
    acted()
    if (
        Build.VERSION.SDK_INT >= 30 &&
            node.actionList.any { it.id == Node.AccessibilityAction.ACTION_IME_ENTER.id }
    )
        return node.performAction(Node.AccessibilityAction.ACTION_IME_ENTER.id)
    return Build.VERSION.SDK_INT >= 33 &&
        runCatching { editorEnter(node, expected, searchOnly) }.getOrDefault(false)
}

/** A reviewed edit belongs only to the original focused field and draft. */
internal class VerifiedField(private val node: Node) {
    private val pkg = node.packageName?.toString()
    private val window = node.windowId
    private val bounds = node.rect()
    private val name = node.viewIdResourceName
    private val hint = node.hintText?.toString()
    private val before = node.value()
    val empty = before.isEmpty()
    private val selection = node.textSelectionStart to node.textSelectionEnd

    private fun Node.value() = if (isShowingHintText) "" else text?.toString().orEmpty()

    private fun current(screen: Screen): Node? {
        val root = screen.root() ?: return null
        if (pkg == null || root.packageName?.toString() != pkg || root.windowId != window)
            return null
        val field = screen.nodes(root).singleOrNull { it.isFocused && it.isEditable } ?: return null
        if (
            field != node ||
                !field.refresh() ||
                field.packageName?.toString() != pkg ||
                field.windowId != window ||
                field.viewIdResourceName != name ||
                !field.isEnabled ||
                !field.isFocused ||
                !field.isVisibleToUser ||
                !field.isEditable ||
                field.isPassword ||
                secretInput(field.inputType)
        )
            return null
        return field
    }

    /** A null value requests a user-reviewed paste. The clipboard stays with Android. */
    suspend fun apply(screen: Screen, value: String?, submit: Boolean = false): String {
        val sky = screen.application as Sky
        val start = SystemClock.elapsedRealtime()
        fun result(outcome: ActionLog.Outcome, message: String): String {
            if (sky.unlocked) sky.activityLog.record(ActionLog.Kind.INPUT, outcome, start)
            return message
        }
        val field = current(screen)
        if (
            sky.screen !== screen ||
                sky.guide ||
                field == null ||
                field.rect() != bounds ||
                field.value() != before ||
                field.hintText?.toString() != hint ||
                value == null && selection != (field.textSelectionStart to field.textSelectionEnd)
        )
            return result(ActionLog.Outcome.FAILED, "The field changed. I left it alone.")
        fun verified(latest: Node, message: String): String {
            if (!submit || value == null) return result(ActionLog.Outcome.VERIFIED, message)
            if (current(screen) != latest || !screen.submitEditor(latest, value))
                return result(
                    ActionLog.Outcome.FAILED,
                    "Text ready. This field didn’t accept Enter.",
                )
            return result(ActionLog.Outcome.VERIFIED, "Enter pressed.")
        }
        if (value == before) return verified(field, "That text is already there.")
        screen.acted()
        val typed = empty && value != null && screen.retryKeyboard(field, value)
        val accepted =
            if (typed) true
            else if (value == null) field.performAction(Node.ACTION_PASTE)
            else if (current(screen) == field && field.value() == before) field.setTextAction(value)
            else return result(ActionLog.Outcome.FAILED, "The field changed. I stopped.")

        suspend fun verify(): String? {
            for (ms in longArrayOf(45, 95, 180, 340)) {
                screen.awaitUpdate(ms)
                val latest =
                    current(screen)
                        ?: return result(
                            ActionLog.Outcome.FAILED,
                            "The field changed. Check the draft.",
                        )
                val text = latest.value()
                if (value == null && accepted && text != before)
                    return result(ActionLog.Outcome.CHANGED, "Pasted. Check the draft.")
                if (value != null && text == value) return verified(latest, "Draft ready.")
            }
            return null
        }
        verify()?.let {
            return it
        }
        if (!accepted && empty && value != null && screen.retryKeyboard(field, value)) {
            verify()?.let {
                return it
            }
        }
        return result(ActionLog.Outcome.FAILED, "I couldn’t verify the text. Check the field.")
    }
}

internal fun secretInput(type: Int): Boolean {
    val variant = type and InputType.TYPE_MASK_VARIATION
    return when (type and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_NUMBER -> variant == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        InputType.TYPE_CLASS_TEXT ->
            variant == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        else -> false
    }
}

internal fun Node.setTextAction(value: String) =
    performAction(
        Node.ACTION_SET_TEXT,
        Bundle().apply { putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) },
    )

/** The IME can block while consulting the app. Never wait for it on the UI thread. */
internal suspend fun Screen.retryKeyboard(
    field: Node,
    value: String,
    knownPlaceholder: Boolean = false,
): Boolean {
    if (
        Build.VERSION.SDK_INT < 33 ||
            !field.isFocused ||
            inputMethod == null ||
            Goal.blocked(field.hintText?.toString().orEmpty())
    )
        return false
    val sky = application as Sky
    val pkg = field.packageName?.toString() ?: return false
    val window = field.windowId
    val bounds = field.rect()
    val name = field.viewIdResourceName
    val job = currentCoroutineContext()
    return withContext(Dispatchers.IO) {
        try {
            tryEmptyEditor(
                field,
                value,
                knownPlaceholder,
                { job.isActive && sky.unlocked && !sky.guide && sky.screen === this@retryKeyboard },
            ) {
                val current = root()
                current != null &&
                    current.windowId == window &&
                    current.packageName?.toString() == pkg &&
                    field.refresh() &&
                    field.windowId == window &&
                    field.packageName?.toString() == pkg &&
                    field.rect() == bounds &&
                    name == field.viewIdResourceName &&
                    field.isFocused &&
                    field.isEnabled &&
                    field.isEditable &&
                    field.isVisibleToUser &&
                    !field.isPassword
            }
        } catch (_: RuntimeException) {
            false
        }
    }
}
