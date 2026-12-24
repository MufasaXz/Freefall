package dev.mufasaxz.freefall

import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Whole requests against pages that behave the way messengers do: boxes are replaced, titles come last, dialogs ask again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MessengerFlowTest {
    private inner class Phone(val app: String) {
        private val host = Robolectric.buildService(Screen::class.java).create()
        val screen: Screen = host.get()
        val sky = (screen.application as Sky).also {
            it.screen = screen
            it.prefs.edit().putBoolean("review", false).commit()
        }
        private val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
        private val handler = Handler(Looper.getMainLooper())
        val sent = mutableListOf<String>()

        fun text(label: String, y: Int, id: String = "", x: Int = 20, wide: Int = 250, click: (() -> Unit)? = null): Node =
            Node.obtain().apply {
                packageName = app
                if (id.isNotEmpty()) viewIdResourceName = "$app:id/$id"
                text = label
                isEnabled = true
                isVisibleToUser = true
                isClickable = click != null
                setBoundsInScreen(Rect(x, y, x + wide, y + 60))
                shadowOf(this).setRefreshReturnValue(true)
                if (click != null)
                    shadowOf(this).setOnPerformActionListener { action, _ ->
                        if (action == Node.ACTION_CLICK) click()
                        action == Node.ACTION_CLICK
                    }
            }

        fun box(hint: String, value: String, y: Int, id: String = "", typed: (String) -> Unit): Node =
            text(value, y, id).apply {
                isEditable = true
                hintText = hint
                shadowOf(this).setOnPerformActionListener { action, args ->
                    if (action == Node.ACTION_SET_TEXT)
                        typed(args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString())
                    action == Node.ACTION_SET_TEXT
                }
            }

        fun show(vararg items: Node) {
            val root = text("", 0)
            items.forEach { shadowOf(root).addChild(it) }
            (items.toList() + root).forEach { seal.invoke(it, true) }
            shadowOf(screen).setRootInActiveWindow(root)
        }

        fun later(ms: Long, then: () -> Unit) = handler.postDelayed(then, ms)

        fun chat(name: String, hint: String, send: String, draft: String = "", titleId: String = "header_v2") {
            show(
                text(name, 0, titleId),
                box(hint, draft, 700, "entry_v2") { chat(name, hint, send, it, titleId) },
                *(if (draft.isEmpty()) arrayOf(text("Voice message", 700, "mic", 300, 50) {})
                else arrayOf(text(send, 700, "", 300, 50) {
                    sent += "$draft > $name"
                    chat(name, hint, send, "", titleId)
                })),
            )
        }

        fun run(seconds: Long = 25, block: Sky.() -> Unit) {
            try {
                sky.block()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
            } finally {
                host.destroy()
            }
        }
    }

    /** The search box becomes a new one, with a capital and a space, and results arrive late. */
    private fun Phone.home(search: String, people: String, messages: String, hint: String, send: String, stall: Boolean = false) {
        var stalled = stall
        fun results(typed: String) {
            val value = typed.replaceFirstChar { it.uppercase() } + " "
            val field = box(search, value, 30, "search_box_b") { fail("Typed twice") }
            show(field)
            later(900) {
                show(
                    box(search, value, 30, "search_box_b") { fail("Typed twice") },
                    text(people, 110),
                    text("Noor", 200, "people_title") { chat("Noor", hint, send) },
                    text(messages, 300),
                    text("Tara\nYou: call noor today", 400, "people_title") { fail("Wrong chat") },
                )
            }
        }
        fun field() = show(box(search, "", 30, "search_box_a") { typed -> later(400) { results(typed) } })
        show(text("Tara", 200, "people_title") { fail("Wrong chat") }, text(search, 30, "my_search_bar") {
            // The first press is lost while the page is still loading.
            if (stalled) stalled = false else field()
        })
    }

    @Test
    fun aMessageGetsThroughWhenTheSearchBoxIsReplaced() {
        val phone = Phone(Apps.WA)
        phone.home("Search", "People", "Messages", "Message", "Send")
        phone.run { engine.run("send see you at five to noor on whatsapp") }
        assertEquals(phone.sky.status, listOf("see you at five > Noor"), phone.sent)
    }

    @Test
    fun aMessageGetsThroughInOtherLanguages() {
        for (w in listOf(
            listOf("खोजें", "लोग", "मैसेज", "संदेश", "भेजें"),
            listOf("Buscar", "Personas", "Mensajes", "Mensaje", "Enviar"),
            listOf("Cari", "Orang", "Pesan", "Ketik pesan", "Kirim"),
            listOf("بحث", "أشخاص", "الرسائل", "اكتب رسالة", "إرسال"),
        )) {
            val phone = Phone(Apps.WA)
            phone.home(w[0], w[1], w[2], w[3], w[4])
            phone.run { engine.run("send see you at five to noor on whatsapp") }
            assertEquals("$w ${phone.sky.status}", listOf("see you at five > Noor"), phone.sent)
        }
    }

    @Test
    fun aLostPressIsTriedAgainWithoutSendingTwice() {
        val phone = Phone(Apps.WA)
        phone.home("Search", "People", "Messages", "Message", "Send", stall = true)
        phone.run(45) { engine.run("send see you at five to noor on whatsapp") }
        assertEquals(phone.sky.status, listOf("see you at five > Noor"), phone.sent)
    }

    /** Rows first, the title bar last, then “Send messages to …?”. */
    @Test
    fun aFileReachesAChannelThroughTheConfirmation() {
        val phone = Phone(Apps.TG)
        with(phone) {
            show(
                text("Saved Messages", 200) { fail("Wrong chat") },
                text("Channel. BUILDS. Received 8:03 PM. New version is up", 280) {
                    show(
                        text("Send messages", 300),
                        text("Send messages to BUILDS?", 360),
                        text("Cancel", 460, "", 20, 90) { fail("Cancelled") },
                        text("Send", 460, "", 200, 90) {
                            sent += "file > BUILDS"
                            chat("BUILDS", "Broadcast", "Send")
                        },
                    )
                },
                text("Group. Weekend Riders. Received 8:03 PM", 360) { fail("Wrong chat") },
                box("Search Chats", "", 90) { fail("No need to search") },
                text("Select Chat", 20),
            )
            run { engine.selectShareTarget(app, "builds channel", false, "notes.pdf") }
        }
        assertEquals(phone.sky.status, listOf("file > BUILDS"), phone.sent)
        assertTrue(phone.sky.status, phone.sky.status.startsWith("Sent"))
    }

    @Test
    fun anOldDraftIsNotSentAfterSharing() {
        val phone = Phone(Apps.TG)
        with(phone) {
            show(
                text("Channel. BUILDS. Received 8:03 PM", 280) { chat("BUILDS", "Message", "Send", "half written") },
                text("Select Chat", 20),
            )
            run { engine.selectShareTarget(app, "builds", false, "notes.pdf") }
        }
        assertEquals(emptyList<String>(), phone.sent)
    }

    @Test
    fun aSendButtonBesideEachNamePicksTheRightRow() {
        val phone = Phone("com.facebook.orca")
        with(phone) {
            fun rows(done: Boolean): Unit =
                show(
                    text("Send to", 20),
                    box("Search", "", 90) { fail("No need to search") },
                    text("Tara", 200),
                    text("Send", 200, "", 280, 60) { fail("Wrong person") },
                    text("Noor", 300),
                    text(if (done) "Sent" else "Send", 300, "", 280, 60) {
                        sent += "file > Noor"
                        rows(true)
                    },
                )
            rows(false)
            run { engine.selectShareTarget(app, "Noor", false, "notes.pdf") }
        }
        assertEquals(phone.sky.status, listOf("file > Noor"), phone.sent)
    }

    @Test
    fun aPickerWhoseArrowSaysSendStillShowsItsPreview() {
        val phone = Phone(Apps.WA)
        with(phone) {
            show(
                text("Send to…", 20),
                text("Search", 20, "", 280, 60) {},
                text("Tara", 200, "contactpicker_row_name") { fail("Wrong person") },
                text("Noor", 300, "contactpicker_row_name") {
                    show(
                        text("Send to…", 20),
                        text("Tara", 200, "contactpicker_row_name") {},
                        text("Noor", 700, "selected_contacts"),
                        text("Send", 700, "", 290, 50) {
                            show(
                                text("Noor", 20, "recipient_name"),
                                text("notes.pdf", 300, "document_name"),
                                box("Add a caption…", "", 600, "caption") {},
                                text("Send", 700, "send", 290, 50) {
                                    sent += "file > Noor"
                                    chat("Noor", "Message", "Send")
                                },
                            )
                        },
                    )
                },
            )
            run { engine.selectShareTarget(app, "Noor", false, "notes.pdf") }
        }
        assertEquals(phone.sky.status, listOf("file > Noor"), phone.sent)
    }
}
