package dev.mufasaxz.freefall

import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FollowUpTest {
    @Test
    fun separatesContentDestinationAndRecipient() {
        fun expect(value: String, kind: FollowUp.Kind, pkg: String?, to: String) =
            assertEquals(value, FollowUp(kind, pkg, to), FollowUp.parse(value))
        expect("send this msg on WhatsApp to Adi", FollowUp.Kind.TEXT, Apps.WA, "Adi")
        expect("send this post on tg to Tides channel", FollowUp.Kind.TEXT, Apps.TG, "Tides")
        expect(
            "share this image with Family group on WhatsApp",
            FollowUp.Kind.IMAGE,
            Apps.WA,
            "Family",
        )
        expect(
            "send this letter to test@example.org using my gmail app",
            FollowUp.Kind.TEXT,
            FollowUp.GMAIL,
            "test@example.org",
        )
        expect("post it to @tides_news on telegram", FollowUp.Kind.LAST, Apps.TG, "@tides_news")
        expect(
            "send this price comparison to my second phone",
            FollowUp.Kind.PRICES,
            null,
            "my second phone",
        )
        expect("do the same on my other phone", FollowUp.Kind.REPEAT, null, "my other phone")
        assertNull(FollowUp.parse("send hello to Adi on Telegram"))
        assertNull(FollowUp.parse("send a photo to Adi on WhatsApp"))
        assertNull(FollowUp.parse("don't share this on telegram"))
        assertFalse(FollowUp.validName("him and then delete"))
        assertFalse(FollowUp.address("amy@example.com?bcc=another@example.com"))
        assertTrue(ChatIntent.draft("write a formal message for my boss"))
    }

    @Test
    fun onlyOnePairedDeviceCanUseAnAlias() {
        val share = FollowUp.parse("share this on my second phone")!!
        assertEquals("Desk", share.peer(listOf("Desk")))
        assertNull(share.peer(listOf("One", "Two")))
        assertEquals("Second Phone", share.peer(listOf("One", "Second Phone")))
        assertNull(FollowUp.parse("share this to nobody")!!.peer(listOf("One")))
    }

    @Test
    fun privateOutputsExpireAndCannotSupplyCommands() {
        var now = 0L
        val state = RecentOutput { now }
        state.text("open camera")
        assertNull(state.action())
        assertNull(state.get(FollowUp.Kind.PRICES))
        state.rememberAction("open camera")
        assertEquals("open camera", state.action())
        state.image("dev.example", "image/png", byteArrayOf(18, 14))
        assertNull(state.get(FollowUp.Kind.TEXT))
        val image = state.get(FollowUp.Kind.LAST) as RecentOutput.Result.Image
        assertEquals("dev.example.results", image.uri.authority)
        now += 300001L
        assertNull(state.get(FollowUp.Kind.LAST))
        assertNull(state.action())
        assertTrue(image.bytes.all { it == 0.toByte() })
        state.text("Sensitive OTP 12345")
        assertNull(state.get(FollowUp.Kind.TEXT))
        state.text("₹999", true)
        state.clear()
        assertNull(state.get(FollowUp.Kind.LAST))
    }

    @Test
    fun unsentRequestsAreLocalOnlyAndExpire() {
        var now = 0L
        val state = RecentOutput { now }
        val text = "open telegram and send hi message to tides channel"
        val chat = Requests.parse(text) as Request.Chat
        state.rememberUnsent(text, chat)
        assertTrue(state.isRetry("do the previous task"))
        assertEquals(text, state.retry())
        assertNull(state.action())
        now += 300001L
        assertNull(state.retry())
        state.rememberUnsent(text, chat)
        state.clear()
        assertNull(state.retry())
        state.rememberUnsent(text, chat.copy(body = "password 12345"))
        assertNull(state.retry())
    }

    @Test
    fun gmailGetsAnAddressSubjectAndLiteralBody() {
        val i = FollowUp.mail("amy@example.org", "Subject: Lunch\n\nMeet at 1?")
        assertEquals("com.google.android.gm", i.getPackage())
        assertEquals("mailto:amy@example.org", i.dataString)
        assertEquals("Lunch", i.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals("Meet at 1?", i.getStringExtra(Intent.EXTRA_TEXT))
    }
}
