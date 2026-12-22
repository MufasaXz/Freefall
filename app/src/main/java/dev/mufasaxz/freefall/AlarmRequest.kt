package dev.mufasaxz.freefall

import android.content.Intent
import android.provider.AlarmClock
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Calendar

/** AlarmClock can schedule the next occurrence or repeat on weekdays, but has no date extra. */
internal data class AlarmRequest(
    val time: LocalTime?,
    val days: List<Int> = emptyList(),
    val date: String = "",
    val label: String = "",
) : DeviceControls.Action {
    fun problem(now: LocalDateTime = LocalDateTime.now()): String? {
        if (time == null) return "What time? Try “Set an alarm for 7:30 AM” or use a 24-hour time."
        if (
            date.isNotEmpty() &&
                ((date == "today") != time.isAfter(now.toLocalTime()) || days.isNotEmpty())
        )
            return "Clock can only set the next occurrence of this time. Choose the date in Clock."
        return null
    }

    fun display() = requireNotNull(time).toString()

    fun intent(): Intent {
        val selected = requireNotNull(time)
        return Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, selected.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, selected.minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .apply {
                if (days.isNotEmpty())
                    putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, ArrayList(days))
                if (label.isNotEmpty()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
    }

    companion object {
        private const val alarm = "(?:alarm|alram|alaram|alam|alar[mn]s?)"
        private val english =
            Regex(
                """(?:(?:(?:set|create|add|put)(?: me)? (?:an? |my |the )?)?$alarm(?: clock)?|wake me(?: up)?)(?: (.*))?"""
            )
        private val hindi =
            Regex(
                """(?:kal )?(?:(?:subah|shaam|raat) )?.{1,22} baje(?: ka)? $alarm (?:laga do|lagao|set karo)"""
            )
        private val repeat =
            Regex(
                """\b(every day|daily|every morning|(?:on |every )?weekdays?|(?:on |every )?weekends?|every (?:monday|tuesday|wednesday|thursday|friday|saturday|sunday))\b"""
            )
        private val periods =
            Regex(
                """\b(am|pm|(?:in the )?(?:morning|afternoon|evening)|at night|subah|shaam|raat)\b"""
            )
        private val numerals = Regex("""(\d{1,2})(?:[:. ](\d{2}))?""")
        private val dates = Regex("""\b(today|tomorrow|kal)\b""")

        fun parse(text: String): AlarmRequest? {
            if (text.length > 152) return null
            val raw = Commands.clean(text).removeSuffix(" please")
            var value =
                english.matchEntire(raw)?.groupValues?.get(1)
                    ?: if (hindi.matches(raw)) raw.substringBefore(" baje") else return null
            val named = Regex(""" (?:called|named|labelled|labeled) (.{1,42})$""").find(value)
            val label =
                named
                    ?.let { text.trim().removeSuffix(" please").takeLast(it.groupValues[1].length) }
                    .orEmpty()
            if (named != null) value = value.dropLast(named.value.length)
            val recurring = repeat.find(value)?.value.orEmpty()
            val days =
                when {
                    recurring.isEmpty() -> emptyList()
                    recurring.contains("weekday") -> (Calendar.MONDAY..Calendar.FRIDAY).toList()
                    recurring.contains("weekend") -> listOf(Calendar.SATURDAY, Calendar.SUNDAY)
                    recurring in setOf("daily", "every morning", "every day") ->
                        (Calendar.SUNDAY..Calendar.SATURDAY).toList()
                    else ->
                        listOf(
                            "sunday monday tuesday wednesday thursday friday saturday"
                                .split(" ")
                                .indexOf(recurring.removePrefix("every ")) + 1
                        )
                }
            val date = dates.find(value)?.value.orEmpty().replace("kal", "tomorrow")
            value =
                Commands.clean(
                    value
                        .replaceFirst(repeat, if (recurring == "every morning") "morning" else "")
                        .replaceFirst(dates, "")
                        .replace(Regex("""\b(?:at(?! night)|for|o['’]?clock|baje)\b"""), " ")
                        .replace(Regex("""([ap])\.? ?m\.?(?= |$)"""), " $1m")
                        .replace(Regex("""(\d)([ap]m)\b"""), "$1 $2")
                )
            val marker = periods.find(value)?.value
            val time = Commands.clean(value.replaceFirst(periods, ""))
            val parsed =
                when (time) {
                    "noon",
                    "midday" -> LocalTime.NOON.takeIf { marker == null }
                    "midnight" -> LocalTime.MIDNIGHT.takeIf { marker == null }
                    else -> clock(time, marker)
                }
            return AlarmRequest(parsed, days, date, label)
        }

        private fun clock(input: String, marker: String?): LocalTime? {
            val digits = numerals.matchEntire(input)?.groupValues
            val (h, m) =
                if (digits != null) {
                    digits[1].toInt() to digits[2].ifEmpty { "0" }.toInt()
                } else {
                    val words = input.split(' ', limit = 2)
                    val hour = DeviceControls.number(words.first()) ?: return null
                    val minute =
                        words.getOrNull(1)?.removePrefix("oh ")?.removePrefix("zero ") ?: "zero"
                    hour to (DeviceControls.number(minute) ?: return null)
                }
            if (h !in 0..23 || m !in 0..59) return null
            val hour =
                when {
                    marker == null && h in 1..12 && !input.startsWith("0") -> return null
                    marker == null -> h
                    h !in 1..12 -> return null
                    marker in setOf("am", "subah", "morning", "in the morning") -> h % 12
                    else -> h % 12 + 12
                }
            return LocalTime.of(hour, m)
        }
    }
}
