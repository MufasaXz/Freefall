package dev.mufasaxz.freefall

/** Reads “the second one” or part of a row's own label as a pick from a short list. */
internal object Choice {
    private val order =
        listOf(
            setOf("1", "1st", "first", "one", "pehla", "pehle", "pehli", "ek", "पहला", "पहले", "पहली", "एक"),
            setOf("2", "2nd", "second", "two", "dusra", "doosra", "dusre", "doosre", "dusri", "doosri", "do", "दूसरा", "दूसरे", "दूसरी", "दो"),
            setOf("3", "3rd", "third", "three", "teesra", "tisra", "teesre", "teesri", "tisre", "teen", "तीसरा", "तीसरे", "तीसरी", "तीन"),
            setOf("4", "4th", "fourth", "four", "chautha", "chauthe", "char", "चौथा", "चौथे", "चार"),
            setOf("5", "5th", "fifth", "five"),
            setOf("6", "6th", "sixth", "six"),
        )

    private val filler = Regex("(?: (?:wala|wale|wali|waala|waale|ko|hi|please|वाला|वाले|वाली|को|ही))+$")

    private val yes =
        "yes|yeah|yep|yup|sure|ok|okay|right|correct|that's right|that one|yes please|haan|han|haan ji|ji|ji haan|sahi hai|wahi|हाँ|हां|जी|जी हाँ|जी हां|सही है|वही|sí|si|claro|sim|oui|ja|evet|ya|iya|نعم|ایوا|是|对|はい|네"
            .split('|').toSet()

    const val AGAIN = "Say first, second or third."

    /** Up to four names are read out. More than that is easier to read than to hear. */
    fun question(names: List<String>): String {
        val short = names.map { it.trim() }.filter { it.isNotEmpty() }
        if (short.size == 1) return "Did you mean ${short.first()}?"
        if (short.size !in 2..4) return "I found more than one. Which one do you mean?"
        return "I found " + short.dropLast(1).joinToString() + " and " + short.last() + ". Which one do you mean?"
    }

    /** An answer that still fits several of them. */
    fun unclear(words: String, labels: List<String>): Boolean {
        val asked = Apps.key(Commands.clean(words).trimEnd('.', '!', '?', '।').replace(filler, ""))
        return asked.length >= 2 &&
            labels.count { asked in Apps.key(it) || Apps.similarity(asked, it) >= 80 || words.trim().count { c -> c == ' ' } <= 2 && Sounds.shared(words, it) > 0 } > 1
    }

    fun spoken(words: String, labels: List<String>): Int? {
        val text = Commands.clean(words).trimEnd('.', '!', '?', '।')
        if (text in setOf("cancel", "stop", "none", "no", "nope", "no thanks", "none of these", "nahi", "nahin", "नहीं", "नही", "koi nahi", "rehne do", "रहने दो", "कोई नहीं")) return -1
        if (labels.size == 1 && text.substringBefore(',').trim() in yes) return 0
        val plain =
            text
                .replaceFirst(Regex("^(?:open|choose|select|pick|send|share|play|number|the) (?:number |the )?"), "")
                .replace(filler, "")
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
        labels.indices.filter { asked in Apps.key(labels[it]) }.let { if (it.isNotEmpty()) return it.singleOrNull() }
        // “Send it to Lena Moss”: the longest name in the sentence is the one that was said.
        if (plain.count { it == ' ' } <= 6)
            labels.indices
                .filter { Apps.key(labels[it].lineSequence().first()).let { name -> name.length >= 3 && name in asked } }
                .let { said -> said.filter { i -> said.all { labels[it].length <= labels[i].length } } }
                .singleOrNull()
                ?.let { return it }
        // Speech recognition spells names its own way, so a single close one counts as well.
        labels.indices.filter { Apps.similarity(asked, labels[it]) >= 80 }.singleOrNull()?.let { return it }
        // An answer in Hindi letters for a name saved in English ones. The most words heard wins.
        if (plain.count { it == ' ' } > 6) return null
        val heard = labels.map { Sounds.shared(plain, it.lineSequence().first()) }
        val most = heard.maxOrNull()?.takeIf { it > 0 } ?: return null
        return heard.indices.filter { heard[it] == most }.singleOrNull()
    }
}
