package dev.mufasaxz.freefall.control.root

import java.util.UUID

/**
 * Confirms UID 0 before a fixed command runs and writes a one-time marker, so a denied su
 * prompt is told apart from a command that really exited non-zero.
 */
internal class RootCommandEnvelope(command: String, token: String = UUID.randomUUID().toString()) {
    private val marker = "FREEFALL_ROOT_GRANTED_$token\n"
    val markerBytes: Int get() = marker.length
    val script: String = "[ \"\$(id -u)\" = 0 ] || exit 77; " +
        "printf '%s\\n' ${quote(marker.trimEnd())} >&2; " +
        "exec /system/bin/sh -c ${quote(command)}"

    fun inspect(stderr: String): Output {
        val index = stderr.indexOf(marker)
        return if (index < 0) Output(granted = false, stderr = stderr) else {
            Output(granted = true, stderr = stderr.removeRange(index, index + marker.length))
        }
    }

    data class Output(val granted: Boolean, val stderr: String) {
        fun denied(completed: Boolean): Boolean = completed && !granted
    }

    private fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
