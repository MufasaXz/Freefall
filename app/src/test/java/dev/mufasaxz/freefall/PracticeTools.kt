package dev.mufasaxz.freefall

/** Pages, buttons and a way back, shared by the small practice apps. */
internal abstract class SmallApp(val phone: PracticePhone, val press: Press) {
    var where = ""
    val log get() = phone.log

    protected fun page(name: String, items: List<Item>, fresh: Boolean = false, back: () -> Unit) {
        where = name
        phone.back = back
        phone.show(items, fresh)
    }

    protected fun up(back: () -> Unit): Item = Item(desc = "Navigate up", at = r(10, 70, 90, 90), tap = back)

    protected fun tabs(vararg all: Pair<String, () -> Unit>, now: String): List<Item> =
        all.mapIndexed { i, (name, go) -> Item(name, r(720 / all.size * i, 1490, 720 / all.size, 110), id = "tab_$i", selected = name == now, tap = go) }

    /** A round button that only has a description. */
    protected fun icon(desc: String, x: Int, y: Int, size: Int = 100, then: () -> Unit): Item = Item(desc = desc, at = r(x, y, size, size), press = press, tap = then)
}

/** A map with chips, floating buttons, a layers sheet, places, routes and turn by turn. */
internal class Maps(phone: PracticePhone, press: Press = Press.CLICK) : SmallApp(phone, press) {
    var layer = "Default"
    var traffic = false
    var query = ""
    val saved = mutableListOf<String>()
    /** What the page of a place says about its phone, by name. */
    var phones = mapOf<String, String>()
    /** How far the results are, when the list says so. */
    var away = emptyList<String>()
    private var list: (() -> Unit)? = null
    private val places = listOf("City Museum", "Central Park", "Lake View Cafe", "Grand Station", "Museum Road Bakery")

    private fun bottom(now: String): List<Item> = tabs("Explore" to { map() }, "Saved" to { list() }, "Contribute" to { give() }, now = now)

    /** What the real one does with a link: a search, a route or guidance. */
    fun asked(link: android.net.Uri?): Boolean {
        val said = link?.toString() ?: return false
        fun part(name: String) = android.net.Uri.decode(said.substringAfter("$name=").substringBefore('&'))
        when {
            said.startsWith("geo:") -> results(part("q").removeSuffix(" near me"))
            "/maps/search/" in said -> results(part("query").removeSuffix(" near me"))
            "/maps/dir/" in said && "dir_action=navigate" in said -> drive(part("destination"))
            said.startsWith("google.navigation:") -> drive(part("q"))
            "/maps/dir/" in said -> route(part("destination"))
            else -> return false
        }
        return true
    }

    fun map(): Unit = page("map", listOf(
        Item("Search here", r(90, 60, 440, 90), id = "search_omnibox_text_box", tap = { typing("") }),
        icon("Voice search", 540, 60, 80) { log += "WRONG voice" }, icon("Account and settings", 630, 60, 80) { account() },
        Item(at = r(0, 170, 720, 80), scroll = { false }, kids = listOf("Restaurants", "Petrol", "Groceries", "Hotels").mapIndexed { i, c -> Item(c, r(10 + 180 * i, 175, 170, 70), tap = { results(c) }) }),
        Item(desc = "Map", at = r(0, 250, 720, 1240)),
        icon("Layers", 600, 280) { layers() }, icon("Re-center map to your location", 600, 1230) { log += "centred" }, icon("Directions", 600, 1350) { route("") },
    ) + bottom("Explore")) { phone.leave() }

    fun list(): Unit = page("saved", listOf(Item("Your lists", r(20, 80, 400, 80)), Item("Favourites", r(0, 200, 720, 120), tap = { log += "favourites" }), Item("Want to go", r(0, 330, 720, 120), tap = { log += "want to go" })) + bottom("Saved")) { map() }

