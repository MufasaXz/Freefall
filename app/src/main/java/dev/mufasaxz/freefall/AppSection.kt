package dev.mufasaxz.freefall

/** A short navigation command inherits only the foreground messenger’s package. */
internal data class AppSection(val pkg: String, val settings: Boolean, val person: String? = null) {
    companion object {
        private const val app = """(?:telegram|tg|whats ?app(?: business)?|wa)"""
        private const val verb = """(?:open|show(?: me)?|go to|view|check)"""
        private val first =
            Regex("""(?i)^(?:(?:in|on|open) )?($app)(?: app)?[, ]+(?:(?:and then|then|and) )?""")
        private val middle = Regex("""(?i)^$verb (?:the )?($app) """)
        private val last = Regex("""(?i) (?:in|on) ($app)$""")
        private val status =
            Regex(
                """(?i)^(?:status(?: updates?)?|updates|(.{1,60}?)(?:['’]s|['’])? status|status (?:of|for|from) (.{1,60}))$"""
            )
        private val action = Regex("""(?i)^$verb (?:the )?""")
        val messengers = setOf(Apps.TG, Apps.WA, Apps.BUSINESS)

        fun parse(text: String, current: String?): AppSection? {
            val raw = text.trim().trimEnd('.', '?', '!')
            val prefix = first.find(raw) ?: middle.find(raw)
            val suffix = last.find(raw)
            if (prefix != null && suffix != null) return null
            val explicit = (prefix ?: suffix)?.groupValues?.get(1)
            val pkg = if (explicit != null) Apps.messenger(explicit) else current
            if (pkg == null || pkg !in messengers) return null
            val part =
                raw.removePrefix(prefix?.value.orEmpty()).removeSuffix(suffix?.value.orEmpty())
            if (
                explicit == null &&
                    !action.containsMatchIn(part) &&
                    Commands.clean(part) !in setOf("settings", "status", "updates")
            )
                return null
            val target = part.replaceFirst(action, "")
            if (Commands.clean(target) in setOf("settings", "setting", "app settings"))
                return AppSection(pkg, true)
            if (pkg == Apps.TG) return null
            val found = status.matchEntire(target) ?: return null
            val name = found.groupValues.drop(1).firstOrNull(String::isNotBlank)
            if (
                name != null &&
                    (!FollowUp.validName(name) ||
                        Commands.clean(name) in
                            setOf(
                                "my",
                                "phone",
                                "network",
                                "battery",
                                "device",
                                "bluetooth",
                                "wifi",
                                "order",
                                "payment",
                            ))
            )
                return null
            return AppSection(pkg, false, name)
        }
    }

    fun menu(page: Page): Int? =
        page.uniqueRow {
            it.top &&
                it.clickable &&
                !it.editable &&
                if (pkg == Apps.TG)
                    it.name in setOf("open navigation menu", "navigation menu", "open menu", "menu")
                else it.name in setOf("more options", "more", "menu")
        }

    fun settingsRow(page: Page): Int? {
        val menu =
            page.controls.any {
                it.name in
                    setOf(
                        "new group",
                        "new channel",
                        "linked devices",
                        "starred messages",
                        "contacts",
                        "saved messages",
                        "new broadcast",
                        "calls",
                        "invite friends",
                    )
            }
        return page.uniqueRow {
            it.clickable &&
                !it.editable &&
                it.name == "settings" &&
                (it.id in setOf("menu_settings", "action_settings", "settings_button") ||
                    menu && it.id in setOf("", "title", "menu_title", "menu_item_text", "text1"))
        }
    }

    fun updates(page: Page): Int? {
        val nav =
            page.controls.any {
                it.name.substringBefore(",") in setOf("chats", "calls", "communities") &&
                    it.clickable
            }
        return page.uniqueRow {
            it.clickable &&
                !it.editable &&
                it.name.substringBefore(",") in
                    setOf("updates", "status", "updates tab", "status tab") &&
                (nav ||
                    it.id in
                        setOf(
                            "updates_tab",
                            "status_tab",
                            "navigation_bar_item_small_label_view",
                            "navigation_bar_item_large_label_view",
                        ))
        }
    }

    fun statusRow(page: Page): Int? {
        val wanted = person?.let(Commands::clean) ?: return null
        if (
            page.controls.any { it.composer || it.search } ||
                page.controls.none {
                    it.name in
                        setOf(
                            "my status",
                            "recent updates",
                            "viewed updates",
                            "status",
                            "muted updates",
                            "add status",
                        ) || it.id in setOf("status_list", "status_row", "status_contact_name")
                }
        )
            return null
        return page.uniqueRow {
            it.clickable &&
                !it.editable &&
                it.name.substringBefore(",") == wanted &&
                (it.id in
                    setOf(
                        "status_contact_name",
                        "status_name",
                        "status_row",
                        "contact_name",
                        "name",
                        "",
                    ) &&
                    (!it.name.contains(',') ||
                        it.name.substringAfter(',').contains("status") ||
                        it.name.substringAfter(',').contains("update")))
        }
    }
}
