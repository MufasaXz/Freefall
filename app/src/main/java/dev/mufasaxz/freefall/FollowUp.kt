package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import java.util.UUID

/** Only literal user words can select the destination. Never parse a reply as an action. */
internal data class FollowUp(val kind: Kind, val app: String?, val to: String) {
    enum class Kind {
        LAST,
        TEXT,
        PRICES,
        IMAGE,
        REPEAT,
    }

    fun peer(names: Collection<String>): String? {
        if (app != null) return null
        return PhoneTask.peerName(to, names)
    }

    companion object {
        const val GMAIL = "com.google.android.gm"
        const val SMS = "sms"
        private val repeat =
            Regex(
                """(?i)^(?:do|repeat|run) (?:it|that|this|the same|same|the same task|the same thing|that task|the last task)(?: again)? (?:on|using) (.{1,48})$"""
            )
        private const val noun =
            """(?:msg|message|mesage|mesaage|messsage|messge|text|draft|post|letter|answer|reply|e-?mail|mail|price comparison|comparison|prices|price list|results|image|img|photo|picture|pic|drawing|sketch)"""
        private val share =
            Regex(
                """(?i)^(?:share|send|forward|post|mail|email) (it|(?:that|this|the|my|the last|your last)(?: $noun)?|price comparison) ((?:in|to|on|via|with|using|through) .+)$"""
            )
        private const val appName =
            """(?:what['’]?s ?(?:app|aap|up)(?: business)?|whatapp|whats|wa|tele ?gram|tg|${SocialApps.names}|you ?tube|g ?mail|google mail|(?:google )?(?:messages?|messaging|sms|text messages?))"""
        private val appFirst =
            Regex(
                """(?i)^(?:on|using|through|via|in|to) (?:(?:my|the) )?($appName)(?: app)?(?: (?:on|in|to|with) (.+))?$"""
            )
        private val appLast =
            Regex(
                """(?i)^(?:to|with|in|on) (.+?) (?:on|via|through|in|using|with) (?:(?:my|the) )?($appName)(?: app)?$"""
            )
        private val email = Regex("""[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,24}""")

        fun parse(words: String): FollowUp? {
            val text =
                words
                    .trim()
                    .trimEnd('!', '?', '.')
                    .replaceFirst(
                        Regex(
                            """(?i)^(share|send|forward) (?=(?:through|via|on|using|to|with) )"""
                        ),
                        "$1 this ",
                    )
            if (text.length > 240) return null
            repeat.matchEntire(text)?.let {
                return FollowUp(Kind.REPEAT, null, it.groupValues[1])
            }
            val parts = share.matchEntire(text)?.groupValues ?: return null
            val thing = Commands.clean(parts[1]).substringAfterLast(" ")
            val kind =
                when (thing) {
                    "it",
                    "that",
                    "this" -> Kind.LAST
                    "comparison",
                    "list",
                    "prices",
                    "results" -> Kind.PRICES
                    "img",
                    "image",
                    "photo",
                    "pic",
                    "picture",
                    "drawing",
                    "sketch" -> Kind.IMAGE
                    else -> Kind.TEXT
                }
            val first = appFirst.matchEntire(parts[2])?.groupValues
            val last = appLast.matchEntire(parts[2])?.groupValues
            val app = first?.get(1) ?: last?.get(2)
            val raw = first?.get(2) ?: last?.get(1) ?: parts[2].substringAfter(" ")
            if (email.matches(raw) && (app == null || Apps.canonical(app) == "gmail"))
                return FollowUp(kind, GMAIL, raw)
            if (app == null) return FollowUp(kind, null, raw)
            val pkg =
                when {
                    Apps.canonical(app) == "gmail" -> GMAIL
                    Apps.canonical(app) == "youtube" -> Apps.YOUTUBE
                    Regex("""(?i)(?:google )?(?:messages?|messaging|sms|text messages?)""")
                        .matches(app) -> SMS
                    else -> Apps.messenger(app) ?: return null
                }
            val target =
                raw.trimEnd(',', ' ')
                    .replaceFirst(
                        Regex(
                            """(?i)^(?:(?:this|the|my) )?(?:group|grp|channel|chat|person|user|username|contact|phone number|number)(?: named| called)? """
                        ),
                        "",
                    )
                    .replace(Regex("""(?i) (?:group|grp|channel|chat|contact)$"""), "")
                    .trim()
            return FollowUp(kind, pkg, target)
        }

        fun address(value: String) = email.matches(value) && value.length <= 254

        fun validName(value: String) =
            value.length in 1..80 &&
                value.matches(Regex("""[\p{L}\p{N}\p{M}_@.() +'’&-]+""")) &&
                !Regex(
                        """(?i)\b(?:and|then|them|him|her|it|send|delete|forward|cancel|to|via|or)\b"""
                    )
                    .containsMatchIn(value)

        fun mail(to: String, text: String): Intent {
            require(address(to))
            val subject =
                text
                    .lineSequence()
                    .first()
                    .takeIf { it.startsWith("Subject:", true) }
                    ?.substringAfter(':')
                    ?.trim()
            val body =
                if (subject != null && '\n' in text) text.substringAfter('\n').trimStart() else text
            return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to, "@.")))
                .setPackage(GMAIL)
                .putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
                .putExtra(Intent.EXTRA_SUBJECT, subject.orEmpty())
                .putExtra(Intent.EXTRA_TEXT, body)
        }
    }
}