    fun give(): Unit = page("contribute", listOf(Item("Add place", r(20, 200, 330, 100), tap = { log += "add place" }), Item("Write review", r(370, 200, 330, 100), tap = { log += "write review" })) + bottom("Contribute")) { map() }

    fun account(): Unit = page("account", listOf(icon("Close", 10, 70, 90) { map() }, Item("Your timeline", r(0, 300, 720, 110), tap = { log += "timeline" }),
        Item("Offline maps", r(0, 420, 720, 110), tap = { offline() }), Item("Settings", r(0, 540, 720, 110), tap = { log += "settings" })), fresh = true) { map() }

    fun offline(): Unit = page("offline", listOf(up { account() }, Item("Offline maps", r(110, 70, 500, 90)), Item("Select your own map", r(0, 200, 720, 120), tap = { log += "select map" }))) { account() }

    fun layers(): Unit = page("layers", listOf(Item("Map type", r(20, 900, 300, 70)), icon("Close", 620, 890, 80) { map() }) +
        listOf("Default", "Satellite", "Terrain").mapIndexed { i, t -> Item(t, r(20 + 230 * i, 990, 210, 170), selected = t == layer, tap = { layer = t; layers() }) } +
        Item("Map details", r(20, 1180, 300, 60)) + listOf("Transit", "Traffic", "Cycling").mapIndexed { i, t -> Item(t, r(20 + 230 * i, 1250, 210, 170), selected = t == "Traffic" && traffic, tap = { if (t == "Traffic") traffic = !traffic else log += t; layers() }) }, fresh = true) { map() }

    fun typing(value: String): Unit {
        phone.enter = { if (value.isNotBlank()) results(value) }
        page("typing", listOf(up { map() }, Item(value, r(110, 60, 480, 90), id = "search_omnibox_edit_text", hint = "Search here", edit = true, focused = true, type = { typing(it) })) +
            (if (value.isEmpty()) listOf(Item("Home", r(0, 180, 720, 100), tap = { route("Home") }), Item("Work", r(0, 290, 720, 100), tap = { route("Work") }))
            else listOf(icon("Clear", 620, 60, 80) { typing("") }) + places.filter { it.contains(value, true) }.mapIndexed { i, p -> Item(at = r(0, 180 + 120 * i, 720, 115), tap = { place(p) }, kids = listOf(Item(p, r(110, 190 + 120 * i, 500, 50)), Item("$i.4 km", r(10, 240 + 120 * i, 90, 40)))) })) { map() }
    }

    fun results(q: String): Unit {
        query = q
        if (phones.isNotEmpty()) list = { results(q) }
        val found = places.filter { it.contains(q, true) }.ifEmpty { listOf("$q One", "$q Two", "$q Three") }
        page("results $q", listOf(up { map() }, Item(q, r(110, 60, 480, 90), id = "search_omnibox_text_box", tap = { typing(q) }), icon("Clear", 620, 60, 80) { map() }) +
            found.flatMapIndexed { i, p -> listOf(Item(at = r(0, 700 + 260 * i, 720, 150), tap = { place(p) }, kids = listOf(Item(p, r(20, 710 + 260 * i, 500, 60)), Item("4.$i stars" + (away.getOrNull(i)?.let { " · $it" } ?: ""), r(20, 780 + 260 * i, 200, 50)))),
                Item("Directions", r(20, 860 + 260 * i, 200, 80), tap = { route(p) }), Item("Call", r(240, 860 + 260 * i, 150, 80), tap = { log += "WRONG call" })) }) { map() }
    }

