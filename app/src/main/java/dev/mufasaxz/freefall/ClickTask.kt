package dev.mufasaxz.freefall

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node
import kotlin.coroutines.resume
import kotlinx.coroutines.*

/** “Click on Files, then on Downloads, then scroll down.” Works on whatever is in front. */
internal data class ClickTask(val steps: List<Step>) {
    enum class Kind {
        TAP,
        DOUBLE,
        HOLD,
    }

    sealed interface Step

    /** An empty name means the person said “this” and still has to say which one. */
    data class Click(val name: String, val order: Int = 0, val kind: Kind = Kind.TAP) : Step

    data class Scroll(val down: Boolean) : Step

    data class Write(val text: String) : Step

    data object Back : Step

    /** Runs what was typed: the keyboard’s own key, or the page’s Search button. */
    data class Submit(val search: Boolean) : Step

    data class Search(val query: String) : Step

    /** An empty name means the person whose page is open. */
    data class Follow(val name: String) : Step

    data object Message : Step

    /** Presses Send for the text Blu has just typed. */
    data object Send : Step

    data class Launch(val app: String) : Step

    companion object {
        private val join =
            Regex(
                """(?i)\s*(?:,\s*(?:and\s+)?then\s+|\s(?:and\s+)?then\s+|\s(?:phir|uske baad)\s+|(?:,\s*(?:and\s+)?|\sand\s+)(?=(?:(?:double |long )?(?:click|tap|press|hit)|scroll|go back|type|write|enter|search|follow|message|open)\b|send(?: (?:it|this|that|now|the message))?(?:$|,|\s(?:and|then)\b)|send (?!.*\b(?:to|on|via|in)\b)))"""
            )
        private val click =
            Regex(
                """(?i)^(?:(?:please|now|also|just|blu) )*(double |long )?(?:click|tap|press)(?: (?:once|down))?(?: (?:on|at|in|the|to))*(?: (.+))?$"""
            )
        private val hindi =
            Regex(
                """(?i)^(.+?) (?:pe|par|ko) (?:click|tap|press)(?: (?:karo|kar do|kardo|kar|kijiye))?$"""
            )
        private val more = Regex("""(?i)^(?:on|the) (?:the )?(.+)$""")
        private val writing = Regex("""(?i)^(?:type|write|enter) (.{1,220})$""")
        private val pointing =
            setOf("this", "that", "it", "here", "there", "this one", "that one", "these", "them", "")
        private val orders =
            listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth")
        private val ordinal =
            Regex("""(?i)^(${orders.joinToString("|")}|last) (.+)$""")
        private val role =
            Regex(
                """(?i) (?:button|icon|tab|link|option|menu item|app|chat|contact|message|email|mail|field|box|image|card)$"""
            )
        private val elsewhere =
            Regex(
                """(?i)^(?:(?:a|an|one|my|some) )+(?:photo|photograph|picture|pic|selfie|image|video|snap)s?\b|^(?:photo|photograph|picture|pic|selfie|snap)$|^(?:enter|return)(?: key)?$|^(?:number |# ?)?\d{1,2}$|^\d+[, ]+\d+$|^(?:home|back|recents|recent apps)(?: button| key)?$"""
            )

        private val enter =
            Regex(
                """(?i)^(?:(?:click|tap|press|hit)(?: (?:on|the))* )?(?:enter|return|go)(?: (?:key|button))?(?: (?:on|in|from) (?:the |my )?keyboard)?(?: (?:karo|kar do|dabao|daba do))?$"""
            )
        private val find =
            Regex(
                """(?i)^(?:(?:click|tap|press|hit)(?: (?:on|the))* )?search(?: (?:it|this|that|now|button|icon|key|karo|kar do))?(?: (?:on|in|from) (?:the |my )?keyboard)?$"""
            )
        private val query = Regex("""(?i)^search (?:for |up )?(.{1,120})$""")
        private val follow =
            Regex("""(?i)^(?:click |tap |press )?(?:on )?follow(?: (?:back|button))?(?: (.{1,60}))?$""")
        private val followHindi = Regex("""(?i)^(.{1,60}?)(?: ko)? follow (?:karo|kar do|kardo|kar|kijiye)$""")
        private val person =
            Regex(
                """(?i)^(?:him|her|them|it|this|that|(?:this|that|the) (?:user|person|account|page|profile|channel|creator|one|id|guy|girl)|is(?: user| bande)?|isko|ise)$"""
            )
        // “Follow up with Maya” and “follow the recipe” are not about an account.
        private val advice =
            Regex("""(?i)^(?:up|through|along|me|my|the|these|those|your|a|an|instructions?|directions?|steps?|if|when|how)\b""")
        private val message =
            Regex(
                """(?i)^(?:open |click (?:on )?|tap (?:on )?)?(?:the |a |their |his |her )?(?:messages?|chat|dm)(?: (?:button|box|them|him|her|this user|this person))?$"""
            )
        private val send = Regex("""(?i)^send(?: (?:it|this|that|now|the message|karo|kar do|kardo))?$""")
        private val say = Regex("""(?i)^(?:send|message) (.{1,220})$""")
        private val open = Regex("""(?i)^(?:open|select|choose) (?:the |up )?(.{1,80})$""")
        private val typing =
            Regex("""(?i)^(?:(?:this|the|following) (?:name|text|message|word|username|user name)[:,]? |this[:,] ?)""")
        private val literal = Regex("""(?i)^(?:search|follow|message|open) .+""")

        /** Splits at the verbs, but leaves “rock and open air” whole inside dictated text. */
        private fun split(text: String): List<String> {
            val out = mutableListOf<String>()
            var from = 0
            var glue = ""
            fun add(part: String) {
                val last = out.lastOrNull()
                if (
                    last != null &&
                        glue.trim().equals("and", true) &&
                        (writing.matches(last) || say.matches(last) && !send.matches(last)) &&
                        literal.matches(part) &&
                        !find.matches(part)
                )
                    out[out.lastIndex] = last + glue + part
                else out += part
            }
            for (hit in join.findAll(text)) {
                add(text.substring(from, hit.range.first))
                glue = hit.value
                from = hit.range.last + 1
            }
            add(text.substring(from))
            return out.map { it.trim() }.filter { it.isNotEmpty() }
        }

        fun parse(raw: String): ClickTask? {
            val text = raw.trim().trimEnd('.', '!', '?', ',').replace(Regex("""\s+"""), " ")
            if (text.length !in 3..400 || NumberCommand.parse(text) != null) return null
            // One typed line with Enter already has its own careful path.
            if (KeyboardRequest.text(text) != null || KeyboardRequest.only(Commands.clean(text))) return null
            val parts = split(text)
            if (parts.isEmpty() || parts.size > 10) return null
            val steps = mutableListOf<Step>()
            for ((i, part) in parts.withIndex()) {
                val typed = steps.lastOrNull() is Write
                when {
                    enter.matches(part) -> steps += Submit(false)
                    find.matches(part) ->
                        steps +=
                            if (typed || part.contains("keyboard", true) || i == 0 && part.startsWith("search", true))
                                Submit(true)
                            else Click("Search")
                    send.matches(part) -> if (typed) steps += Send else return null
                    message.matches(part) && (i > 0 || part.startsWith("open", true)) -> steps += Message
                    else -> steps += step(part, i) ?: return null
                }
                // “Then send hello” both types it and sends it.
                if (i > 0 && !send.matches(part) && !message.matches(part) && say.matches(part)) steps += Send
            }
            val social = steps.any { it is Follow || it is Message }
            // “Open Clock and click on Timer”, but not “open Chrome and open YouTube”.
            val pressed = parts.drop(1).any { click.matches(it) || hindi.matches(it) }
            val good =
                when (val first = steps.first()) {
                    is Click -> true
                    is Submit -> steps.size == 1 && first.search
                    is Follow -> first.name.isEmpty() || steps.size > 1 || !advice.containsMatchIn(first.name)
                    is Write -> steps.any { it is Submit || it is Send }
                    is Message -> steps.any { it is Write }
                    is Launch -> social && steps.size > 1 || pressed
                    is Search -> social && steps.size > 1
                    else -> false
                }
            return if (good) ClickTask(steps) else null
        }

        private fun step(part: String, i: Int): Step? {
            fun followed(name: String): Follow? {
                val bare = name.trim().trim('"', '“', '”')
                if (person.matches(bare)) return Follow("")
                return if (another.containsMatchIn(bare)) null else Follow(bare)
            }
            follow.matchEntire(part)?.let { return followed(it.groupValues[1].ifBlank { "this" }) }
            followHindi.matchEntire(part)?.let { return followed(it.groupValues[1]) }
            click.matchEntire(part)?.let {
                return named(
                    it.groupValues[2],
                    when (it.groupValues[1].trim().lowercase()) {
                        "double" -> Kind.DOUBLE
                        "long" -> Kind.HOLD
                        else -> Kind.TAP
                    },
                )
            }
            hindi.matchEntire(part)?.let { return named(it.groupValues[1], Kind.TAP) }
            writing.matchEntire(part)?.let {
                return Write(it.groupValues[1].replaceFirst(typing, "").trim('"', '“', '”').ifBlank { return null })
            }
            query.matchEntire(part)?.let { return Search(it.groupValues[1].trim('"', '“', '”')) }
            open.matchEntire(part)?.let {
                return if (i == 0) Launch(it.groupValues[1]) else named(it.groupValues[1], Kind.TAP)
            }
            // Only a request that has already begun may use the short forms.
            if (i == 0) return null
            say.matchEntire(part)?.let { return Write(it.groupValues[1].replaceFirst(typing, "")) }
            if (part.matches(Regex("(?i)(?:go )?back"))) return Back
            if (part.matches(Regex("(?i)scroll (?:up|down)(?: a (?:bit|little))?")))
                return Scroll(part.contains("down", true))
            return more.matchEntire(part)?.let { named(it.groupValues[1], Kind.TAP) }
        }

        private val private =
            Regex("""(?i)\b(?:password|passcode|pin|otp|cvv|cvc|card number|bank|upi|security code|verification code|2fa)\b""")

        /** Fields that only the person holding the phone should fill in. */
        fun secret(field: String) = private.containsMatchIn(field)

        /** 2 is a button that follows, 1 says they are followed already, 0 is neither. */
        fun followState(label: String): Int {
            val a = key(label)
            return when {
                a == "follow" || a.startsWith("follow ") && !a.startsWith("follow up") -> 2
                a == "following" || a == "requested" || a == "unfollow" || a.startsWith("following ") || a.startsWith("unfollow ") -> 1
                else -> 0
            }
        }

        private val sends = Regex("""^send(?: (?:message|now|button|btn|sms|mms|text message|text|dm|reply|icon|view))*$""")

        fun sendButton(label: String, id: String) =
            sends.matches(key(label)) ||
                sends.matches(key(id.substringAfterLast('/').replace('_', ' '))) &&
                    !Regex("(?i)gift|money|file|photo|location").containsMatchIn(label)

        private fun named(raw: String, kind: Kind): Click? {
            var name = raw.trim().trim('"', '“', '”', '\'')
            if (elsewhere.containsMatchIn(name) || another.containsMatchIn(name)) return null
            if (Commands.clean(name) in pointing) return Click("", 0, kind)
            var order = 0
            ordinal.matchEntire(name)?.let {
                order = orders.indexOf(it.groupValues[1].lowercase()) + 1
                if (order == 0) order = -1
                name = it.groupValues[2]
            }
            // “This Send button” still names a control.
            name = name.replaceFirst(Regex("(?i)^(?:this|that|the|my) "), "")
            return if (name.length in 1..110) Click(name, order, kind) else null
        }

        private val heavy =
            Regex(
                """(?i)\b(?:pay|payment|buy|purchase|order|checkout|transfer|withdraw|delete|erase|wipe|reset|remove|uninstall|install|allow|grant|authori[sz]e|subscribe|password|passcode|pin|otp|cvv|bank|unlock|sign out|log ?out|block)\b"""
            )

        /** Money, permissions, secrets and anything that can’t be undone always get a question. */
        fun serious(label: String) = heavy.containsMatchIn(label)

        // “Click on WhatsApp and send hello to…” belongs to the messaging commands.
        private val another =
            Regex(
                """(?i)\b(?:and|then) (?:send|open|share|search|find|play|pause|call|message|text|reply|read|draw|show|tell|ask|turn|set|take|copy|paste|attach|upload|download)\b"""
            )

        private val gap = Regex("""[^\p{L}\p{N}]+""")

        private fun key(s: String) = Commands.clean(s).replace(gap, " ").trim()

        /** How well a visible label answers the spoken name. Zero means it doesn’t. */
        fun score(label: String, wanted: String, id: String = ""): Int {
            val a = key(label)
            val full = key(wanted)
            val bare = key(wanted.replace(role, ""))
            if (full.isEmpty()) return 0
            if (a == full) return 100
            if (a.isNotEmpty() && a == bare) return 96
            if (bare.isEmpty()) return 0
            val slug = key(id.substringAfterLast('/').replace('_', ' '))
            if (slug.isNotEmpty() && (slug == full || slug == bare)) return 84
            if (a.isEmpty()) return 0
            val words = a.split(' ')
            val want = bare.split(' ')
            // Long text that merely mentions the word is a weak answer.
            val fit = (12 * want.size / words.size.coerceAtLeast(1)).coerceAtMost(12)
            if (a.startsWith("$bare ")) return 74 + fit
            if (want.all { it in words }) return 60 + fit
            if (want.all { w -> w.length > 2 && words.any { it.startsWith(w) } }) return 50 + fit
            // One slip of speech recognition is fine. Another number is another control.
            if (bare.length >= 5 && a.filter(Char::isDigit) == bare.filter(Char::isDigit)) {
                val far = distance(a, bare)
                if (far <= 1) return 48
            }
            return 0
        }

        private fun distance(a: String, b: String): Int {
            var row = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val next = IntArray(b.length + 1)
                next[0] = i
                for (j in 1..b.length)
                    next[j] =
                        minOf(
                            row[j] + 1,
                            next[j - 1] + 1,
                            row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1,
                        )
                row = next
            }
            return row[b.length]
        }
    }
}

