package dev.mufasaxz.freefall

import android.content.Intent
import android.net.Uri

/** A phone command must be the whole utterance. Never dial a number extracted from screen text. */
internal data class PhoneCall(
    val action: Action,
    val target: String = "",
    val speaker: Boolean = false,
) {
    enum class Action(val label: String) {
        OPEN("Open Phone"),
        DIAL("Dial"),
        CALL("Call"),
        DECLINE("Decline call"),
        END("End call"),
        SPEAKER("Speaker on"),
        EARPIECE("Speaker off"),
        MUTE("Mute microphone"),
        UNMUTE("Unmute microphone"),
        HOLD("Hold call"),
        RESUME("Resume call"),
    }

    fun matchesState(state: Int?) =
        when (action) {
            Action.DECLINE -> state == android.telephony.TelephonyManager.CALL_STATE_RINGING
            Action.END -> state == android.telephony.TelephonyManager.CALL_STATE_OFFHOOK
            else -> false
        }

    companion object {
        private const val phone =
            """(?:the |my )?(?:phone(?: app| dialler| dialer)?|diall?er(?: app)?|dial ?pad|keypad|calling app)"""
        private const val speakerName = """(?:the )?(?:loud ?)?speaker(?: ?phone)?"""
        private const val call = """(?:(?:this|my|the|that) )?(?:phone |voice )?call"""
        private val open = Regex("""(?:open|show|launch|bring up|go to) $phone""")
        private val outgoing =
            Regex(
                """(?:(?:open|launch|go to) $phone[, ]+(?:(?:and then|then|and) )?)?(dial|call|voice call|ring|make a call to|place a call to|make a phone call to|phone call to) (?:the number |number |to )?(.{1,110}?)(?: (?:using|with|via|through|on) $phone)?"""
            )
        private val speakerSuffix =
            Regex(
                """[, ]+(?:(?:and then|and|then) )?(?:(?:put (?:it|$call)|turn|switch) )?on $speakerName$"""
            )
        private val unsafe =
            Regex(
                """\b(?:and|then|or|also|text|send|message|using|what['’]?s ?app|telegram|tg|instagram|messenger|on|via|over|in|through|with|facetime|video|signal|again|back|last|him|her|it|me|them|myself|anyone|somebody|someone|everyone|decline|answer|that|this|emergency|now|not|never|please|forward|waiting|settings|history|log|missed|speaker|hold|volume|recording|record|open|search|dial|call|cancel|stop|later|instead|no|don['’]?t|nahi|mat)\b"""
            )
        private val controls =
            listOf(
                Action.DECLINE to
                    Regex(
                        """(?:decline|reject|dismiss|ignore) (?:the |my |this |that )?(?:incoming |ringing )?(?:phone |voice )?call|decline|reject"""
                    ),
                Action.END to
                    Regex("""(?:hang up|(?:end|cut|disconnect|hang up) $call)(?: now)?"""),
                Action.SPEAKER to
                    Regex(
                        """(?:put|switch|turn) (?:it |me |$call )?(?:on|to) $speakerName|(?:(?:turn|switch|put|enable|use) )?(?:on )?$speakerName(?: on)?"""
                    ),
                Action.EARPIECE to
                    Regex(
                        """(?:turn |switch |take )?$speakerName off|(?:turn|switch|take) (?:it |$call )?off $speakerName|(?:switch to |use )(?:the )?earpiece|disable $speakerName"""
                    ),
                Action.MUTE to
                    Regex(
                        """mute(?: (?:$call|(?:the |my )?(?:mic|microphone)|me|it))?|turn off (?:the |my )?(?:mic|microphone)"""
                    ),
                Action.UNMUTE to
                    Regex(
                        """un ?mute(?: (?:$call|(?:the |my )?(?:mic|microphone)|me|it))?|turn on (?:the |my )?(?:mic|microphone)"""
                    ),
                Action.HOLD to
                    Regex("""hold(?: $call)?|(?:put|place) (?:it|them|him|her|$call) on hold"""),
                Action.RESUME to
                    Regex(
                        """resume $call|un ?hold(?: $call)?|take (?:it|them|him|her|$call) off hold"""
                    ),
            )
        private val digits = "zero one two three four five six seven eight nine".split(" ")

        private fun spokenNumber(raw: String): String? {
            MessageAddress.number(raw)?.let {
                return it
            }
            val words = raw.removePrefix("plus ").removePrefix("+").trim().split(' ')
            val value =
                StringBuilder(if (raw.startsWith("plus ") || raw.startsWith("+")) "+" else "")
            var times = 1
            for (word in words) {
                if (word == "double" || word == "triple") {
                    if (times != 1) return null
                    times = if (word == "double") 2 else 3
                    continue
                }
                val chunk =
                    when {
                        word == "oh" -> "0"
                        word in digits -> digits.indexOf(word).toString()
                        word.matches(Regex("[0-9]+")) -> word
                        else -> return null
                    }
                if (times != 1 && chunk.length != 1) return null
                value.append(chunk.repeat(times))
                times = 1
            }
            return if (times != 1) null else MessageAddress.number(value.toString())
        }

        fun parse(raw: String): PhoneCall? {
            val words =
                Commands.clean(raw)
                    .trimEnd('!', '.', '?')
                    .removePrefix("please ")
                    .removeSuffix(" please")
            if (open.matches(words)) return PhoneCall(Action.OPEN)
            controls
                .firstOrNull { it.second.matches(words) }
                ?.let {
                    return PhoneCall(it.first)
                }
            val speaker = speakerSuffix.find(words)
            val m =
                outgoing.matchEntire(words.take(speaker?.range?.first ?: words.length))
                    ?: return null
            val dial = m.groupValues[1] == "dial"
            if (dial && speaker != null) return null
            val to = m.groupValues[2].trim()
            val address =
                spokenNumber(to)
                    ?: to.takeIf {
                        it.matches(Regex("""[\p{L}][\p{L}\p{M} .’'-]{0,48}""")) &&
                            !unsafe.containsMatchIn(it) &&
                            FollowUp.validName(it) &&
                            it.split(" ").none { part ->
                                part in digits || part in setOf("double", "triple")
                            }
                    }
                    ?: return null
            return PhoneCall(if (dial) Action.DIAL else Action.CALL, address, speaker != null)
        }

        // Several OEMs host the in-call UI in a separate system package.
        fun systemCallUI(pm: android.content.pm.PackageManager, pkg: String): Boolean {
            val intent = Intent(android.telecom.InCallService.SERVICE_INTERFACE).setPackage(pkg)
            return pm.queryIntentServices(
                    intent,
                    android.content.pm.PackageManager.MATCH_SYSTEM_ONLY or
                        android.content.pm.PackageManager.GET_META_DATA,
                )
                .any {
                    val service = it.serviceInfo
                    service.packageName == pkg &&
                        service.permission == android.Manifest.permission.BIND_INCALL_SERVICE &&
                        service.metaData?.getBoolean(
                            android.telecom.TelecomManager.METADATA_IN_CALL_SERVICE_UI
                        ) == true
                }
        }

        fun intent(
            number: String? = null,
            place: Boolean = false,
            speaker: Boolean = false,
        ): Intent {
            require(!place || number != null)
            require(number == null || MessageAddress.number(number) == number)
            return Intent(
                    if (place) Intent.ACTION_CALL else Intent.ACTION_DIAL,
                    Uri.fromParts("tel", number.orEmpty(), null),
                )
                .apply {
                    if (place && speaker)
                        putExtra(
                            android.telecom.TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE,
                            true,
                        )
                }
        }
    }
}

