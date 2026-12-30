package dev.mufasaxz.freefall.control

// Adapted from the MIT licensed desktop project listed in controller/LICENSE.

private const val EDGE = """(?<![\p{L}\p{M}\p{N}])"""
private const val END = """(?![\p{L}\p{M}\p{N}])"""
private fun words(any: String) = Regex("(?i)$EDGE(?:$any)$END")

private val turnsOn = words("""(?:turn|switch|toggle)(?: \S+){0,4} on|(?:turn|switch|toggle) on|enable|activate|(?:on|chalu|chaalu) (?:kar\p{L}*|kr\p{L}*)|(?:चालू|ऑन|शुरू) (?:कर[\p{L}\p{M}]*)""")
private val turnsOff = words("""(?:turn|switch|toggle)(?: \S+){0,4} off|(?:turn|switch|toggle) off|disable|deactivate|uncheck|(?:off|band|bandh) (?:kar\p{L}*|kr\p{L}*)|(?:बंद|ऑफ़?) (?:कर[\p{L}\p{M}]*)""")
private val pauses = words("""pause""")
private val plays = words("""(?:play|resume)(?! ?(?:store|list|ground|books|games))""")
private val shop = words("""google play""")
private val pressed = words("""(?:press|click|hit|tap)(?: the| on)* (?:play|pause)""")
private val player = Regex("""(?i)(play|pause)(?: (?:video|song|track|music|audio|episode))?""")
private val part = Regex("""[\p{L}\p{M}\p{N}]{2,}""")
private val empty = setOf("the", "and", "for", "with", "when", "show", "use", "turn", "switch", "on", "off", "to", "my")

private fun parts(text: String) = part.findAll(text.replace("-", "").lowercase()).map { it.value }.toSet() - empty

/** Why this screen shows that [goal] is not met yet, or null. It can only delay a finished answer, never cause one. */
internal fun AgentScreen.against(goal: String): String? {
    val on = turnsOn.containsMatchIn(goal)
    if (on != turnsOff.containsMatchIn(goal)) {
        val asked = parts(goal)
        val named = items.filter { it.target.checked != null }.mapNotNull { row ->
            val name = parts(row.label)
            val shared = (name intersect asked).size
            // A short name must be said in full. A longer one needs most of its words.
            if (shared == 0 || shared * 2 <= name.size || shared < 2 && name.size > 1) null else shared to row
        }
        val best = named.maxOfOrNull { it.first }
        val row = named.filter { it.first == best }.map { it.second }.singleOrNull()
        if (row != null && row.target.checked != on) {
            return "${row.label} is still ${if (on) "off" else "on"}. The goal turns it ${if (on) "on" else "off"}."
        }
    }
    if (pressed.containsMatchIn(goal)) return null
    val pause = pauses.containsMatchIn(goal)
    val play = plays.containsMatchIn(shop.replace(goal, " "))
    if (pause == play) return null
    val buttons = items.filter { it.target.clickable && it.target.available }
        .mapNotNull { player.matchEntire(it.label.trim())?.groupValues?.get(1)?.lowercase() }.toSet()
    return when {
        pause && "pause" in buttons -> "The player still offers Pause, so it is playing."
        play && buttons == setOf("play") -> "The player still offers Play, so nothing is playing yet."
        else -> null
    }
}
