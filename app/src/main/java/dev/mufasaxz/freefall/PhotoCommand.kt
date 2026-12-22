package dev.mufasaxz.freefall

internal object PhotoCommand {
    const val FACTOR = """([1-9]|10|one|two|three|four|five) *(?:x|×|times)"""
    const val ZOOM =
        """(?:zoom|zomm|zoon)(?: in)?(?: it| the photo| the picture)?(?: to| at)? $FACTOR"""
    private val scale = Regex("(?i)$ZOOM")
    private val view =
        Regex(
            """(?i)(?:open|show|view) (?:me )?(?:(?:the|my|that|this) )?(?:(?:last|latest|recent|captured) )?(?:picture|photo|image|pic)(?:,? (?:and then|and|then) ($ZOOM))?"""
        )

    fun zoom(text: String): Int? {
        val number = scale.matchEntire(text)?.groupValues?.get(1)?.lowercase() ?: return null
        return DeviceControls.number(number)
    }

    fun open(text: String): Int? {
        val parts = view.matchEntire(text) ?: return null
        return zoom(parts.groupValues[1]) ?: 1
    }
}