/**
 * Only an unambiguous visible in-call row may be pressed. The toggle state is rechecked after the
 * tap.
 */
internal object CallControls {
    private val end =
        setOf(
            "end call",
            "hang up",
            "end phone call",
            "end voice call",
            "end video call",
            "disconnect call",
        )
    private val endIds =
        setOf("end_call_button", "incall_end_call", "end_call", "hangup_button", "voip_end_call")
    private val decline = setOf("decline", "reject", "decline call", "reject call", "dismiss call")
    private val answer =
        setOf("answer", "answer call", "accept", "accept call", "answer incoming call")
    private val speaker = setOf("speaker", "speakerphone", "speaker phone", "toggle speaker")
    private val mute = setOf("mute", "mute call", "mute microphone", "mute mic")
    private val hold = setOf("hold", "hold call", "put call on hold", "hold the call", "pause call")
    private val output =
        setOf(
            "audio output",
            "audio route",
            "select audio device",
            "audio",
            "handset earpiece",
            "bluetooth",
            "wired headset",
        )
    private val phone = setOf("earpiece", "phone", "handset earpiece", "phone earpiece")

    internal data class Button(
        val index: Int,
        val already: Boolean = false,
        val routes: Boolean = false,
    )

    private val Control.description
        get() = name.trimEnd('.', ' ').replace(", ", " ").replace(" is ", " ")

