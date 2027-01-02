package dev.mufasaxz.freefall.control.root

/**
 * Pure parsers and safety helpers for fast root phone control, ported from Eta's
 * display size, focused window, and gesture fallback contracts.
 */
object RootShellParsers {
    private val overrideSizeRegex = Regex("""Override size:\s*(\d+)x(\d+)""")
    private val physicalSizeRegex = Regex("""Physical size:\s*(\d+)x(\d+)""")
    private val focusRegex = Regex("""(?:mCurrentFocus|mFocusedApp)=.*?\s([A-Za-z0-9._]+)/([A-Za-z0-9._$]+)""")

    /** Parses `wm size` output, preferring Override size over Physical size. */
    fun parseWmSize(output: String): Pair<Int, Int>? {
        val match = overrideSizeRegex.find(output) ?: physicalSizeRegex.find(output) ?: return null
        val w = match.groupValues[1].toIntOrNull() ?: return null
        val h = match.groupValues[2].toIntOrNull() ?: return null
        if (w <= 0 || h <= 0) return null
        return w to h
    }

    /** Parses `dumpsys window windows` or `dumpsys window displays` for package/component. */
    fun parseFocusedComponent(output: String): Pair<String, String>? {
        val match = focusRegex.find(output) ?: return null
        val pkg = match.groupValues[1].trim()
        val comp = match.groupValues[2].trim()
        if (pkg.isEmpty() || comp.isEmpty()) return null
        return pkg to comp
    }

    /** Formats a literal string for Android's `input text` via sh single-quoting and `%s` spaces. */
    fun escapeInputText(text: String): String {
        if (text.isEmpty()) return "''"
        val prepared = text
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(" ", "%s")
        val sb = StringBuilder(prepared.length + 2)
        sb.append('\'')
        for (ch in prepared) {
            if (ch == '\'') sb.append("'\\''") else sb.append(ch)
        }
        sb.append('\'')
        return sb.toString()
    }

    /**
     * Only replay a gesture via root when accessibility could not dispatch it to the system.
     * Mirrors Eta's GestureFallbackPolicy.
     */
    fun mayFallbackToRoot(errorCode: String): Boolean =
        errorCode == "GESTURE_NOT_DISPATCHED" || errorCode == "GLOBAL_ACTION_FAILED"

    /** Maps Android global action IDs to `input keyevent` codes for fast root fallback. */
    fun keyEventForGlobalAction(globalAction: Int): Int? = when (globalAction) {
        android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK -> 4 // KEYCODE_BACK
        android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME -> 3 // KEYCODE_HOME
        android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS -> 187 // KEYCODE_APP_SWITCH
        android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG -> 26 // KEYCODE_POWER
        else -> null
    }
}
