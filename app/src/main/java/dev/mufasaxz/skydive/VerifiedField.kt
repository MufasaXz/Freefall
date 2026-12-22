package dev.mufasaxz.skydive

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo as Node
import dev.freedive.tryEmptyEditor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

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
    suspend fun apply(screen: Screen, value: String?): String {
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
        if (value == before)
            return result(ActionLog.Outcome.VERIFIED, "That text is already there.")
        screen.acted()
        val accepted =
            if (value == null) field.performAction(Node.ACTION_PASTE)
            else field.setTextAction(value)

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
                if (value != null && text == value)
                    return result(ActionLog.Outcome.VERIFIED, "Draft ready.")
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