    private val Control.endCall
        get() = description in end || id in endIds

    fun button(page: Page, action: PhoneCall.Action): Button? {
        if (page.controls.any { it.editable }) return null
        val enabled = page.controls.filter { it.clickable }
        val incoming =
            page.controls.any {
                it.description in
                    setOf("incoming call", "incoming voice call", "incoming video call")
            }
        val ringing =
            enabled.any { it.description in answer && (it.description != "accept" || incoming) }
        val ongoing = enabled.any { it.endCall }
        if (action == PhoneCall.Action.DECLINE) {
            if (!ringing || ongoing) return null
            return page.uniqueRow { it.clickable && it.description in decline }?.let { Button(it) }
        }
        if (!ongoing || ringing) return null
        if (action == PhoneCall.Action.END) {
            val row = page.uniqueRow { it.clickable && it.endCall } ?: return null
            if (
                page.controls[row].id !in endIds &&
                    enabled.none {
                        it.description in mute ||
                            it.description in hold ||
                            it.description in speaker ||
                            it.description in
                                setOf("muted", "unmuted", "unmute", "resume call", "switch camera")
                    }
            )
                return null
            return Button(row)
        }
        val want =
            action in setOf(PhoneCall.Action.SPEAKER, PhoneCall.Action.HOLD, PhoneCall.Action.MUTE)
        fun state(c: Control): Boolean? {
            val parent = c.row?.let { page.controls.getOrNull(it) }
            val checked = c.checked ?: parent?.checked
            val selected = c.selected || parent?.selected == true
            return when (action) {
                PhoneCall.Action.SPEAKER,
                PhoneCall.Action.EARPIECE ->
                    when (c.description) {
                        "speaker off",
                        "speakerphone off",
                        "turn speaker on",
                        "turn on speaker",
                        "switch to speaker",
                        "enable speaker" -> false
                        "speaker on",
                        "speakerphone on",
                        "turn speaker off",
                        "turn off speaker",
                        "switch to earpiece",
                        "disable speaker" -> true
                        in speaker -> checked ?: selected.takeIf { it }
                        else -> null
                    }
                PhoneCall.Action.MUTE,
                PhoneCall.Action.UNMUTE ->
                    when (c.description) {
                        "muted",
                        "unmute",
                        "unmute mic",
                        "unmute microphone",
                        "unmute call",
                        "microphone muted",
                        "mute on",
                        "turn on microphone" -> true
                        "unmuted",
                        "microphone on",
                        "mute off",
                        "turn off microphone" -> false
                        in mute -> checked ?: selected
                        else -> null
                    }
                PhoneCall.Action.HOLD,
                PhoneCall.Action.RESUME ->
                    when (c.description) {
                        "resume",
                        "resume call",
                        "unhold",
                        "unhold call",
                        "take call off hold",
                        "hold on" -> true
                        in hold -> checked ?: selected
                        else -> null
                    }
                else -> null
            }
        }
        // An Android dialer can put “Muted” on the button and the fixed caption “Mute”
        // on its child. Prefer the state on the clickable parent.
        val rows =
            page.controls.indices.filter {
                page.controls[it].clickable && state(page.controls[it]) != null
            }
        if (
            rows.isEmpty() &&
                (action == PhoneCall.Action.SPEAKER || action == PhoneCall.Action.EARPIECE)
        ) {
            val route = page.uniqueRow { it.clickable && it.description in output } ?: return null
            return Button(route, routes = true)
        }
        val row = rows.map { page.controls[it].row ?: it }.distinct().singleOrNull() ?: return null
        val index = if (row in rows) row else rows.first()
        return Button(index, state(page.controls[index]) == want)
    }

    fun route(page: Page, action: PhoneCall.Action): Button? {
        if (page.controls.any { it.editable || it.endCall }) return null
        val loud = page.uniqueRow { it.clickable && it.description in speaker } ?: return null
        val handset = page.uniqueRow { it.clickable && it.description in phone } ?: return null
        if ((page.controls[loud].row ?: loud) == (page.controls[handset].row ?: handset))
            return null
        val index =
            when (action) {
                PhoneCall.Action.SPEAKER -> loud
                PhoneCall.Action.EARPIECE -> handset
                else -> return null
            }
        val control = page.controls[index]
        return Button(index, control.selected || control.checked == true)
    }
}
