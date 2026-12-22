package dev.mufasaxz.freefall

data class Dictation(val body: String, val send: Boolean) {
    companion object {
        val dispatch =
            Regex(
                """(?i)[,;.]? (?:and then|then|and) (?:send(?: it| this| (?:this |the )?(?:message|text|msg))?|hit send|press send|tap send)[.!?]*$"""
            )
        private val prefix =
            Regex(
                """(?i)^(?:(?:in|on) (?:what['’]?s ?app|telegram) )?(?:type|reply|write|draft|text)(?: (?:a |the |this )?(?:message|text)(?: saying)?)?[,:]? +(.+)$"""
            )

        fun parse(raw: String): Dictation? {
            val s = raw.trim().replace(Regex("""\s+"""), " ")
            if (
                s.length > 700 ||
                    s.endsWith(" on screen", true) ||
                    s.startsWith("write on screen ", true)
            )
                return null
            val body = prefix.matchEntire(s)?.groupValues?.get(1) ?: return null
            val send = dispatch.containsMatchIn(body)
            val value = body.replace(dispatch, "").trim()
            return if (value.isBlank()) null else Dictation(value, send)
        }

        // Keep names, numbers and negations intact. Only fix unambiguous spelling and spacing.
        fun polish(body: String): String {
            val words =
                mapOf(
                    "teh" to "the",
                    "dont" to "don't",
                    "cant" to "can't",
                    "im" to "I'm",
                    "ive" to "I've",
                    "youre" to "you're",
                    "didnt" to "didn't",
                    "doesnt" to "doesn't",
                    "recieve" to "receive",
                    "tommorow" to "tomorrow",
                    "tomorow" to "tomorrow",
                    "i" to "I",
                )
            val cleaned =
                body
                    .trim()
                    .replace(Regex("""\b[a-z]+\b""")) { words[it.value] ?: it.value }
                    .replace(Regex("""\s+([,.!?])"""), "$1")
            val fixed = if (cleaned.startsWith("am on my way", true)) "I $cleaned" else cleaned
            return fixed.replaceFirstChar { it.uppercase() }
        }

        private val privateData =
            Regex(
                """(?i)\b(?:passcode|pin|otp|password|code|bank|payment|pay|card|secret|private|transfer|address|money|medical|account|verification|delete|purchase|urgent|important)\b|\d{4,}|https?://|@|[₹$€£]"""
            )

        fun requiresReview(
            text: String,
            review: Boolean,
            first: String?,
            recipient: String? = null,
        ): Boolean {
            if (review || text.length > 240 || privateData.containsMatchIn(text)) return true
            if (first == null) return false
            val other = Requests.parse(Commands.request(first)) as? Request.Chat
            val spoken = Dictation.parse(first)
            if (other != null && (!other.send || !other.recipient.equals(recipient, true)))
                return true
            if (other == null && spoken?.send != true) return true
            val original = other?.body ?: spoken?.body ?: return true
            return Apps.key(polish(original)) != Apps.key(text)
        }
    }
}