/** Finds each named control on the live screen, sends the cursor there and presses it. */
internal class Clicker(
    private val sky: Sky,
    private val screen: Screen,
    private val ask: (suspend (String) -> Pair<Reply.Kind, String>?)? = null,
) {
    open class Stop(message: String) : Exception(message)

    private class Missing(message: String) : Stop(message)

    private var asked = 0

    /** Asks for help with [missing] and waits. Without an answer the task stops where it is. */
    private suspend fun help(missing: Stop, prompt: String): Pair<Reply.Kind, String> {
        val question = ask
        if (question == null || asked++ >= 3) throw missing
        val reply = question(prompt) ?: throw missing
        check()
        // The question sat above the app. Let the page take the front again.
        screen.settle(1500) { root() != null }
        return reply
    }


    private class Target(val label: String, val rect: Rect, val node: Node?, val sure: Boolean)

    companion object {
        const val PROTECTED = "I don’t click in Settings, payment or password apps. Please tap that one yourself."
    }

    private fun live() = sky.unlocked && !sky.guide && sky.screen === screen

    private fun root(): Node? =
        screen.root()?.takeIf {
            it.packageName?.toString()?.let { p -> p != sky.packageName && !Commands.protectedPackage(p) } == true
        }

    private fun check() {
        if (!live()) throw Stop("Stopped.")
    }

    suspend fun run(task: ClickTask): String {
        // The request may have been typed inside Freefall. Return to the app behind it.
        if (screen.root()?.packageName?.toString() == sky.packageName) {
            sky.ui?.moveTaskToBack(true)
            screen.settle(3200) { root() != null }
        }
        if (root() == null) {
            val front = screen.root()?.packageName?.toString()
            throw Stop(
                if (front != null && Commands.protectedPackage(front)) PROTECTED
                else "Open the app or page you want me to click in."
            )
        }
        var known = false
        try {
            for ((i, step) in task.steps.withIndex()) {
                currentCoroutineContext().ensureActive()
                check()
                // The last step already waited for its page, so only let it settle.
                if (i > 0) screen.awaitUpdate(70)
                when (step) {
                    is ClickTask.Click -> click(step)
                    is ClickTask.Scroll ->
                        if (!scroll(step.down)) throw Stop("There’s nothing more to scroll here.")
                    is ClickTask.Write -> write(step.text)
                    is ClickTask.Submit -> submit(step.search)
                    is ClickTask.Search -> search(step.query)
                    is ClickTask.Follow -> if (!follow(step.name)) known = true
                    is ClickTask.Launch -> screen.awaitUpdate(400)
                    ClickTask.Message -> message()
                    ClickTask.Send -> send(typed)
                    ClickTask.Back -> {
                        screen.acted()
                        screen.performGlobalAction(
                            android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                        )
                        screen.awaitUpdate(700)
                    }
                }
            }
        } finally {
            screen.cursor.rest()
        }
        return when (val last = task.steps.last()) {
            is ClickTask.Send -> "Sent."
            is ClickTask.Follow -> if (known) "You already follow them." else "Followed."
            is ClickTask.Click -> if (task.steps.size == 1) "Clicked ${last.name}." else "Done."
            else -> "Done."
        }
    }

    private var typed = ""

    private fun fields() =
        root()?.let { screen.nodes(it) }.orEmpty().filter {
            it.isEditable && it.isEnabled && it.isVisibleToUser && !it.isPassword
        }

    private fun about(node: Node) =
        listOf(node.label(), node.hintText.text(), node.viewIdResourceName.text().substringAfterLast('/').replace('_', ' '))
            .joinToString(" ")

    private suspend fun submit(search: Boolean) {
        var field: Node? = null
        screen.settle(1800) {
            field = fields().singleOrNull { it.isFocused }
            field?.text?.isNotBlank() == true
        }
        val node = field
        val text = node?.takeUnless { it.isShowingHintText }?.text?.toString().orEmpty()
        val before = root()?.let { r -> screen.nodes(r).map { it.label() } }
        if (node != null && text.isNotBlank()) {
            screen.cursor.fly(node.rect())
            screen.cursor.arrive()
            screen.cursor.press()
            if (screen.submitEditor(node, text, search)) {
                screen.settle(1600) { root()?.let { r -> screen.nodes(r).map { it.label() } } != before }
                return
            }
        }
        // Some pages only offer a button.
        val button =
            look(ClickTask.Click("Search")).filter { it.node?.isEditable != true && ClickTask.score(it.label, "Search") >= 96 }
        if (button.isEmpty()) throw Stop(if (text.isBlank()) "Type something first." else "I typed it, but this page has no Search or Enter.")
        click(ClickTask.Click("Search"), button.last())
    }

    private suspend fun search(query: String) {
        fun box() =
            fields().let { all ->
                all.firstOrNull { about(it).contains("search", true) } ?: all.singleOrNull { it.isFocused }
            }
        // A search tab often opens a page with the real box on it.
        repeat(2) {
            if (box() == null) {
                click(ClickTask.Click("Search", 1))
                screen.settle(2200) { box() != null }
            }
        }
        write(query, box() ?: throw Stop("I can’t find the search box here."))
        submit(true)
        screen.awaitUpdate(250)
    }

    /** Returns false when the account was followed before Blu got there. */
    private suspend fun follow(name: String): Boolean {
        fun state(want: Int) =
            root()?.let { screen.nodes(it) }.orEmpty().filter {
                it.isEnabled && it.isVisibleToUser && !it.rect().isEmpty && ClickTask.followState(it.label()) == want
            }.distinctBy { (press(it) ?: it).rect() }
        fun belongs(node: Node): Boolean {
            if (name.isEmpty() || ClickTask.score(node.label().substringAfter(' ', ""), name) >= 60) return true
            // The row around the button says whose it is. Stop before a row that holds several.
            return generateSequence(node.parent) { it.parent }.take(4)
                .takeWhile { row -> screen.nodes(row).count { ClickTask.followState(it.label()) > 0 } <= 1 }
                .any { row -> screen.nodes(row).any { ClickTask.score(it.label(), name) >= 60 } }
        }
        for (round in 0..1) {
            var found = emptyList<Node>()
            var done = false
            screen.settle(if (round == 0) 3000 else 5000) {
                found = state(2).filter(::belongs)
                done = found.isEmpty() && state(1).any(::belongs)
                found.isNotEmpty() || done
            }
            if (done) return false
            if (found.isNotEmpty()) {
                val step = ClickTask.Click("Follow")
                click(step, pick(step, found.map { Target(it.label(), it.rect(), it, true) }), true)
                return true
            }
            if (round == 0 && name.isNotEmpty()) click(ClickTask.Click(name)) else break
        }
        val (kind, other) =
            help(Stop("I can’t see a Follow button here."), "I can’t see a Follow button here. Whose account is it?")
        return if (kind == Reply.Kind.SKIP) true else follow(if (kind == Reply.Kind.NAME) other else name)
    }

    private suspend fun message() {
        fun composer() = fields().any { !about(it).contains("search", true) }
        if (composer()) return
        click(ClickTask.Click("Message"))
        if (!screen.settle(5000) { composer() }) throw Stop("The chat didn’t open.")
    }

    private suspend fun send(text: String) {
        fun box() = fields().firstOrNull { !it.isShowingHintText && it.text?.toString()?.trim() == text.trim() }
        if (text.isBlank() || box() == null) throw Stop("The message changed, so I didn’t send it.")
        var buttons = emptyList<Node>()
        screen.settle(2500) {
            buttons =
                root()?.let { screen.nodes(it) }.orEmpty().filter {
                    !it.isEditable && it.isEnabled && it.isVisibleToUser && press(it) != null &&
                        ClickTask.sendButton(it.label(), it.viewIdResourceName.text())
                }.distinctBy { (press(it) ?: it).rect() }
            buttons.isNotEmpty()
        }
        val node = buttons.singleOrNull() ?: throw Stop("I typed it, but I can’t tell which button sends it.")
        click(ClickTask.Click("Send"), Target(node.label().ifBlank { "Send" }, node.rect(), node, true), true)
        if (!screen.settle(3000) { box() == null }) throw Stop("I pressed Send, but the text is still there. Check the chat.")
    }

    private fun press(node: Node): Node? =
        generateSequence(node) { it.parent }
            .take(7)
            .takeWhile { it.windowId == node.windowId && it.isEnabled && !it.isPassword }
            .firstOrNull { it.isVisibleToUser && it.isClickable }

    private fun look(step: ClickTask.Click): List<Target> {
        val page = root() ?: return emptyList()
        val area = page.rect()
        val hits =
            screen.nodes(page).mapNotNull { node ->
                val r = node.rect()
                if (r.isEmpty || !Rect.intersects(area, r) || !node.isEnabled) return@mapNotNull null
                val label = node.label().ifBlank { node.hintText?.toString().orEmpty() }
                val s = ClickTask.score(label, step.name, node.viewIdResourceName.orEmpty())
                if (s == 0) null else Triple(node, label, s)
            }
        if (hits.isEmpty()) return emptyList()
        // A label and the row around it are one control.
        val grouped =
            hits
                .groupBy { (node) -> (press(node) ?: node).rect() }
                .map { (_, group) -> group.maxBy { it.third } }
        val top = grouped.maxOf { it.third }
        // Equal answers compete. A clickable one beats a heading that says the same.
        val best = grouped.filter { it.third >= if (step.order != 0) 50 else top }
        val able = best.filter { press(it.first) != null }.ifEmpty { best }
        return able
            .sortedWith(compareBy({ it.first.rect().top / 24 }, { it.first.rect().left }))
            .map { (node, label, s) ->
                val shown = node.rect()
                // Press where the words are, so a link inside a long card is still the one hit.
                val whole = (press(node) ?: node).rect()
                val at = if (shown.height() > 6 && shown.width() > 6) shown else whole
                Target(label.ifBlank { step.name }, at, node, s >= 60)
            }
    }

    private suspend fun read(step: ClickTask.Click): List<Target> {
        val lines =
            withTimeoutOrNull(5000) {
                suspendCancellableCoroutine<List<Pair<String, Rect>>> { wait ->
                    screen.ocr { if (wait.isActive) wait.resume(it) }
                }
            } ?: return emptyList()
        val scored = lines.map { it to ClickTask.score(it.first, step.name) }.filter { it.second >= 50 }
        val top = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored
            .filter { it.second == top }
            .map { (line, s) -> Target(line.first, line.second, null, s >= 60) }
    }

    private suspend fun find(step: ClickTask.Click): Target {
        val until = android.os.SystemClock.elapsedRealtime() + 14_000
        var scrolls = 0
        var tries = 0
        while (android.os.SystemClock.elapsedRealtime() < until) {
            currentCoroutineContext().ensureActive()
            check()
            var found = look(step)
            // Give a page that is still loading a moment before moving it.
            if (found.isEmpty() && ++tries > 4) {
                found = read(step)
                if (found.isEmpty()) {
                    if (scrolls++ >= 6 || !scroll(true)) break
                    tries = 3
                }
            }
            if (found.isNotEmpty()) return pick(step, found)
            screen.awaitUpdate(if (tries < 2) 120 else 260)
        }
        throw Missing("I can’t see ${step.name} here.")
    }

    private suspend fun pick(step: ClickTask.Click, found: List<Target>): Target {
        if (step.order == -1) return found.last()
        if (step.order > 0)
            return found.getOrNull(step.order - 1) ?: throw Stop("I can see only ${found.size}.")
        if (found.size == 1) return found.single()
        val some = found.take(8)
        val answer = CompletableDeferred<Int>()
        val names =
            some.mapIndexed { i, t ->
                val around = t.node?.parent?.let(::words).orEmpty().filter { it != t.label }.take(2)
                "${i + 1}. " + (listOf(t.label) + around).joinToString(" · ").take(70)
            }
        screen.choose("Which ${step.name}?", names) { answer.complete(it) }
        sky.speak("I see ${found.size}. Which one?")
        val n = withTimeoutOrNull(30_000) { answer.await() }
        if (n == null || n !in some.indices) {
            screen.dismiss()
            throw Stop("Okay, I left it.")
        }
        screen.awaitUpdate(220)
        return some[n]
    }

    private fun words(node: Node): List<String> =
        (0 until minOf(12, node.childCount)).mapNotNull { node.getChild(it)?.label()?.takeIf(String::isNotBlank) }

    private suspend fun click(step: ClickTask.Click) {
        var wanted = step
        while (true) {
            val target =
                try {
                    find(wanted)
                } catch (e: Missing) {
                    val (kind, name) = help(e, "I can’t see ${wanted.name} here. What should I click instead?")
                    if (kind == Reply.Kind.SKIP) return
                    if (kind == Reply.Kind.NAME) wanted = step.copy(name = name, order = 0)
                    continue
                }
            return click(wanted, target)
        }
    }

    /** [meant] marks a button the person asked for by what it does, such as Follow or Send. */
    private suspend fun click(step: ClickTask.Click, target: Target, meant: Boolean = false) {
        val window = root()?.windowId ?: throw Stop("The screen changed.")
        val id = target.node?.viewIdResourceName.orEmpty().substringAfterLast('/').replace('_', ' ')
        screen.cursor.fly(target.rect)
        val named = meant || ClickTask.score(target.label, step.name) >= 96
        if (
            sky.reviews ||
                !target.sure ||
                ClickTask.serious(target.label + " " + id) ||
                // The person said this exact button. Anything looser that sends or saves is checked.
                !named && Goal.blocked(target.label)
        ) {
            val yes = CompletableDeferred<Boolean>()
            screen.confirm(
                "Click “${target.label.take(60)}”?",
                "Blu is pointing at it.",
                { yes.complete(true) },
                { yes.complete(false) },
            )
            if (withTimeoutOrNull(26_000) { yes.await() } != true) {
                screen.dismiss()
                throw Stop("Okay, I didn’t click it.")
            }
            screen.settle(900) { root()?.windowId == window }
        }
        screen.cursor.arrive()
        check()
        val page = root()
        if (page == null || page.windowId != window) throw Stop("The screen changed. Try again.")
        // The page may have moved while the cursor travelled. Never press a stale spot.
        if (target.node != null && (!target.node.refresh() || !target.node.isVisibleToUser))
            throw Stop("${target.label} moved. Try again.")
        val rect = if (target.node != null) target.node.rect() else target.rect
        if (rect.isEmpty) throw Stop("${target.label} moved. Try again.")
        if (rect != target.rect) screen.cursor.fly(rect)
        val before = screen.nodes(page).map { it.label() to it.rect() }
        screen.cursor.press()
        screen.acted()
        val node = target.node?.let(::press)
        val done =
            when (step.kind) {
                ClickTask.Kind.TAP -> node?.performAction(Node.ACTION_CLICK) == true
                ClickTask.Kind.HOLD ->
                    node?.isLongClickable == true && node.performAction(Node.ACTION_LONG_CLICK)
                ClickTask.Kind.DOUBLE -> false
            }
        if (!done) {
            // Many websites and games draw controls that report no click action.
            val kind =
                when (step.kind) {
                    ClickTask.Kind.TAP -> "tap"
                    ClickTask.Kind.HOLD -> "long press"
                    ClickTask.Kind.DOUBLE -> "double tap"
                }
            val touch =
                Touch(
                    kind,
                    listOf(rect.centerX(), rect.centerY()),
                    if (step.kind == ClickTask.Kind.HOLD) 680 else 50,
                )
            if (!screen.inject(touch, window, page.packageName.toString()))
                throw Stop("Something is covering ${target.label}.")
        }
        screen.settle(1100) {
            root()?.let { r -> r.windowId != window || screen.nodes(r).map { it.label() to it.rect() } != before } ?: true
        }
    }

    private suspend fun scroll(down: Boolean): Boolean {
        val page = root() ?: return false
        val action = if (down) Node.ACTION_SCROLL_FORWARD else Node.ACTION_SCROLL_BACKWARD
        val list =
            screen
                .nodes(page)
                .filter { it.isScrollable && it.actionList.any { a -> a.id == action } }
                .maxByOrNull { it.rect().let { r -> r.height() * r.width() } } ?: return false
        screen.acted()
        if (!list.performAction(action)) return false
        screen.awaitUpdate(500)
        return true
    }

    private suspend fun write(text: String, into: Node? = null) {
        var field: Node? = into
        if (into == null) screen.settle(3500) {
            field =
                fields().let { all -> all.singleOrNull { it.isFocused } ?: all.singleOrNull() }
            field != null
        }
        val node = field
        if (node == null) {
            val (kind, name) =
                help(Stop("Click the box you want me to type in first."), "Which box should I type in? Say its name.")
            if (kind == Reply.Kind.SKIP) return
            if (kind == Reply.Kind.NAME) click(ClickTask.Click(name))
            return write(text)
        }
        if (ClickTask.secret(about(node)))
            throw Stop("I leave private fields to you.")
        screen.cursor.fly(node.rect())
        screen.cursor.arrive()
        screen.cursor.press()
        screen.acted()
        // The keyboard’s Search and Enter keys answer only to a focused box.
        if (!node.isFocused && !node.performAction(Node.ACTION_FOCUS)) node.performAction(Node.ACTION_CLICK)
        val args =
            android.os.Bundle().apply {
                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
        if (!node.performAction(Node.ACTION_SET_TEXT, args)) throw Stop("This box didn’t accept typing.")
        typed = text
        screen.awaitUpdate(90)
    }

    private fun CharSequence?.text() = this?.toString() ?: ""
}
