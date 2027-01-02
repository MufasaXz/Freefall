package dev.mufasaxz.freefall.control.root

/** Commands that would destroy the device or its data are refused before a confirmation is ever shown. */
internal fun rootCommandProblem(command: String): String? {
    val text = command.trim()
    if (text.isEmpty()) return "The root command is empty."
    if (text.length > MAX_ROOT_COMMAND) return "The root command is too long."
    if ('\u0000' in text) return "The root command contains an invalid character."
    if (BLOCKED.any { it.containsMatchIn(text) }) {
        return "That root command can wipe or rewrite the device. Ask the user to run it themselves."
    }
    return null
}

internal const val MAX_ROOT_COMMAND = 2_000

private val BLOCKED = listOf(
    Regex("""(?i)\bmkfs(\.[a-z0-9]+)?\b"""),
    Regex("""(?i)\b(wipe|format)\s+(data|userdata|system|cache)\b"""),
    Regex("""(?i)\brecovery\s+--wipe_data\b"""),
    Regex("""(?i)\bdd\b[^\n;&|]*\bof=/dev/(block|mmcblk|sd[a-z]|nvme|dm-)"""),
    Regex("""(?i)>\s*/dev/(block|mmcblk|sd[a-z]|nvme|dm-)"""),
    Regex("""(?i)\b(sfdisk|fdisk|parted|make_f2fs|make_ext4fs)\b[^\n;&|]*/dev/"""),
    Regex("""(?i)\b(rm|rmdir)\b[^\n;&|]*\s(/|/\*|/system|/vendor|/product|/odm|/data|/sdcard|/storage/emulated)(\s|/|[;&|]|$)"""),
)
