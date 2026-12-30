package dev.mufasaxz.freefall

/**
 * Everyday requests for apps that have no path of their own: “message Mira on Sparkgram saying hi”,
 * “buy a blue mug from Kettle Mart”, “open Kettle Mart cart”. They become the same steps a person
 * would say one by one. The app has to be installed, or the words mean something else.
 */
internal object Errand {
    private const val on = """(?:on|in|via|using|from|at)"""
    private val told =
        Regex("""(?i)^(?:please )?(?:message|dm|text|msg|tell|ask|ping) (.{1,60}?) (?:on|in|via|using) (?:the )?(.{2,42}?)(?: app)?(?:[,:]| saying| that says| with the message)[,:]? (.{1,400})$""")
    private val sent = Regex("""(?i)^(?:please )?(?:send|say)(?: (?:a |the )?(?:message|dm|text)(?: saying)?)? (.{1,400}) to (.{1,60}?) (?:on|in|via|using) (?:the )?(.{2,42}?)(?: app)?$""")
    private val short = Regex("""(?i)^(?:please )?(?:message|dm|text|msg|tell|ask|ping) (.{1,460}) (?:on|in|via|using) (?:the )?(.{2,42}?)(?: app)?$""")
    private val page = Regex("""(?i)^(?:please )?(?:open|show|visit|go to)(?: me)? (.{2,60}?)(?:['’]s)? (?:profile|account|page) (?:on|in) (?:the )?(.{2,42}?)(?: app)?$""")
    private val leave = Regex("""(?i)^(?:please )?unfollow (.{1,60}?) (?:on|in) (?:the )?(.{2,42}?)(?: app)?$""")
    private val within = Regex("""(?i)^search (?:in |on )?(.{2,42}?) for (.{1,120})$""")
    private val place = Regex("""(?i)^(?:go to|take me to) (?:the |my )?(.{2,40}?) $on (?:the )?(.{2,42}?)(?: app)?$""")
    private val things = Regex("""(?i)\b(?:photos?|pictures?|images?|videos?|files?|documents?|pdfs?|location|money|payment|rupees|dollars|voice note|screenshot|song|link)\b""")

    private val turned = Regex("""(?i)^(?:please )?(?:turn|switch) (on|off) (?:the |my )?(.{2,60}?) (?:in|on) (?:the )?(.{2,42}?)(?: app)?$""")
    private val inside = Regex("""(?i)^(?:please )?((?:calculate|compute|work out|solve|start|stop|pause|resume|reset|play|press|click|tap) .{1,120}?) (?:in|on|with|using) (?:the )?(.{2,42}?)(?: app)?$""")
    private val watch = Regex("""(?i)^(?:please )?(start|stop|pause|resume|reset|open)(?: (?:the|a|my))? stop ?watch(?: (?:karo|kar do))?$|^stop ?watch (start|stop|pause|reset) (?:karo|kar do|kardo)$""")
    private val voice = Regex("""(?i)^(?:please )?(?:(?:start )?record(?:ing)?(?: (?:my|a|an|the|some))? (?:voice|audio|sound|voice note|lecture|voice memo)|start (?:a |the )?(?:voice|audio|sound) record(?:ing|er)|(?:voice|audio) record(?:ing)? (?:karo|kar do|start karo|shuru karo))$""")

    /** Things everybody has an app for, asked for without naming it. */
    fun tool(raw: String, recording: Boolean, app: (String) -> Boolean): ClickTask? {
        val text = raw.trim().trimEnd('.', '!', '?')
        watch.matchEntire(text)?.groupValues?.let { g ->
            val clock = listOf("Clock", "Alarm Clock", "Alarm").firstOrNull(app) ?: return null
            val verb = (g[1] + g[2]).lowercase()
            return ClickTask(listOf(ClickTask.Launch(clock), if (verb == "open") ClickTask.Click("Stopwatch") else ClickTask.Do(verb, "Stopwatch")))
        }
        if (recording && Regex("(?i)^(?:stop|finish|end)(?: the)? recording$").matches(text)) return ClickTask(listOf(ClickTask.Do("stop", "recording")))
        if (voice.matches(text)) {
            val recorder = listOf("Recorder", "Voice Recorder", "Sound Recorder", "Voice Memos", "Voice Recording").firstOrNull(app) ?: return null
            return ClickTask(listOf(ClickTask.Launch(recorder), ClickTask.Do("record", "")))
        }
        return null
    }