/** An unlocked, short-lived handoff, independent of the model's conversation history. */
internal class RecentOutput(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    sealed class Result {
        class Text(val words: String, val prices: Boolean = false) : Result()

        class Image(val mime: String, val bytes: ByteArray, val uri: Uri) : Result()

        // Keep only frozen geometry until the user requests a share.
        class Paper(private val draw: (android.graphics.Canvas) -> Unit) : Result() {
            fun png(): ByteArray {
                val image =
                    android.graphics.Bitmap.createBitmap(
                        1536,
                        1536,
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                return try {
                    draw(android.graphics.Canvas(image))
                    java.io.ByteArrayOutputStream().use {
                        check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                        it.toByteArray()
                    }
                } finally {
                    image.recycle()
                }
            }
        }
    }

    private var item: Result? = null
    private var timestamp = 0L
    private var previous: Pair<Long, String>? = null
    private val lifetime = 300000L
    private val timer = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { forget() }
    private val expireAction = Runnable { previous = null }
    // Local retry only. Never include an unsent message in a paired phone's action history.
    private var pending: Pair<Long, String>? = null
    private val expireRetry = Runnable { pending = null }
    private val repeat =
        Regex(
            """(?i)^(?:(?:do|retry|repeat|run|resume|continue|try again with) (?:the |my )?(?:previous|last|same) (?:task|request|command|action)(?: again)?|try again|do (?:it|that) again|retry)[.!?]*$"""
        )

    fun isRetry(text: String) = repeat.matches(text.trim())

    fun retry(): String? = pending?.takeIf { clock() - it.first in 0..lifetime }?.second ?: action()

    fun stopRetry() {
        timer.removeCallbacks(expireRetry)
        pending = null
    }

    fun newTask() {
        stopRetry()
        timer.removeCallbacks(expireAction)
        previous = null
    }

    fun rememberUnsent(text: String, request: Request.Chat) {
        newTask()
        if (
            !request.send ||
                request.body.isBlank() ||
                !ChatIntent.safe(text) ||
                Dictation.requiresReview(request.body, false, null) ||
                text.length > 512
        )
            return
        pending = clock() to text
        timer.postDelayed(expireRetry, lifetime)
    }

    @Synchronized
    fun clear() {
        forget()
        newTask()
    }

    @Synchronized
    fun forget() {
        (item as? Result.Image)?.bytes?.fill(0)
        item = null
        timer.removeCallbacks(expire)
    }

    @Synchronized
    fun drawing(snapshot: ((android.graphics.Canvas) -> Unit)?) {
        forget()
        if (snapshot == null) return
        item = Result.Paper(snapshot)
        timestamp = clock()
        timer.postDelayed(expire, lifetime)
    }

    @Synchronized
    fun text(words: String, prices: Boolean = false) {
        forget()
        if (words.isBlank() || !ChatIntent.safe(words)) return
        item = Result.Text(words, prices)
        timestamp = clock()
        timer.postDelayed(expire, lifetime)
    }

    @Synchronized
    fun image(packageName: String, mime: String, bytes: ByteArray) {
        forget()
        if (bytes.size !in 1..8388608 || mime !in setOf("image/jpeg", "image/webp", "image/png"))
            return
        val uri =
            Uri.Builder()
                .scheme("content")
                .authority("$packageName.results")
                .appendPath(UUID.randomUUID().toString())
                .build()
        item = Result.Image(mime, bytes.copyOf(), uri)
        timestamp = clock()
        timer.postDelayed(expire, lifetime)
    }

    @Synchronized
    fun get(kind: FollowUp.Kind): Result? {
        if (clock() - timestamp !in 0..lifetime) forget()
        val current = item ?: return null
        return when (kind) {
            FollowUp.Kind.LAST -> current
            FollowUp.Kind.IMAGE -> current.takeIf { it is Result.Image || it is Result.Paper }
            FollowUp.Kind.TEXT -> (current as? Result.Text)?.takeUnless { it.prices }
            FollowUp.Kind.PRICES -> (current as? Result.Text)?.takeIf { it.prices }
            FollowUp.Kind.REPEAT -> null
        }
    }

    fun rememberAction(user: String) {
        if (
            user.length in 1..512 &&
                (ChatIntent.task(user) ||
                    BrowserTask.parse(user) != null ||
                    BackgroundMusic.destination(user) != null ||
                    DrawingRequest.parse(user) != null ||
                    DeviceControls.parse(user) != null) &&
                Commands.remoteAllowed(user) &&
                !Commands.sensitive(user) &&
                !user.startsWith("type ", true) &&
                user !in Commands.stop &&
                ChatIntent.safe(user)
        ) {
            previous = clock() to user
            timer.removeCallbacks(expireAction)
            timer.postDelayed(expireAction, lifetime)
        }
    }

    fun action(): String? = previous?.takeIf { clock() - it.first in 0..lifetime }?.second
}
