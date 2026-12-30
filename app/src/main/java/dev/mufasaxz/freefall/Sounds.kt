package dev.mufasaxz.freefall

import java.text.Normalizer

/**
 * How a name sounds, written as its consonants. “व्हाट्सएप” and “WhatsApp” both give “vtsp”, so an app is
 * found when speech recognition writes its name in Hindi letters or splits it, as in “spotty fi”.
 */
internal object Sounds {
    private val hindi =
        "कk खk गg घg ङn चc छc जj झj ञn टt ठt डd ढd णn तt थt दd धd नn पp फf बb भb मm यy रr लl ळl वv शs षs सs हh"
            .split(' ').associate { it[0] to it[1] }
    private const val VIRAMA = '\u094D'
    private val nasal = setOf('\u0901', '\u0902')

    fun key(name: String): String {
        val text = Normalizer.normalize(name, Normalizer.Form.NFKD).lowercase()
        val raw = if (Devanagari.has(text)) devanagari(text) else latin(text.filter { it in 'a'..'z' })
        val out = StringBuilder()
        for (c in raw) if (out.isEmpty() || out.last() != c) out.append(c)
        return out.toString()
    }

    private fun devanagari(text: String): String {
        val out = StringBuilder()
        for ((i, c) in text.withIndex()) {
            val joined = i > 0 && text[i - 1] == VIRAMA
            when {
                c in nasal -> out.append('n')
                c in 'ऄ'..'औ' -> if (out.isEmpty()) out.append('a')
                // The y in “ट्यू” and the h in “व्हा” are not heard as sounds of their own.
                joined && c == 'य' || out.isNotEmpty() && c == 'ह' -> Unit
                else -> hindi[c]?.let(out::append)
            }
        }
        return out.toString()
    }

    private fun latin(text: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val next = text.getOrNull(i + 1)
            var used = 1
            when (c) {
                'a', 'e', 'i', 'o', 'u' -> if (i == 0) out.append('a')
                'y' -> if (i == 0) out.append('y')
                'h' -> if (i == 0) out.append('h')
                'c' ->
                    when (next) {
                        'h' -> { out.append(if (text.getOrNull(i + 2) in setOf('r', 'l')) 'k' else 'c'); used = 2 }
                        'e', 'i', 'y' -> out.append('s')
                        else -> out.append('k')
                    }
                'p' -> if (next == 'h') { out.append('f'); used = 2 } else out.append('p')
                // “Gmail” is said with the name of the letter.
                'g' -> out.append(if (i == 0 && next == 'm') 'j' else 'g')
                'q' -> out.append('k')
                'w' -> out.append('v')
                'x' -> out.append("ks")
                'z' -> out.append('j')
                else -> out.append(c)
            }
            i += used
        }
        return out.toString()
    }
}
