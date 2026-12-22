package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SendRequestTest {
    @Test
    fun shareGrantsAreTemporaryAndScopedToOneOriginal() {
        val uri = android.net.Uri.parse("content://org.telegram.messenger.provider/clip.mp4")
        val intent =
            android.content
                .Intent(android.content.Intent.ACTION_SEND)
                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
        assertNull(ShareReceiver.read(intent))
        intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(uri, ShareReceiver.read(intent))
        intent.clipData =
            android.content.ClipData.newRawUri(
                "other",
                android.net.Uri.parse("content://other/file"),
            )
        assertNull(ShareReceiver.read(intent))
        val sky = org.robolectric.RuntimeEnvironment.getApplication() as Sky
        assertFalse(sky.engine.receiveFile(Apps.TG, uri) { fail("Unsolicited file was accepted") })
        val video = Control("Video, 0:24", "video_thumbnail", clickable = true)
        assertTrue(VisibleFile.matches("video/*", video))
        assertFalse(VisibleFile.matches("image/*", video))
        assertFalse(
            VisibleFile.matches("*/*", Control("shirt.pdf", "message_text", clickable = true))
        )
        val rows = Page(1, listOf(video, video))
        assertNull(rows.uniqueRow { VisibleFile.matches("video/*", it) })
        val share = Control("Share", "action_share", top = true, clickable = true)
        assertEquals(0, VisibleFile.share(Page(1, listOf(share)), false))
        assertNull(VisibleFile.share(Page(1, listOf(share, share)), true))
        assertNull(VisibleFile.share(Page(1, listOf(share.copy(id = "message_text"))), true))
    }

    @Test
    fun explicitWhatsAppBodyKeepsRecipientSeparate() {
        val first = Requests.parse("send Hello through WhatsApp to contact Rakesh") as Request.Chat
        assertEquals(Apps.WA, first.pkg)
        assertEquals("Rakesh", first.recipient)
        assertEquals("Hello", first.body)
        val second = Requests.parse("send Hi to Rakesh through WhatsApp") as Request.Chat
        assertEquals("Rakesh", second.recipient)
        assertEquals("Hi", second.body)
    }

    @Test
    fun visibleItemsAndAppDestinations() {
        val file = requireNotNull(MediaShare.parse("select this file and share it to phone 3"))
        assertEquals("*/*", file.type)
        assertTrue(file.visible)
        assertEquals("phone 3", file.destination.to)
        assertNull(file.destination.app)
        val picture =
            requireNotNull(MediaShare.parse("share this pic through WhatsApp to contact Maya"))
        assertEquals(Apps.WA, picture.destination.app)
        assertEquals("Maya", picture.destination.to)
        assertEquals("image/*", picture.type)
        val video = requireNotNull(MediaShare.parse("send a video to both phones via Nearby Share"))
        assertFalse(video.visible)
        assertEquals("video/*", video.type)
        assertTrue(MediaShare.multiple(video.destination.to))
        assertEquals(
            "Ravi",
            MediaShare.parse("send this document to Ravi on Messages")?.destination?.to,
        )
        assertEquals(
            FollowUp.SMS,
            MediaShare.parse("send this document to Ravi on Messages")?.destination?.app,
        )
        assertNull(MediaShare.parse("don't send this photo to Phone 2"))
        assertNull(MediaShare.parse("write a letter asking him to share this photo to Phone 2"))
        assertEquals("Maya", FollowUp.parse("share through whatsapp to Maya")?.to)
        assertEquals(
            "Phone 3",
            MediaShare.parse("send this photo to Phone 3 on WhatsApp")?.destination?.to,
        )
        assertEquals(
            Apps.WA,
            MediaShare.parse("send this photo to Phone 3 on WhatsApp")?.destination?.app,
        )
    }

    @Test
    fun smsOnlyToOneNumberAndVerifiedDraft() {
        val phone = "+919812345678"
        val target = FollowUp.parse("send this through the messages app to this number $phone")
        assertEquals(FollowUp.SMS, target?.app)
        assertEquals(phone, target?.to)
        assertEquals("Maya" to "Hello", MessageAddress.draft("send Hello to Maya via SMS"))
        assertEquals(
            phone to "hello!",
            MessageAddress.draft("send a message to $phone saying hello!"),
        )
        assertNull(MessageAddress.draft("send this letter to Maya via SMS"))
        assertEquals(phone, MessageAddress.number("+91 98123-45678"))
        assertNull(MessageAddress.number("+12345678,12345678"))
        assertNull(MessageAddress.number("*12345678#"))
        val intent = MessageAddress.text("dev.messages", phone, "Hello")
        assertEquals("smsto", intent.data?.scheme)
        assertEquals(phone, intent.data?.schemeSpecificPart)
        assertEquals("Hello", intent.getStringExtra("sms_body"))
        val row = Control(phone, "conversation_title", top = true)
        val page =
            listOf(
                row,
                Control("Hello", "compose_message_text", editable = true, value = "Hello"),
                Control("Send", "send_button", clickable = true),
            )
        assertEquals(2, Page(1, page).smsSend(phone, "Hello"))
        assertNull(Page(1, page + row).smsSend(phone, "Hello"))
        assertNull(Page(1, page).smsSend(phone, "Hey"))
        assertNull(Page(1, page).smsSend("+919812345679", "Hello"))
    }
}