    /** Does this open an installed app and go on inside it? */
    fun opens(raw: String, app: (String) -> Boolean): Boolean =
        Regex("""(?i)^(?:please )?open (.{2,40}?)(?: app)?(?:,| and| then) .+""").matchEntire(raw.trim())?.let { app(it.groupValues[1]) } == true

    fun parse(raw: String, app: (String) -> Boolean): ClickTask? {
        val text = raw.trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
        if (text.length !in 6..500) return null
        fun message(name: String, words: String, where: String): ClickTask? {
            val who = name.trim().removePrefix("@")
            val body = words.trim().trim('"', '“', '”')
            if (Names.nobody(who)) return null
            // A file, money or a link needs its own careful path.
            if (!app(where) || who.isEmpty() || body.isEmpty() || !ChatIntent.safe(body) || body.length < 60 && things.containsMatchIn(body)) return null
            return ClickTask(
                listOf(ClickTask.Launch(where), ClickTask.Search(who), ClickTask.Visit(who), ClickTask.Message, ClickTask.Write(body), ClickTask.Send)
            )
        }
        told.matchEntire(text)?.destructured?.let { (who, where, words) -> message(who, words, where)?.let { return it } }
        sent.matchEntire(text)?.destructured?.let { (words, who, where) -> message(who, words, where)?.let { return it } }
        short.matchEntire(text)?.destructured?.let { (all, where) ->
            Names.andWords(all)?.let { (who, words) -> message(who, words, where)?.let { return it } }
        }
        page.matchEntire(text)?.destructured?.let { (who, where) ->
            if (app(where)) return ClickTask(listOf(ClickTask.Launch(where), ClickTask.Search(who.removePrefix("@")), ClickTask.Visit(who.removePrefix("@"))))
        }
        within.matchEntire(text)?.destructured?.let { (where, what) ->
            if (app(where)) return ClickTask(listOf(ClickTask.Launch(where), ClickTask.Search(what)))
        }
        leave.matchEntire(text)?.destructured?.let { (who, where) ->
            if (app(where)) return ClickTask(listOf(ClickTask.Launch(where), ClickTask.Search(who.removePrefix("@")), ClickTask.Unfollow(who.removePrefix("@"))))
        }
        place.matchEntire(text)?.destructured?.let { (what, where) ->
            if (app(where)) return ClickTask(listOf(ClickTask.Launch(where), ClickTask.Click(what)))
        }
        turned.matchEntire(text)?.groupValues?.let { g ->
            if (app(g[3])) return ClickTask(listOf(ClickTask.Launch(g[3]), ClickTask.Switch(g[2], g[1].equals("on", true))))
        }
        inside.matchEntire(text)?.destructured?.let { (what, where) ->
            if (app(where)) ClickTask.everyday("open $where then $what")?.let { return it }
        }
        ClickTask.everyday(text)?.let { task -> if (app((task.steps.first() as ClickTask.Launch).app)) return task }
        // “Kettle Mart search blue mug”, with or without “open” in front.
        val words = text.replaceFirst(Regex("""(?i)^open """), "").split(' ')
        val at = words.indexOfFirst { it.equals("search", true) }
        // “Open X and search Y” already has a quicker way.
        if (at in 1..5 && words.size > at + 1 && !Regex("(?i)and|then|aur|,").containsMatchIn(words[at - 1])) {
            val name = words.take(at).joinToString(" ").replace(Regex("""(?i),? (?:and|then|app)$"""), "")
            val what = words.drop(at + 1).joinToString(" ").replaceFirst(Regex("""(?i)^for """), "")
            if (what.isNotEmpty() && !what.contains(Regex("""(?i)\b(?:and|then) \w+""")) && app(name))
                return ClickTask(listOf(ClickTask.Launch(name), ClickTask.Search(what)))
        }
        return null
    }

    /** “Kettle Mart cart” is a place inside Kettle Mart when no app has the whole name. */
    fun section(name: String, app: (String) -> Boolean): ClickTask? {
        val words = name.trim().split(' ').filter { it.isNotEmpty() }
        if (words.size !in 2..8 || app(name)) return null
        for (n in words.size - 1 downTo 1) {
            val where = words.take(n).joinToString(" ")
            if (!app(where)) continue
            val rest = words.drop(n).joinToString(" ").replaceFirst(Regex("""(?i)^(?:app )?(?:and then |then |and |ka |ki |ke )?"""), "")
            if (rest.isEmpty()) return null
            return ClickTask.parse("open $where and $rest") ?: if (rest.split(' ').size > 4) null else ClickTask(listOf(ClickTask.Launch(where), ClickTask.Click(rest)))
        }
        return null
    }
}