    fun place(p: String, tab: String = "Overview"): Unit = page("place $p", listOf(icon("Close", 620, 600, 80) { map() }, Item(p, r(20, 600, 500, 80)),
        Item("Directions", r(20, 720, 200, 90), press = press, tap = { route(p) }), Item("Start", r(235, 720, 140, 90), press = press, tap = { drive(p) }),
        Item(if (p in saved) "Saved" else "Save", r(390, 720, 140, 90), press = press, tap = { saved += p; place(p, tab) }), Item("Share", r(545, 720, 140, 90), tap = { log += "share $p" }),
        *listOf("Overview", "Reviews", "Photos", "About").mapIndexed { i, t -> Item(t, r(180 * i, 840, 175, 90), selected = t == tab, tap = { log += "tab $t"; place(p, t) }) }.toTypedArray(), *listOfNotNull(phones[p]?.let { Item(it, r(20, 1000, 680, 90), tap = { log += "WRONG dial" }) }).toTypedArray())) { list?.invoke() ?: map() }

    fun route(to: String, mode: String = "Driving"): Unit = page("route $to $mode", listOf(up { map() }, Item("Your location", r(110, 60, 480, 80), id = "start", tap = { log += "WRONG start point" }),
        Item(to.ifEmpty { "Choose destination" }, r(110, 150, 480, 80), id = "end", tap = { typing("") }), icon("Swap start and destination", 620, 100, 80) { log += "swapped" }) +
        listOf("Driving", "Transit", "Walking", "Cycling").mapIndexed { i, m -> Item(desc = "$m mode: ${12 + i * 9} min", at = r(180 * i, 250, 175, 90), selected = m == mode, tap = { route(to, m) }) } +
        if (to.isEmpty()) emptyList() else listOf(Item("12 min (5.2 km)", r(20, 1250, 300, 80)), Item("Start", r(20, 1380, 220, 100), press = press, tap = { drive(to) }), Item("Add stops", r(260, 1380, 220, 100), tap = { log += "stops" }))) { map() }

    fun drive(to: String): Unit = page("driving $to", listOf(Item("Head north", r(20, 80, 680, 160)), icon("Mute", 600, 400) { log += "muted" }, icon("Search along route", 600, 520) { log += "along" },
        icon("Exit navigation", 20, 1450) { map() }), fresh = true) { map() }
}

/** Alarms with switches, a timer with a number pad, a stopwatch with bare icons and world clocks. */
internal class Clock(phone: PracticePhone, press: Press = Press.CLICK) : SmallApp(phone, press) {
    val on = mutableSetOf("7:00 AM")
    var typed = ""
    var running = false
    var laps = 0
    private val alarms = listOf("6:30 AM", "7:00 AM", "9:15 PM")

    private fun bottom(now: String): List<Item> = tabs("Alarm" to { alarm() }, "World clock" to { world() }, "Timer" to { timer() }, "Stopwatch" to { watch() }, "Bedtime" to { bed() }, now = now)

    fun alarm(): Unit = page("alarm", listOf(Item("Alarm", r(20, 60, 300, 80)), icon("More options", 620, 60, 90) { log += "menu" }) +
        alarms.flatMapIndexed { i, t -> listOf(Item(t, r(20, 200 + 220 * i, 400, 100), tap = { log += "edit $t" }), Item("Every day", r(20, 310 + 220 * i, 400, 60)),
            Item(desc = "$t alarm", at = r(560, 210 + 220 * i, 130, 90), on = t in on, press = press, tap = { if (!on.remove(t)) on += t; alarm() })) } +
        icon("Add alarm", 310, 1350, 120) { picker(7, 0) } + bottom("Alarm")) { phone.leave() }

    fun picker(h: Int, m: Int): Unit = page("picker $h:$m", listOf(Item("Select time", r(60, 300, 400, 60)), Item("$h", r(100, 400, 180, 150), selected = true), Item("%02d".format(m), r(320, 400, 180, 150)),
        Item("AM", r(530, 400, 120, 70), selected = true), Item("PM", r(530, 480, 120, 70), tap = { log += "pm" }),
        Item("Cancel", r(300, 1150, 160, 90), tap = { alarm() }), Item("OK", r(500, 1150, 160, 90), press = press, tap = { log += "alarm set $h:%02d".format(m); alarm() })) +
        (1..12).map { n -> val a = (n % 12) * 30.0 * Math.PI / 180; Item("$n", r((320 + 200 * Math.sin(a)).toInt(), (820 - 200 * Math.cos(a)).toInt(), 80, 80), tap = { picker(n, m) }) }, fresh = true) { alarm() }

