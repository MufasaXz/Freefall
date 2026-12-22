package dev.mufasaxz.freefall

import android.Manifest
import android.content.Intent
import android.graphics.Rect
import android.os.Looper
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityNodeInfo as Node
import dev.mufasaxz.freefall.PhoneCall.Action
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class PhoneCallTest {
    private fun parse(words: String) = PhoneCall.parse(Commands.request(ChatIntent.words(words)))

    @Test
    fun openPrepareAndPlaceAreDistinct() {
        for (text in
            listOf(
                "Hey Blu, open phone",
                "open the dialer",
                "Open the Phone app",
                "launch my dialler",
                "show dial pad",
            )) {
            assertEquals(text, PhoneCall(Action.OPEN), parse(text))
        }
        assertEquals(PhoneCall(Action.DIAL, "5550108"), parse("dial 555-0108"))
        assertEquals(PhoneCall(Action.CALL, "+919876543210"), parse("call +91 98765 43210"))
        assertEquals(
            PhoneCall(Action.CALL, "+919812330000"),
            parse("call plus nine one nine eight one two double three triple zero oh"),
        )
        assertEquals(
            PhoneCall(Action.CALL, "riya shah", true),
            parse("Open the phone and call Riya Shah and put it on speaker"),
        )
        assertEquals(PhoneCall(Action.CALL, "bhaiya", true), parse("call Bhaiya on speakerphone"))
        assertEquals(PhoneCall(Action.CALL, "mum"), parse("please call Mum on the phone"))
        assertEquals(PhoneCall(Action.DIAL, "raj"), parse("Can you open dialer then dial Raj?"))
    }

    @Test
    fun rejectMixedAndIndirectRequests() {
        for (text in
            listOf(
                "Don't call Riya",
                "ask me to call Riya",
                "call her",
                "call someone",
                "call me back",
                "dial *123#",
                "call 5550108,1",
                "call 5550108;2",
                "call 123",
                "dial plus one",
                "call double five Raj",
                "call 5550108 double",
                "call Riya or Priya",
                "call Riya then hang up",
                "call volume down",
                "call forwarding settings",
                "phone settings",
                "open phone settings",
                "resume music",
                "resume",
                "type decline call",
                "turn the music off",
                "dial 5550108 on speaker",
                "video call Rakesh on WhatsApp",
                "call Rakesh on WhatsApp",
                "call Rakesh via Telegram",
                "call Rakesh on Instagram",
                "call Mira in Signal",
                "send a message saying hang up",
            )) {
            assertNull(text, parse(text))
        }
        assertNotNull(WhatsAppCall.parse("call Rakesh on WhatsApp"))
    }

    @Test
    fun inCallUtterances() {
        for ((expected, texts) in
            mapOf(
                Action.DECLINE to
                    listOf(
                        "reject the call",
                        "decline incoming call",
                        "decline",
                        "decline this phone call",
                    ),
                Action.END to listOf("hang up", "end this call", "disconnect the call"),
                Action.SPEAKER to
                    listOf(
                        "put it on speaker",
                        "put the call on speaker",
                        "switch to speakerphone",
                        "speaker on",
                    ),
                Action.EARPIECE to
                    listOf("take it off speaker", "turn off the speaker", "speaker off"),
                Action.MUTE to listOf("mute", "mute me", "mute the call", "turn off my microphone"),
                Action.UNMUTE to listOf("unmute", "un mute my mic", "unmute me"),
                Action.HOLD to listOf("hold", "put the call on hold", "hold the call"),
                Action.RESUME to listOf("unhold", "resume the call", "take it off hold"),
            )) for (text in texts) assertEquals(text, expected, parse(text)?.action)
    }

    @Test
    fun declineAndHangUpNeverCrossCallStates() {
        val ringing = TelephonyManager.CALL_STATE_RINGING
        val active = TelephonyManager.CALL_STATE_OFFHOOK
        assertTrue(parse("decline call")!!.matchesState(ringing))
        assertFalse(parse("decline call")!!.matchesState(active))
        assertTrue(parse("hang up")!!.matchesState(active))
        assertFalse(parse("hang up")!!.matchesState(ringing))
        assertFalse(parse("hang up")!!.matchesState(TelephonyManager.CALL_STATE_IDLE))
        val incoming = Page(2, listOf(button("Answer"), button("Decline")))
        assertEquals(1, CallControls.button(incoming, Action.DECLINE)?.index)
        assertNull(CallControls.button(incoming, Action.END))
        assertNull(CallControls.button(Page(2, incoming.controls + end), Action.DECLINE))
        assertNull(CallControls.button(Page(2, listOf(button("Decline"))), Action.DECLINE))
        assertNull(
            CallControls.button(
                Page(2, listOf(button("Accept"), button("Decline"))),
                Action.DECLINE,
            )
        )
    }

    private fun button(label: String) = Control(label, clickable = true)

    private val end = button("End call").copy(id = "incall_end_call")

    @Test
    fun useAndroidCallStateOverStaticCaptionsAndDedupeRows() {
        fun page(state: String, title: String) =
            Page(4, listOf(end, button(state).copy(row = 1), button(title).copy(row = 1)))
        for ((action, state, title) in
            listOf(
                Triple(Action.SPEAKER, "Speaker, is on", "Speaker"),
                Triple(Action.MUTE, "Muted", "Mute"),
                Triple(Action.HOLD, "Resume call", "Hold"),
                Triple(Action.UNMUTE, "Unmuted", "Mute"),
                Triple(Action.RESUME, "Hold call", "Hold"),
                Triple(Action.EARPIECE, "Speaker, is Off", "Speaker"),
            )) {
            assertEquals(
                state,
                CallControls.Button(1, true),
                CallControls.button(page(state, title), action),
            )
        }
        val off = button("Speaker").copy(checked = false)
        val live = Page(2, listOf(end, off))
        assertEquals(CallControls.Button(1), CallControls.button(live, Action.SPEAKER))
        assertNull(CallControls.button(live, Action.DECLINE))
        assertNull(CallControls.button(Page(3, live.controls + off), Action.SPEAKER))
        assertNull(
            CallControls.button(
                Page(3, live.controls + Control("", editable = true)),
                Action.SPEAKER,
            )
        )
        assertNull(CallControls.button(Page(3, listOf(end, button("Speaker"))), Action.SPEAKER))
        assertNull(CallControls.button(Page(3, listOf(button("Mute"))), Action.MUTE))
    }

    @Test
    fun selectOnlyTheExplicitOutputInAnAudioChooser() {
        val chooser = Page(2, listOf(button("Bluetooth"), button("Phone"), button("Speaker")))
        assertEquals(
            CallControls.Button(1, routes = true),
            CallControls.button(Page(1, listOf(end, button("Audio output"))), Action.SPEAKER),
        )
        assertEquals(2, CallControls.route(chooser, Action.SPEAKER)?.index)
        assertEquals(1, CallControls.route(chooser, Action.EARPIECE)?.index)
        assertNull(
            CallControls.route(Page(3, chooser.controls + button("Speaker")), Action.SPEAKER)
        )
        assertNull(CallControls.route(Page(3, listOf(button("Speaker"))), Action.SPEAKER))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhoneCallDispatchTest {
    @Test
    fun onlyExplicitLocalCallsWithPermissionCanSkipTheDialer() {
        val session = Robolectric.buildService(Session::class.java).create()
        val sky = session.get().sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .putBoolean("review", false)
            .apply()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val app = shadowOf(sky)
        try {
            app.clearNextStartedActivities()
            sky.engine.run("Hey Blu, open phone")
            assertEquals(Intent.ACTION_DIAL, app.nextStartedActivity.action)
            sky.engine.run("dial 5550108")
            val intent = app.nextStartedActivity
            assertEquals(Intent.ACTION_DIAL, intent.action)
            assertEquals("5550108", intent.data?.schemeSpecificPart)
            app.grantPermissions(Manifest.permission.CALL_PHONE)
            sky.engine.run("call 5550108 on speaker")
            val call = app.nextStartedActivity
            assertEquals(Intent.ACTION_CALL, call.action)
            assertEquals("5550108", call.data?.schemeSpecificPart)
            assertTrue(
                call.getBooleanExtra(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, false)
            )
            sky.engine.run("call 5550108", source = "Phone 2")
            assertNull(app.nextStartedActivity)
            sky.engine.run("call 5550108", voiceFirst = "call 5550118")
            assertNull(app.nextStartedActivity)
            assertTrue(runCatching { PhoneCall.intent("*123#", true) }.isFailure)
        } finally {
            host.pause().stop().destroy()
            session.destroy()
        }
    }

    @Test
    fun repeatMuteDoesNotUnmuteAndLeavingCallCancelsPendingTap() {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", false).apply()
        val clock = shadowOf(Looper.getMainLooper())
        var taps = 0
        val makePage = { muted: Boolean ->
            fun node(label: String, index: Int): Node {
                val n =
                    Node.obtain().apply {
                        packageName = Apps.WA
                        contentDescription = label
                        isVisibleToUser = true
                        isEnabled = true
                        isClickable = index > 0
                        setBoundsInScreen(Rect(10, 40 + index * 120, 250, 120 + index * 120))
                    }
                shadowOf(n).setRefreshReturnValue(true)
                return n
            }
            val root = node("", 0)
            val mic = node(if (muted) "Muted" else "Unmuted", 1)
            val end = node("End call", 2)
            shadowOf(root).addChild(mic)
            shadowOf(root).addChild(end)
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            for (n in listOf(root, mic, end)) seal.invoke(n, true)
            shadowOf(screen).setRootInActiveWindow(root)
            mic
        }
        try {
            shadowOf(makePage(false)).setOnPerformActionListener { action, _ ->
                if (action == Node.ACTION_CLICK) {
                    taps++
                    makePage(true)
                }
                action == Node.ACTION_CLICK
            }
            sky.engine.run("mute the call")
            clock.idleFor(Duration.ofSeconds(1))
            assertEquals(1, taps)
            assertTrue(sky.status.contains("Done"))
            sky.engine.run("mute")
            clock.idleFor(Duration.ofSeconds(1))
            assertTrue(sky.status.contains("Already"))
            shadowOf(makePage(false)).setOnPerformActionListener { _, _ ->
                taps++
                true
            }
            sky.engine.run("mute")
            shadowOf(screen).setRootInActiveWindow(null)
            clock.idleFor(Duration.ofSeconds(8))
            assertEquals(1, taps)
        } finally {
            sky.engine.cancel()
            sky.screen = null
            host.destroy()
        }
    }
}
