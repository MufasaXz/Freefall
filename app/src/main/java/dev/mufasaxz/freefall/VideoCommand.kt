package dev.mufasaxz.freefall

internal data class VideoCommand(val seconds: Int, val front: Boolean) {
    companion object {
        private val start =
            Regex(
                """(?i)^(?:open (?:the )?(?:video )?camera[, ]+(?:(?:and then|then|and) )?)?(?:start recording|record|make|shoot|take|capture|start) (?:a |the )?(?:(\d{1,3})[ -](seconds?|minutes?) )?(?:(selfie|front camera) )?(?:video|video recording|movie|clip)(?: (?:with|using|on) (?:the )?(front|back|rear) camera)?(?: for (\d{1,3}|one|two|three|five|ten|fifteen|thirty|sixty) (seconds?|minutes?))?[.!]?$"""
            )

        fun parse(words: String): VideoCommand? {
            val m = start.matchEntire(words.trim())?.groupValues ?: return null
            if (m[1].isNotEmpty() && m[5].isNotEmpty() || m[3].isNotEmpty() && m[4].isNotEmpty())
                return null
            val n = m[1].ifEmpty { m[5] }
            val length =
                if (n.isEmpty()) 300
                else
                    (DeviceControls.number(n.lowercase()) ?: return null) *
                        if ((m[2] + m[6]).startsWith("min", true)) 60 else 1
            return VideoCommand(
                length.takeIf { it in 1..600 } ?: return null,
                m[3].isNotBlank() || m[4].equals("front", true),
            )
        }
    }
}
