package dev.mufasaxz.freefall

import android.view.accessibility.AccessibilityNodeInfo as Node

/** Distinguish accessibility prompts from user text without normalising the message itself. */
internal object ChatEditor {
    val ids =
        setOf(
            "entry",
            "message_edit_text",
            "chat_input",
            "compose_text",
            "message_input",
            "message_input_text",
            "composer_edit_text",
            "chat_input_edit_text",
            "thread_compose_edittext",
            "message_composer",
            "direct_text_input_text_view",
            "chat_message_input",
        )
    private val marks = Regex("""[\u200b-\u200f\u202a-\u202e\u2060\u2066-\u2069\ufeff]""")
    private val labels =
        setOf(
            "message",
            "type a message",
            "write a message",
            "broadcast",
            "silent broadcast",
            "send a message",
            "signal message",
            "type a message here",
            "type a chat",
            "send a chat",
            "send anonymously",
            "off-thread message",
        )

    private fun cleaned(text: String) =
        Commands.clean(text.replace(marks, "")).trimEnd('.', '…').trimEnd()

    fun prompt(text: String) = text.isNotBlank() && text.length < 90 && cleaned(text) in labels

    private fun supported(pkg: String) = pkg == Apps.TG || pkg == Apps.WA || pkg == Apps.BUSINESS

    fun ambiguous(pkg: String, control: Control) =
        supported(pkg) &&
            control.composer &&
            control.value.isNotEmpty() &&
            (prompt(control.value) || control.value == control.hint)

    fun isEmpty(node: Node, pkg: String, toolbar: Int): Boolean {
        if (!supported(pkg) || !node.isEditable || node.isPassword || secretInput(node.inputType))
            return false
        val id = node.viewIdResourceName.orEmpty().substringAfterLast('/')
        if (id.contains("search", true)) return false
        val hint = node.hintText?.toString().orEmpty()
        val raw = node.text?.toString().orEmpty()
        val known = id in ids
        if (
            !known &&
                !(node.rect().centerY() > toolbar &&
                    (id.isEmpty() || prompt(hint)) &&
                    node.className == "android.widget.EditText")
        )
            return false
        if (raw.replace(marks, "").isBlank()) return true
        // Telegram's custom editor puts the prompt in text and only supplies
        // hintText when a real draft exists. A focused empty field may report -1.
        if (hint.isNotBlank() || !prompt(raw)) return false
        val cursor = node.textSelectionStart
        return cursor == node.textSelectionEnd && (cursor == 0 || cursor == -1 && pkg == Apps.TG)
    }
}
