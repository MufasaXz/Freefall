package dev.mufasaxz.freefall

/** Sums and codes that are entered on keys instead of in a box, such as “25 times 4”. */
internal object KeyPad {
    private val names =
        mapOf(
            "." to "point|dot|decimal|decimal point|,",
            "+" to "plus|add|addition",
            "−" to "-|–|minus|subtract|subtraction",
            "×" to "x|*|✕|multiply|multiplied by|times|multiplication",
            "÷" to "/|divide|divided by|division",
            "%" to "percent|percentage",
            "=" to "equals|equal|equal to|is equal to",
            "AC" to "c|ce|clear|all clear|clear all|c/ac|ac/c",
            "⌫" to "del|backspace|delete|back space",
        )
    private val signs = names.flatMap { (sign, all) -> (all.split('|') + sign.lowercase()).map { it to sign } }.toMap()

    /** The sign on a key, or null for anything that is not a key. */
    fun sign(label: String): String? {
        val t = label.trim().lowercase()
        return if (t.length == 1 && t[0].isDigit()) t.map { Character.getNumericValue(it) }.joinToString("") else signs[t]
    }

    private val small = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(' ')
    private val tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(' ')
    private val said =
        listOf(
            "multiplied by|multiply by|multiply|times|into|x" to "×",
            "divided by|divide by|divide|over" to "÷",
            "percent of" to "% ×",
            "is equal to|equal to|equals|equal" to "=",
            "plus|add" to "+",
            "minus|subtract|less" to "−",
            "percent|percentage" to "%",
            "point|dot|decimal" to ".",
        )
            .map { (words, sign) -> Regex("""\b(?:$words)\b""") to " $sign " }
    private val order = Regex("""^(add|subtract|multiply|divide) (.+?) (and|to|from|by|with) (.+)$""")

    /** The keys for [text] in the order they are pressed, or null when it is not a sum or a row of digits. */
    fun parse(text: String): List<String>? {
        var t = text.trim().lowercase().replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "").replace(Regex(""",\s*|\band then\b|\bthen\b"""), " ").replace(Regex("""\s+"""), " ").trim()
        order.matchEntire(t)?.destructured?.let { (verb, a, _, b) ->
            t = when (verb) { "add" -> "$a + $b"; "subtract" -> if (" from " in t) "$b − $a" else "$a − $b"; "multiply" -> "$a × $b"; else -> "$a ÷ $b" }
        }
        for ((words, sign) in said) t = words.replace(t, sign)
        val tokens = Regex("""\d+|[^\s\d]""").let { r -> t.split(' ').filter { it.isNotEmpty() }.flatMap { w -> if (w.all(Char::isLetter)) listOf(w) else r.findAll(w).map { it.value }.toList() } }
        val out = mutableListOf<String>()
        var numbers = 0
        var ten = false
        for (w in tokens) {
            val n = small.indexOf(w)
            val d = tens.indexOf(w)
            when {
                w.all(Char::isDigit) -> { numbers++; out += w.map { "$it" }; ten = false }
                d >= 0 -> { numbers++; out += "${d + 2}"; out += "0"; ten = true }
                n in 1..9 && ten -> { out[out.lastIndex] = "$n"; ten = false }
                n >= 0 -> { numbers++; out += "$n".map { "$it" }; ten = false }
                else -> { out += sign(w)?.takeIf { it != "AC" && it != "⌫" } ?: return null; ten = false }
            }
        }
        val sum = out.any { it in setOf("+", "−", "×", "÷", "%") }
        return out.takeIf { it.size in 2..40 && numbers > 0 && (sum || numbers > 1 || it.last() == "=") }
    }
}
