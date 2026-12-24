package dev.mufasaxz.freefall

/** Reads “the second one” or part of a row's own label as a pick from a short list. */
internal object Choice {
    private val order =
        listOf(
            setOf("1", "1st", "first", "one", "pehla", "pehle wala"),
            setOf("2", "2nd", "second", "two", "dusra", "doosra"),
            setOf("3", "3rd", "third", "three", "teesra", "tisra"),
            setOf("4", "4th", "fourth", "four"),
            setOf("5", "5th", "fifth", "five"),
            setOf("6", "6th", "sixth", "six"),
        )

    fun spoken(words: String, labels: List<String>): Int? {
        val text = Commands.clean(words).trimEnd('.', '!', '?')
        if (text in setOf("cancel", "stop", "none", "no", "none of these")) return -1
        val plain =
            text
                .replaceFirst(Regex("^(?:open|choose|select|pick|send|share|play|number|the) (?:number |the )?"), "")
                .removeSuffix(" one")
                .trim()
        val n = order.indexOfFirst { plain in it }
        if (n >= 0) return n.takeIf { it < labels.size }
        if (plain == "last" && labels.isNotEmpty()) return labels.lastIndex
        val asked = Apps.key(plain)
        if (asked.length < 2) return null
        labels
            .indices
            .filter { Apps.key(labels[it].lineSequence().first()) == asked }
            .singleOrNull()
            ?.let {
                return it
            }
        return labels.indices.filter { asked in Apps.key(labels[it]) }.singleOrNull()
    }
}
