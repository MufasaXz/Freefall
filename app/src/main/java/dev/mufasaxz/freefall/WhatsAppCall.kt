package dev.mufasaxz.freefall

/** Exact action and one contact. Free text and screen labels cannot supply the call target. */
internal data class WhatsAppCall(
    val name: String,
    val video: Boolean,
    val end: Boolean = false,
    val pkg: String = Apps.WA,
) {
    companion object {
        private const val wa = """(?:my )?what['’]?s ?app(?: app)?"""
        private const val who = """([\p{L}\p{M}][\p{L}\p{M} .’'-]{0,48}?)"""
        private const val kind = """(?:(video|voice|audio) )?call"""
        private const val join = """(?:[, ]+(?:(?:and then|and|then) )?(?:just )?)"""
        private val single =
            Regex("""(?:start (?:a )?)?$kind (?:with |to )?$who (?:on|using|via|in) $wa""")
        private val first =
            Regex("""(?:(?:open|go to|launch|on|in|using) )?$wa$join$kind (?:with |to )?$who""")
        private val sequence =
            Regex(
                """(?:open|go to|launch) $wa$join(?:search(?: for)?|find|open|go to) (?:the chat (?:with|of) )?$who$join$kind(?: (?:him|her|them|this person))?"""
            )
        private val here =
            Regex("""(?:start (?:a )?)?$kind (?:him|her|them|this person|this contact)""")
        private val finish =
            Regex(
                """(?:hang up|(?:end|cut|disconnect) (?:the |my |this )?(?:whats ?app )?(?:video |voice |audio )?call)(?: now)?"""
            )
        private val vague =
            Regex(
                """\b(?:or|and|then|group|everyone|all|someone|anyone|not|never|don't|send|text|message|instead|again|delete|open|search)\b"""
            )

        private val appName =
            Regex(
                """(?i)\b(?:telegram|tg|instagram|ig|insta|signal|messenger|facebook messenger|viber|line|teams|microsoft teams|discord|snapchat|slack)\b"""
            )
        val supported = SocialApps.chats + setOf(Apps.INSTAGRAM)

        fun parse(raw: String): WhatsAppCall? {
            val service = appName.findAll(raw).singleOrNull()
            if (service != null && !raw.contains("whatsapp", true)) {
                val pkg = Apps.messenger(service.value)?.takeIf { it in supported } ?: return null
                return parse(raw.replaceRange(service.range, "WhatsApp"))?.copy(pkg = pkg)
            }
            val text =
                Commands.clean(raw)
                    .trimEnd('!', '.', '?')
                    .replaceFirst(
                        Regex("""^(?:please |could you |can you |would you |just )+"""),
                        "",
                    )
            if (finish.matches(text)) return WhatsAppCall("", false, true)
            here.matchEntire(text)?.let {
                return WhatsAppCall("", it.groupValues[1] == "video")
            }
            val seq = sequence.matchEntire(text)
            val row =
                (seq ?: single.matchEntire(text) ?: first.matchEntire(text))?.groupValues
                    ?: return null
            val name = row[if (seq != null) 1 else 2].trim()
            if (name.isBlank() || vague.containsMatchIn(name) || Goal.blocked(name)) return null
            return WhatsAppCall(
                name
                    .takeUnless { it in setOf("him", "her", "them", "this person", "this contact") }
                    .orEmpty(),
                row[if (seq != null) 2 else 1] == "video",
            )
        }
    }

    fun button(page: Page): Int? {
        if (end) {
            if (page.controls.any { it.search || it.composer }) return null
            return page.uniqueRow {
                it.clickable &&
                    !it.editable &&
                    it.name in setOf("end call", "hang up", "end video call", "end voice call") &&
                    (it.id in
                        setOf("end_call_button", "end_call", "voip_end_call", "hangup_button") ||
                        page.controls.any { c ->
                            c.clickable &&
                                c.name in
                                    setOf(
                                        "mute",
                                        "unmute",
                                        "speaker",
                                        "switch camera",
                                        "mute microphone",
                                    )
                        })
            }
        }
        if (
            name.isBlank() ||
                page.field(name) == null ||
                page.controls.any {
                    it.name in setOf("group info", "group call", "start group call")
                }
        )
            return null
        return page.uniqueRow {
            it.top &&
                it.clickable &&
                !it.editable &&
                (if (video)
                    it.name in
                        setOf(
                            "video call",
                            "start video call",
                            "make video call",
                            "start a video call",
                            "video chat",
                            "video call button",
                        )
                else
                    it.name in
                        setOf(
                            "voice call",
                            "audio call",
                            "start voice call",
                            "make voice call",
                            "call",
                            "start audio call",
                            "start a voice call",
                            "start call",
                        ))
        }
    }
}
