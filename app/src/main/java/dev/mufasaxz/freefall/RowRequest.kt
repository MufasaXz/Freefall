package dev.mufasaxz.freefall

/** Spoken positions refer to collection order, never to traversal or model IDs. */
internal data class RowRequest(val position: Int, val highlight: Boolean = false) {
    companion object {
        private val ordinals =
            listOf(
                    "first|1st|top|pehla|pahla",
                    "second|2nd|doosra|dusra",
                    "third|3rd|teesra|tisra",
                    "fourth|4th|chautha",
                    "fifth|5th|paanchva",
                    "sixth|6th",
                    "seventh|7th",
                    "eighth|8th",
                    "ninth|9th",
                    "tenth|10th",
                )
                .map { Regex(it) }
        private val request =
            Regex(
                """(open|tap|choose|select|highlight|point to) (?:the )?(\S+) (?:search )?(?:result|one|item|entry|row|link|website|page|product)"""
            )
        private val hindi =
            Regex("""(\S+) (?:result|item|link|product) (?:kholo|khol do|open karo)""")

        fun parse(text: String): RowRequest? {
            val words = Commands.clean(text).trimEnd('.', '!', '?')
            val english = request.matchEntire(words)
            val number =
                english?.groupValues?.get(2)
                    ?: hindi.matchEntire(words)?.groupValues?.get(1)
                    ?: return null
            val index = ordinals.indexOfFirst { it.matches(number) }
            if (index < 0) return null
            return RowRequest(
                index + 1,
                english?.groupValues?.get(1) in setOf("highlight", "point to"),
            )
        }
    }

    data class Row(
        val node: Int,
        val list: Int,
        val order: Int,
        val top: Int,
        val bottom: Int,
        val label: String,
    )

    /** Reject a scrolled, multi-list, overlapping, incomplete or ambiguous collection. */
    fun target(rows: List<Row>): Row? {
        if (position !in 1..10 || rows.size < position || rows.any { it.list != rows.first().list })
            return null
        val ordered = rows.sortedBy { it.order }
        for ((i, row) in ordered.withIndex()) {
            if (row.order != i || row.bottom <= row.top || i > 0 && row.top < ordered[i - 1].bottom)
                return null
        }
        val target = ordered[position - 1]
        return target.takeIf { row ->
            row.label.isNotBlank() &&
                !Goal.blocked(row.label) &&
                !Regex("""(?i)\b(?:ad|sponsored|advertisement|add to (?:bag|cart)|remove|send)\b""")
                    .containsMatchIn(row.label) &&
                ordered.count { it.label.equals(row.label, true) } == 1
        }
    }
}
