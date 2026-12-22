package dev.mufasaxz.freefall

/** An explicit follow-up is required before navigating away from Google results. */
internal data class GoogleRoute(val query: String, val title: String?, val position: Int = 1) {
    companion object {
        fun parse(raw: String): GoogleRoute? {
            val m =
                Regex(
                        """(?i)^(?:(?:open )?google(?: app)?,?(?: (?:and then|and|then))? (?:search(?: for)?|find|look up)|search(?: for)?(?: on google for)?) (.{1,210}?),? (?:and then|and|then) (?:open|tap|click(?: on)?|go to) (?:the )?(.{1,90})$"""
                    )
                    .matchEntire(raw) ?: return null
            val query = m.groupValues[1].replace(Regex("(?i) (?:on|in) google$"), "").trim()
            val name = m.groupValues[2].trim()
            if (
                query.isBlank() ||
                    Regex("""(?i)\b(?:then|send|pay|buy|install|download|delete|confirm)\b""")
                        .containsMatchIn(name)
            )
                return null
            val rank = RowRequest.parse("open $name")?.position
            if (rank == null && !raw.contains("google", true)) return null
            return GoogleRoute(
                query,
                if (rank == null) name.removeSuffix(" result") else null,
                rank ?: 1,
            )
        }
    }

    fun result(page: Page): Int? {
        val queryVisible =
            page.controls.any {
                it.name == Commands.clean(query) ||
                    it.name.startsWith(Commands.clean(query) + " - google") ||
                    it.editable && it.value.equals(query, true)
            }
        if (!queryVisible) return null
        val links =
            page.controls.indices
                .filter { i ->
                    val c = page.controls[i]
                    !c.editable &&
                        c.clickable &&
                        c.link &&
                        c.name.length in 4..300 &&
                        c.name != Commands.clean(query) &&
                        !Goal.blocked(c.name) &&
                        !Regex(
                                """\b(?:sponsored|advertisement|ads?|sign in|google search|search results|search settings|feedback|accept all|more options|related searches|people also ask|ai overview)\b"""
                            )
                            .containsMatchIn(c.name) &&
                        (title == null || c.name.substringBefore('\n') == Commands.clean(title))
                }
                .distinctBy { page.controls[it].row ?: it }
        return if (title == null) links.getOrNull(position - 1) else links.singleOrNull()
    }
}

/** Only a single named launcher is allowed when the user wants uninterrupted music. */
internal object BackgroundMusic {
    private val before =
        Regex(
            """(?i)^keep (?:the |my )?(?:music|song|track) playing(?: in (?:the )?background)?,? (?:and |while )(?:open|launch|switch to) (.{1,48})$"""
        )
    private val after =
        Regex(
            """(?i)^(?:open|launch|switch to) (.{1,48}?) (?:without (?:pausing|stopping)|and keep) (?:the |my )?(?:music|song|track)(?: playing)?$"""
        )
    private val extra =
        Regex("""(?i)\b(?:never|no|not|don.t|then|and|stop|open|tap|type|send|switch|launch)\b""")

    fun destination(raw: String): String? {
        val text = raw.trim().trimEnd('.', '!', '?')
        val app =
            (before.matchEntire(text) ?: after.matchEntire(text))?.groupValues?.get(1)
                ?: return null
        return app.trim().takeIf {
            it.isNotEmpty() && !extra.containsMatchIn(it) && !Goal.blocked(it)
        }
    }
}

/** App boundaries are explicit so dictated text cannot silently start another workflow. */
internal object AppSequence {
    fun parse(text: String): List<Workflow>? {
        if (
            text.length > 600 ||
                !text.startsWith("open ", true) ||
                Regex(
                        """(?i)\b(?:type|write|say|reply|message|send|share|delete|pay|buy|transfer|confirm|install|cancel|stop)\b"""
                    )
                    .containsMatchIn(text)
        )
            return null
        val pieces =
            text.split(
                Regex(
                    """(?i),? (?:and then|then|and) (?:switch to|move to|switch over to|launch|bring up the app) """
                )
            )
        if (pieces.size !in 2..4) return null
        val plans =
            pieces.mapIndexed { i, part ->
                val request = if (i == 0) part else "open $part"
                val plan = Workflow.parse(request) ?: Workflow(request.drop(5).trim(), emptyList())
                if (plan.app.isNullOrBlank() || plan.app.length > 48) return null
                plan
            }
        return plans.takeIf { it.sumOf { plan -> plan.actions.size + 1 } <= 10 }
    }
}
