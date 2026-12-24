package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pages laid out the way real messengers lay them out, in several languages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AnyMessengerTest {
    private fun label(text: String, id: String = "", top: Boolean = false, row: Int? = null) =
        Control(text, id, top, row = row)

    private fun button(text: String, id: String = "", top: Boolean = false, row: Int? = null) =
        Control(text, id, top, clickable = true, row = row)

    private fun box(hint: String, value: String = "", id: String = "", top: Boolean = false) =
        Control("", id, top, editable = true, value = value, clickable = true, hint = hint)

    private fun page(vararg c: Control) = Page(1, c.toList())

    @Test
    fun aRenamedOrCapitalisedSearchBoxStillCounts() {
        for (typed in listOf("Noor", "noor", " Noor ", "NOOR", "\u200eNoor")) {
            val p = page(box("Search…", typed, "search_input_layout_b", true), label("Noor", "people_row_title", row = 2))
            assertNotNull(typed, p.queryField("noor"))
        }
        assertNull(page(box("Search…", "Noora", "search", true)).queryField("noor"))
        // A message that happens to say the name is not a search.
        assertNull(page(box("Message", "noor", "entry")).queryField("noor"))
    }

    @Test
    fun aPersonIsFoundAboveTheirOwnMessages() {
        val p =
            page(
                box("Search…", "Noor", "search_src_text", true),
                label("People"),
                button("", "contact_row_container", row = 3),
                label("Noor", "people_row_title", row = 3),
                label("Messages"),
                button("", "contact_row_container", row = 5),
                label("Tara", "people_row_title", row = 5),
                label("You: call Noor today", "last_message", row = 5),
            )
        assertEquals("Noor", p.controls[requireNotNull(p.chatRow("noor"))].rowTitle)
    }

    @Test
    fun aPickerIsKnownWhereverItsTitleSits() {
        val rows =
            arrayOf(
                button("Saved Messages", row = 1),
                button("Channel. Builds. Received 8:03 PM", row = 2),
                button("Group. Weekend Riders. Received 8:03 PM", row = 3),
                box("Search Chats", top = true),
            )
        assertTrue(page(*rows, label("Select Chat", top = true)).recipientPicker())
        for (title in listOf("Send to…", "Forward to", "चैट चुनें", "Enviar a", "Enviar para", "Senden an", "Kirim ke", "Выберите чат", "إرسال إلى", "送信先", "发送给"))
            assertTrue(title, page(*rows, label(title, top = true)).recipientPicker())
        assertFalse(page(*rows).recipientPicker())
        assertTrue(page(*rows).likelyPicker())
        assertFalse(page(*rows, box("Message")).likelyPicker())
    }

    @Test
    fun aChannelIsTheChatItIsCalled() {
        assertEquals("Builds", Names.bare("Builds channel"))
        assertEquals("Builds", Names.bare("the Builds channel"))
        assertEquals("Weekend Riders", Names.bare("Weekend Riders group"))
        assertEquals("Noor", Names.bare("Noor"))
        assertEquals("Channel", Names.bare("Channel"))
        val p = page(button("Channel. Builds. Received 8:03 PM", row = 2), label("Select Chat", top = true))
        assertNotNull(p.visibleRecipient("builds"))
    }

    @Test
    fun aConfirmationIsAnsweredOnlyForTheRightChat() {
        fun ask(name: String) =
            page(label("Send messages"), label("Send messages to $name?"), button("Cancel"), button("Send"))
        assertEquals(3, ask("Builds").confirmSend("builds"))
        assertNull(ask("Old Builds 2").confirmSend("Noor"))
        assertNull(ask("Noora").confirmSend("Noor"))
        assertEquals(2, page(label("¿Enviar a Noor?"), button("Cancelar"), button("Enviar")).confirmSend("Noor"))
    }

    @Test
    fun aPreviewForSomeoneElseIsNeverSent() {
        fun preview(name: String) =
            page(label(name, "recipient_name", row = 1), box("Add a caption…", id = "caption"), button("Send", "send"))
        assertNotNull(preview("Noor").previewSend("Noor"))
        assertNull(preview("Tara").previewSend("Noor"))
    }

    @Test
    fun everydayWordsAreKnownInManyLanguages() {
        for (w in listOf("Search", "खोजें", "Buscar", "Pesquisar", "Rechercher", "Suchen", "Cari", "Поиск", "بحث", "検索", "검색", "搜索", "Tìm kiếm", "ค้นหา", "Ara"))
            assertTrue(w, Words.search(w))
        for (w in listOf("Send", "भेजें", "Enviar", "Envoyer", "Senden", "Kirim", "Отправить", "إرسال", "送信", "보내기", "发送", "Gửi", "ส่ง", "Gönder"))
            assertTrue(w, Words.send(w))
        for (w in listOf("Send money", "Voice message", "Pay", "Delete")) assertFalse(w, Words.send(w))
        assertTrue(Words.sendId("btn_send") && Words.sendId("send_button"))
        assertFalse(Words.sendId("send_payment") || Words.sendId("send_money") || Words.sendId("resend_code"))
        assertTrue(Words.dismiss("Not now"))
        for (w in listOf("Allow", "OK", "Continue", "Agree", "Update")) assertFalse(w, Words.dismiss(w))
    }

    @Test
    fun aSavedDraftIsNeverSentInPlaceOfAFile() {
        fun chat(draft: String) =
            page(label("Noor", "header_title", true), box("Message", draft, "entry"), button("Send", "send"))
        assertNotNull(chat("").chatSend("Noor"))
        assertNull(chat("not ready yet").chatSend("Noor"))
        assertNull(chat("").chatSend("Tara"))
    }

    @Test
    fun paymentsAndCommentsAreNotMessages() {
        assertFalse(button("Send", "send_money").sendLike)
        assertFalse(button("Send", "gift_send").sendLike)
        assertTrue(button("Enviar", "btn_send").sendLike)
        assertNull(page(label("Noor", "header_title", true), box("Write a comment")).field("Noor"))
    }
}
