package dev.mufasaxz.freefall

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** File names are never interpreted as paths. Only Android-readable documents can be sent. */
internal data class NamedDownload(
    val name: String,
    val share: MediaShare,
    val appLabel: String? = null,
) {
    // Some apps have an Android Share entry but no launcher. Match the app
    // label and its launcher aliases, then check the actual MIME type at handoff.
    fun resolve(context: Context, launchers: List<Launcher>): MediaShare? {
        if (appLabel == null) return share
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_SEND).setType("*/*")
        val handlers =
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .map { it.activityInfo }
                .filter { it.exported && it.enabled && it.packageName != context.packageName }
                .distinctBy { it.packageName }
                .map { Launcher(it.packageName, it.applicationInfo.loadLabel(pm).toString()) }
        val packages = handlers.mapTo(mutableSetOf()) { it.pkg }
        return resolve(handlers + launchers.filter { it.pkg in packages })
    }

    /** Only hand an attachment to one exact installed app. A close label is unsafe for files. */
    fun resolve(choices: List<Launcher>): MediaShare? {
        val wanted = appLabel ?: return share
        val pkg =
            choices
                .filter { Commands.clean(it.label) == Commands.clean(wanted) }
                .map { it.pkg }
                .distinct()
                .singleOrNull() ?: return null
        return share.copy(destination = share.destination.copy(app = pkg))
    }

    companion object {
        private const val downloads = """downloads?(?: (?:folder|section|directory|tab))?"""
        private const val join = """[, ]+(?:(?:and then|and|then) )?"""
        private const val files = """(?:files?(?: manager| by google)?|filemanager)(?: app)?"""
        private const val action = """(?:send|share|transfer|forward)"""
        private val location =
            Regex(
                """(?i)^(?:(?:open|go to|in|from) (?:my |the )?(?:$files(?:$join(?:go to|open|navigate to|enter) (?:my |the )?$downloads)?|$downloads)$join)"""
            )
        private val browse =
            Regex(
                """(?i)^(?:open|go to|show) (?:my |the )?(?:$files$join(?:go to|open|navigate to|enter) (?:my |the )?)?$downloads[.!?]*$"""
            )

        fun browsing(words: String) = browse.matches(words.trim())

        private val request =
            Regex("""(?i)^$action (.{2,180}?) ((?:to|via|on|with|using|through|in) .{1,100})$""")
        private val selectThenShare =
            Regex(
                """(?i)^(?:find|select|choose|pick|search for|look for) (.{2,180}?)$join$action(?: it| this| that| (?:this |the )?file)? ((?:to|via|on|with|using|through|in) .{1,100})$"""
            )
        private val suffix =
            Regex(
                """(?i) (?:from (?:my |the )?$downloads|(?:this |that |the )?(?:file|document))$"""
            )
        private val prefix =
            Regex(
                """(?i)^(?:this |that |the |my )?(?:downloaded )?(?:file|document|apk|pdf)(?: named| called)? """
            )
        private val extension = Regex("""(?i)\.([a-z][a-z0-9]{1,7})$""")

        private val customLast =
            Regex("""(?i)^(?:to|with) (.{1,80}?) (?:on|using|via|through|in) (.{2,48})$""")
        private val customFirst =
            Regex("""(?i)^(?:on|using|via|through|in) (.{2,48}?) (?:to|with) (.{1,80})$""")

        fun parse(raw: String): NamedDownload? {
            if (raw.length > 512) return null
            val text =
                raw.trim()
                    .trimEnd('.', '!', '?', ',')
                    .replace(Regex("""\s+"""), " ")
                    .replaceFirst(Regex("""(?i)^(?:please|can you|could you|kindly) +"""), "")
            val command = text.replaceFirst(location, "")
            val parts =
                (request.matchEntire(command) ?: selectThenShare.matchEntire(command))?.groupValues
                    ?: return null
            var subject = parts[1]
            var destination = parts[2]
            // Keep prepositions inside a filename, e.g. “Road to Delhi.pdf”.
            val end =
                Regex("""(?i)^(.+\.[a-z][a-z0-9]{1,7}) ((?:to|via|on|with|using|through|in) .+)$""")
                    .matchEntire("$subject $destination")
            if (end != null) {
                subject = end.groupValues[1]
                destination = end.groupValues[2]
            }
            val file =
                subject
                    .replace(suffix, "")
                    .replace(suffix, "")
                    .replaceFirst(prefix, "")
                    .trim()
                    .trim('"', '\'', '“', '”')
            if (
                file.length !in 2..150 ||
                    file.startsWith('.') ||
                    ".." in file ||
                    file.any { it in "/\\:*?|<>" || it.isISOControl() } ||
                    Apps.key(file).length < 2 ||
                    file.lowercase() in
                        setOf(
                            "this",
                            "it",
                            "that",
                            "file",
                            "this file",
                            "the file",
                            "document",
                            "a file",
                            "my file",
                            "that file",
                        )
            )
                return null
            if (file == subject && !extension.containsMatchIn(file) && text == command) return null
            return route(file, destination)
        }

        /** Reads “to someone on an app” for a file that is already named. */
        fun route(file: String, destination: String): NamedDownload? {
            val route = MediaShare.parse("share a file $destination") ?: return null
            val share = route.copy(filename = file)
            if (route.destination.app == null) {
                val last = customLast.matchEntire(destination)?.groupValues
                val first = customFirst.matchEntire(destination)?.groupValues
                val app = last?.get(2) ?: first?.get(1)
                val person = last?.get(1) ?: first?.get(2)
                if (
                    app != null &&
                        person != null &&
                        FollowUp.validName(person) &&
                        Apps.key(app) !in setOf("nearby", "nearbyshare", "quickshare")
                ) {
                    return NamedDownload(
                        file,
                        share.copy(destination = route.destination.copy(to = person)),
                        app,
                    )
                }
            }
            return NamedDownload(file, share)
        }
    }
}
