package dev.mufasaxz.freefall

import java.util.Locale
import java.util.TimeZone

internal object Regions {
    val codes by lazy { Locale.getISOCountries().sortedBy(::name) }

    fun name(code: String) = Locale("", code).getDisplayCountry(Locale.ENGLISH)

    /** Two regional indicator letters, which Android draws as the flag. */
    fun flag(code: String) = code.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")

    fun suggested(
        locale: Locale = Locale.getDefault(),
        zone: String = TimeZone.getDefault().id,
    ): String =
        when {
            zone in setOf("Asia/Kolkata", "Asia/Calcutta") -> "IN"
            locale.country in codes -> locale.country
            else -> "US"
        }

    fun selected(sky: Sky) =
        sky.prefs.getString("country", null)?.takeIf { it in codes } ?: suggested()
}
