package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

/** A route in Google Maps. “Start navigation” begins guidance; “directions” only shows the route. */
internal data class Directions(val place: String, val start: Boolean, val mode: Mode = Mode.DRIVE) {
    enum class Mode(val code: String, val travel: String, val how: String) {
        DRIVE("d", "driving", "by car"),
        MOTORBIKE("l", "two-wheeler", "by motorbike"),
        BICYCLE("b", "bicycling", "by bicycle"),
        WALK("w", "walking", "on foot"),
        TRANSIT("", "transit", "by public transport"),
    }

    fun uri(): Uri =
        if (start && mode != Mode.TRANSIT)
            Uri.parse("google.navigation:q=" + Uri.encode(place) + "&mode=" + mode.code)
        else
            Uri.parse(
                "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(place) + "&travelmode=" + mode.travel
            )

    fun intent(): Intent = Intent(Intent.ACTION_VIEW, uri())

    companion object {
        const val MAPS = "com.google.android.apps.maps"
        private val request =
            Regex(
                "(?i)^(?:(?:open |in |on )?(?:google )?maps(?: and| then|,)* )?(?:" +
                    "((?:start |begin )(?:the )?(?:navigation|navigating|directions|driving)|navigate me|drive me) to|" +
                    "(?:(?:show|give|get)(?: me)? )?(?:the )?(?:directions|route|way) to) (.{2,120}?)" +
                    "(?: (?:by|on) (car|bike|motorbike|motorcycle|scooter|bicycle|cycle|foot|train|bus|metro)| (walking))?" +
                    "(?: (?:on|in|with|using) (?:google )?maps)?$"
            )
        private val inMaps =
            Regex("(?i)^(?:navigate|take me|go) to (.{2,120}?) (?:on|in|with|using) (?:google )?maps$")
        private val more = Regex("(?i)(?:,| and| then) (?:then )?(?:open|send|play|tell|share|text|call|message|search)\\b")

        fun parse(raw: String): Directions? {
            val text = raw.trim().trimEnd('.', '!', '?')
            if (more.containsMatchIn(text)) return null
            inMaps.matchEntire(text)?.let { return Directions(it.groupValues[1], true) }
            val m = request.matchEntire(text)?.groupValues ?: return null
            val mode =
                when (m[3].lowercase().ifEmpty { m[4].lowercase() }) {
                    "bike", "motorbike", "motorcycle", "scooter" -> Mode.MOTORBIKE
                    "bicycle", "cycle" -> Mode.BICYCLE
                    "foot", "walking" -> Mode.WALK
                    "train", "bus", "metro" -> Mode.TRANSIT
                    else -> Mode.DRIVE
                }
            return Directions(m[2].removePrefix("the ").trim(), m[1].isNotEmpty(), mode)
        }
    }
}
