package dev.mufasaxz.freefall

/** Short orders that need no thinking. The whole sentence has to be one of them, so names and messages are safe. */
internal object QuickWords {
    enum class Kind { WAIT, QUIET, CLOSE, CLOSE_ALL, STATUS }

    private val all =
        mapOf(
            Kind.WAIT to "wait|wait a minute|wait a second|wait a moment|hold on|hang on|one second|one minute|just a second|just a minute|ruko|ruk jao|ek minute|ek second|rukna|thoda ruko|रुको|रुक जाओ|एक मिनट|एक सेकंड|थोड़ा रुको",
            Kind.QUIET to "be quiet|quiet|shut up|stop talking|don't talk|dont talk|shush|silence please|chup|chup raho|chup ho jao|chup karo|bolna band karo|चुप|चुप रहो|चुप हो जाओ|बोलना बंद करो",
            Kind.CLOSE to "close this app|close the app|close app|close this|exit this app|exit the app|exit app|quit this app|quit the app|app band karo|app band kar do|ye app band karo|yeh app band karo|is app ko band karo|ऐप बंद करो|ये ऐप बंद करो|यह ऐप बंद करो|इस ऐप को बंद करो",
            Kind.CLOSE_ALL to "close all apps|close all the apps|close all my apps|close every app|close everything|clear recent apps|clear all recent apps|close recent apps|sab app band karo|sabhi app band karo|saare app band karo|saare apps band karo|sab apps band kar do|सब ऐप बंद करो|सभी ऐप बंद करो|सारे ऐप बंद करो|सारे ऐप्स बंद करो",
            Kind.STATUS to "what are you doing|what are you doing now|what are you doing right now|what are you working on|are you done|are you still working|kya kar rahe ho|kya kar rahi ho|abhi kya kar rahe ho|ho gaya kya|क्या कर रहे हो|क्या कर रही हो|हो गया क्या",
        ).flatMap { (kind, words) -> words.split('|').map { it to kind } }.toMap()

    private val polite = Regex("""^(?:(?:ok|okay|hey|please|now|just|blu|blue),? )+|,? (?:please|now|blu|blue|for me|yaar|bhai|na|zara)$""")

    fun of(text: String): Kind? {
        val said = Commands.clean(text).replace('’', '\'').trimEnd('.', '!', '?', ',', '।', ' ')
        return all[said] ?: all[said.replace(polite, "").trim()]
    }

    /** What phones call the button that empties the list of recent apps. */
    private val clears =
        setOf("clear all", "close all", "dismiss all", "clear", "clear all apps", "close all apps", "clean up", "सभी हटाएं", "सभी हटाएँ", "सभी साफ़ करें", "सभी साफ करें", "सभी बंद करें", "सब साफ़ करें", "borrar todo", "cerrar todo", "limpar tudo", "fechar tudo", "alle schließen", "tout effacer", "tout fermer", "hapus semua", "tümünü kapat")

    fun clears(label: String) = Commands.clean(label) in clears
}