    fun world(): Unit = page("world", listOf(Item("Clock", r(20, 60, 300, 80)), Item("12:09 PM", r(20, 200, 500, 140)), icon("Add city", 310, 1350, 120) { cities("") }) + bottom("World clock")) { alarm() }

    fun cities(q: String): Unit {
        phone.enter = {}
        page("cities", listOf(up { world() }, Item(q, r(110, 60, 560, 90), id = "search_src_text", hint = "Search for a city", edit = true, focused = true, type = { cities(it) })) +
            listOf("London", "New York", "Tokyo", "Toronto").filter { it.contains(q, true) }.mapIndexed { i, c -> Item(c, r(0, 180 + 110 * i, 720, 105), tap = { log += "city $c"; world() }) }) { world() }
    }

    fun timer(): Unit = page("timer", listOf(Item(typed.padStart(6, '0').chunked(2).joinToString(" "), r(100, 200, 520, 120), id = "timer_setup_time")) +
        (1..9).map { n -> Item("$n", r(120 + 170 * ((n - 1) % 3), 400 + 170 * ((n - 1) / 3), 150, 150), id = "timer_setup_digit_$n", tap = { typed += "$n"; timer() }) } +
        Item("00", r(120, 910, 150, 150), tap = { typed += "00"; timer() }) + Item("0", r(290, 910, 150, 150), tap = { typed += "0"; timer() }) + icon("Backspace", 460, 910, 150) { typed = typed.dropLast(1); timer() } +
        (if (typed.isEmpty()) emptyList() else listOf(icon("Start", 300, 1200, 120) { log += "timer $typed"; count() })) + bottom("Timer")) { alarm() }

    fun count(): Unit = page("counting", listOf(Item("0:59", r(200, 500, 320, 200)), Item("+1:00", r(280, 760, 160, 80), tap = { log += "plus one" }), icon("Pause", 200, 1100, 120) { log += "paused"; count() }, icon("Delete", 400, 1100, 120) { typed = ""; timer() }) + bottom("Timer")) { alarm() }

    fun watch(): Unit = page("stopwatch", listOf(Item(if (running) "00 0$laps" else "00 00", r(200, 500, 320, 200))) +
        (if (running) listOf(icon("Pause", 300, 1200, 120) { running = false; log += "paused"; watch() }, icon("Lap", 520, 1210) { laps++; log += "lap"; watch() })
        else listOf(icon("Start", 300, 1200, 120) { running = true; log += "started"; watch() })) + icon("Reset", 100, 1210) { running = false; laps = 0; log += "reset"; watch() } + bottom("Stopwatch")) { alarm() }

    fun bed(): Unit = page("bedtime", listOf(Item("Get started", r(200, 1200, 320, 100), tap = { log += "bed started" })) + bottom("Bedtime")) { alarm() }
}

/** One round red button, a list that plays, and a name to type before saving. */
internal class Recorder(phone: PracticePhone, press: Press = Press.CLICK) : SmallApp(phone, press) {
    val kept = mutableListOf("Lecture two", "Tune idea")
    private var paused = false

    fun list(): Unit = page("list", listOf(Item("Recordings", r(20, 60, 400, 80)), Item(desc = "Search", at = r(520, 60, 90, 90), id = "action_search", tap = { search("") }), icon("Settings", 620, 60, 90) { page("settings", listOf(up { list() }, Item("Audio quality", r(0, 200, 720, 110), tap = { log += "quality" }))) { list() } }) +
        kept.mapIndexed { i, n -> Item(at = r(0, 200 + 150 * i, 720, 140), tap = { play(n) }, kids = listOf(Item(n, r(20, 210 + 150 * i, 400, 60)), Item("Today, 0:4$i", r(20, 280 + 150 * i, 300, 50)))) } +
        icon("Start recording", 280, 1380, 160) { paused = false; record() }) { phone.leave() }

