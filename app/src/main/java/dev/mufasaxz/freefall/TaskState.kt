package dev.mufasaxz.freefall

import android.net.Uri

/**
 * One unlocked task, including handoffs through the picker and the camera. Never serialize command
 * text, screen data or file grants to disk.
 */
internal class TaskState(
    val originalGoal: String,
    val subGoals: List<String>,
    val targetDevice: String? = null,
) {
    enum class Phase {
        PLAN,
        OBSERVE,
        ACT,
        VERIFY,
        RECOVER,
        REVIEW,
        STOPPED,
    }

    data class Event(val action: String, val result: String, val screenChanged: Boolean?)

    var phase = Phase.PLAN
    private val recent = ArrayDeque<Event>()
    val history
        get() = recent.toList()

    var lastCapturedPhoto: Uri? = null
    var copiedText: String? = null

    fun remember(action: String, result: String, changed: Boolean?) {
        if (recent.size >= 8) recent.removeFirst()
        recent.addLast(Event(action, result, changed))
        phase = if (changed == false) Phase.RECOVER else Phase.OBSERVE
    }

    companion object {
        fun plan(goal: String, device: String?): TaskState {
            val capture = Capture.parse(goal)
            val file = Commands.fileRequest(goal)
            val steps =
                when {
                    capture != null || file != null ->
                        buildList {
                            add(if (capture != null) "Capture photo" else "Choose attachment")
                            if (capture?.via != null || file?.app != null) add("Review attachment")
                            if (capture?.hint != null || file?.recipient != null)
                                add("Select recipient")
                            if (capture?.via != null || file?.app != null) add("Review send")
                        }
                    else ->
                        goal.split(
                            Regex(
                                """(?i),? (?:and then|and|then) (?=(?:go|click|switch|open|search|find|tap|type|send|scroll|read|share)\b)"""
                            ),
                            limit = 10,
                        )
                }
            return TaskState(goal, steps, device)
        }
    }
}

internal object Guidance {
    fun next(text: String): String {
        val chat = Requests.parse(text) as? Request.Chat
        val capture = Capture.parse(text)
        if (capture != null)
            return "Open Camera, frame the photo and tap the shutter." +
                (capture.via?.let {
                    " Choose Share, then $it and ${capture.hint ?: "your recipient"}."
                } ?: "")
        if (chat != null)
            return "Open ${if(chat.pkg==Apps.TG) "Telegram" else "WhatsApp"}, tap Search and choose ${chat.recipient}." +
                if (chat.body.isNotEmpty()) " Check the chat title before typing." else ""
        val plan = Workflow.parse(text)
        if (plan?.app != null)
            return "Open ${plan.app}, then ${text.substringAfter(plan.app).trim().removePrefix("and ").removePrefix("then ")}."
        return "Guide mode is on. Say “highlight” and the label of a visible control."
    }
}