    fun record(): Unit = page("recording", listOf(Item(if (paused) "Paused" else "Recording", r(200, 400, 320, 90)), icon("Delete recording", 60, 1390, 120) { log += "deleted"; list() },
        icon(if (paused) "Resume" else "Pause", 290, 1380, 140) { paused = !paused; log += if (paused) "paused" else "resumed"; record() }, Item("Save", r(520, 1400, 160, 100), press = press, tap = { name("Recording 3") })), fresh = true) { log += "WRONG left"; list() }

    fun name(n: String): Unit {
        phone.enter = {}
        page("name", listOf(Item("Save recording", r(60, 300, 500, 80)), Item(n, r(60, 420, 600, 100), id = "title", hint = "Title", edit = true, focused = true, type = { name(it) }),
            Item("Cancel", r(300, 600, 160, 90), tap = { record() }), Item("Save", r(500, 600, 160, 90), press = press, tap = { kept.add(0, n); log += "saved $n"; list() })), fresh = true) { record() }
    }

    fun play(n: String): Unit = page("play $n", listOf(up { list() }, Item(n, r(110, 70, 400, 80)), icon("Share", 520, 70, 80) { log += "share" }, icon("More options", 620, 70, 80) { log += "menu" },
        icon("Rewind 5 seconds", 120, 1380, 120) { log += "back 5" }, icon("Play", 300, 1380, 120) { log += "play $n"; play(n) }, icon("Skip 10 seconds", 480, 1380, 120) { log += "on 10" })) { list() }

    fun search(q: String): Unit {
        phone.enter = {}
        page("search $q", listOf(up { list() }, Item(q, r(110, 60, 560, 90), id = "search_src_text", hint = "Search recordings", edit = true, focused = true, type = { search(it) })) +
            kept.filter { q.isNotEmpty() && it.contains(q, true) }.mapIndexed { i, n -> Item(n, r(0, 200 + 150 * i, 720, 140), tap = { play(n) }) }) { list() }
    }
}

/** Every key is a button with one sign on it, or only a description. */
internal class Calculator(phone: PracticePhone, press: Press = Press.CLICK, val spoken: Boolean = true) : SmallApp(phone, press) {
    var sum = ""
    var result = ""

    fun pad(): Unit = page("pad", listOf(Item(sum, r(20, 200, 680, 140), id = "formula"), Item(result, r(20, 360, 680, 120), id = "result_final")) +
        listOf("AC", "()", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ".", "⌫", "=").mapIndexed { i, k ->
            val name = mapOf("AC" to "clear", "()" to "parentheses", "%" to "percent", "÷" to "divide", "×" to "multiply", "−" to "minus", "+" to "plus", "." to "point", "⌫" to "backspace", "=" to "equals")[k]
            Item(if (name == null || !spoken) k else "", r(10 + 177 * (i % 4), 560 + 200 * (i / 4), 165, 185), id = "key_$i", desc = if (spoken) name else null, press = press, tap = { key(k) })
        }) { phone.leave() }

    private fun key(k: String) {
        when (k) {
            "AC" -> { sum = ""; result = "" }
            "⌫" -> sum = sum.dropLast(1)
            "=" -> result = work()
            else -> sum += k
        }
        log += k
        pad()
    }

    private fun work(): String {
        val m = Regex("""([\d.]+)([÷×−+])([\d.]+)""").matchEntire(sum) ?: return "?"
        val (a, op, b) = m.destructured
        val x = a.toDouble(); val y = b.toDouble()
        return when (op) { "÷" -> x / y; "×" -> x * y; "−" -> x - y; else -> x + y }.toBigDecimal().stripTrailingZeros().toPlainString()
    }
}
