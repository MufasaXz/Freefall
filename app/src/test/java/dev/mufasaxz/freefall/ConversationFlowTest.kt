package dev.mufasaxz.freefall

import android.app.AlertDialog
import android.graphics.Rect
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
import org.robolectric.shadows.ShadowAlertDialog

/** Exercise the two recorded requests against simulated Android accessibility windows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ConversationFlowTest {
    private fun conversation(
        pkg: String,
        request: String,
        name: String,
        near: Boolean,
        readOnly: Boolean = false,
        searchFirst: Boolean = false,
        telegramWidgets: Boolean = false,
        existing: String = "",
        review: Boolean = true,
        spoken: String? = null,
        expectDirect: Boolean = false,
        previousReply: String? = null,
        retry: Boolean = false,
        expected: String? = null,
        moving: Boolean = false,
        previousChat: Boolean = false,
        resume: Boolean = false,
        missingSelection: Boolean = false,
        lateDraft: String? = null,
        clearPromptOnFocus: Boolean = false,
        searchText: String? = null,
        emptyField: (Node.() -> Unit)? = null,
    ) {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", review).apply()
        val clock = shadowOf(Looper.getMainLooper())
        var opened = 0
        var sent = 0
        var draft = existing
        var writes = 0
        fun item(label: String, y: Int, id: String = "", click: (() -> Unit)? = null): Node {
            val node =
                Node.obtain().apply {
                    packageName = pkg
                    text = label
                    viewIdResourceName = "$pkg:id/$id"
                    isVisibleToUser = true
                    isEnabled = true
                    isClickable = click != null
                    setBoundsInScreen(Rect(10, y + 5, 300, y + 60))
                }
            shadowOf(node).setRefreshReturnValue(true)
            if (click != null)
                shadowOf(node).setOnPerformActionListener { action, _ ->
                    if (action == Node.ACTION_CLICK) click()
                    action == Node.ACTION_CLICK
                }
            return node
        }
        fun page(vararg rows: Node) {
            val root = item("", 0)
            rows.forEach { shadowOf(root).addChild(it) }
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            for (node in rows.toList() + root) seal.invoke(node, true)
            shadowOf(screen).setRootInActiveWindow(root)
        }
        fun telegramEdit(value: String, placeholder: String, y: Int): Node =
            item(value.ifEmpty { placeholder }, y).apply {
                isEditable = true
                className = "android.widget.EditText"
                viewIdResourceName = null
                if (value.isNotEmpty()) hintText = placeholder
                if (!missingSelection || value.isNotEmpty())
                    setTextSelection(value.length, value.length)
            }
        var focused = false
        fun thread() {
            val title =
                if (telegramWidgets) item("$name, Verified\n2,500 subscribers", 0)
                else item(name, 0, "chat_title")
            if (readOnly) return page(title, item("Join channel", 700))
            val box =
                if (telegramWidgets) telegramEdit(draft, "Silent Broadcast", 700)
                else
                    item(draft, 700, "entry").apply {
                        isEditable = true
                        hintText = if (searchFirst) "Broadcast" else "Message"
                    }
            if (draft.isEmpty() && !focused) emptyField?.invoke(box)
            if (clearPromptOnFocus) {
                box.isFocused = focused
                box.addAction(Node.AccessibilityAction.ACTION_FOCUS)
            }
            shadowOf(box).setOnPerformActionListener { action, args ->
                if (clearPromptOnFocus && action == Node.ACTION_FOCUS) {
                    focused = true
                    thread()
                    return@setOnPerformActionListener true
                }
                if (action == Node.ACTION_SET_TEXT) {
                    writes++
                    draft =
                        args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString()
                    thread()
                }
                action == Node.ACTION_SET_TEXT
            }
            page(title, box, item("Send", 800) { sent++ })
            if (lateDraft != null && draft.isEmpty()) {
                android.os
                    .Handler(Looper.getMainLooper())
                    .postDelayed(
                        {
                            draft = lateDraft
                            thread()
                        },
                        65L,
                    )
            }
        }
        try {
            val search =
                if (telegramWidgets) telegramEdit("", "Search", 25)
                else
                    item("", 100, "search").apply {
                        isEditable = true
                        hintText = "Ask Meta AI or Search"
                    }
            var attempts = 0
            if (retry) {
                search.text = "Ask Meta AI or Search"
                search.isFocused = true
                search.setTextSelection(0, 0)
            }
            if (searchText != null) {
                // Some WhatsApp versions report the prompt as text, with no hint or caret.
                search.text = searchText
                search.hintText = null
                search.isFocused = true
                search.setTextSelection(-1, -1)
            }
            if (searchFirst) {
                shadowOf(search).setOnPerformActionListener { action, args ->
                    if (action == Node.ACTION_SET_TEXT) {
                        val typed =
                            args
                                .getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)
                                .toString()
                        assertEquals(name.lowercase(), typed.lowercase())
                        if (retry && attempts++ == 0) return@setOnPerformActionListener true
                        fun results() {
                            page(
                                if (telegramWidgets) telegramEdit(typed, "Search", 25)
                                else item(typed, 50, "search").apply { isEditable = true },
                                item(
                                    if (telegramWidgets) "$name, @tides_post, 2,500 subscribers"
                                    else "Channel. $name, 500 subscribers",
                                    400,
                                ) {
                                    opened++
                                    thread()
                                },
                            )
                        }
                        if (telegramWidgets) {
                            page(
                                telegramEdit(typed, "Search", 25),
                                item("${name}s, 2 members", 400) {
                                    fail("Tapped a near match before exact results arrived")
                                },
                            )
                            android.os
                                .Handler(Looper.getMainLooper())
                                .postDelayed({ results() }, 2000)
                        } else results()
                    }
                    action == Node.ACTION_SET_TEXT
                }
                page(item("Search", 0) { page(search) })
            } else
                page(
                    search,
                    item(
                        if (pkg == Apps.TG) "Channel. $name, 500 subscribers" else name,
                        400,
                        "contact_name",
                    ) {
                        opened++
                        thread()
                    },
                )
            fun list(y: Int) {
                page(
                    item("Other", 200, "contact_name") { fail("Wrong row") },
                    item(name, y, "contact_name") {
                        opened++
                        thread()
                    },
                )
            }
            if (moving) android.os.Handler(Looper.getMainLooper()).postDelayed({ list(535) }, 65L)
            if (previousChat)
                page(
                    item("Back", 0) { list(400) },
                    item("Other", 0, "chat_title"),
                    item("", 700, "entry").apply {
                        isEditable = true
                        hintText = "Message"
                    },
                )
            if (previousReply != null) sky.recent.text(previousReply)
            if (resume) sky.recent.rememberUnsent(request, Requests.parse(request) as Request.Chat)
            sky.engine.run(if (resume) "do the previous task" else request, voiceFirst = spoken)
            clock.idleFor(Duration.ofSeconds(8))
            if (near) {
                assertTrue(sky.status, screen.reviewing)
                assertEquals(0, opened)
                ShadowAlertDialog.getLatestAlertDialog()
                    .getButton(AlertDialog.BUTTON_POSITIVE)
                    .performClick()
                clock.idleFor(Duration.ofSeconds(4))
            }
            assertEquals(sky.status, 1, opened)
            if (existing.isNotBlank() || lateDraft != null) {
                assertEquals(sky.status, 0, writes)
                assertEquals(lateDraft ?: existing, draft)
                if (expected == null) {
                    assertEquals(0, sent)
                    assertFalse(screen.reviewing)
                    return
                }
            }
            assertEquals(
                sky.status,
                if (expected != null) expected
                else if (readOnly) ""
                else if (previousReply != null) previousReply
                else if (searchFirst) "hey" else if (spoken != null) "Hello" else "hello",
                draft,
            )
            if (expectDirect) {
                assertEquals(sky.status, 1, sent)
                assertFalse(screen.reviewing)
                assertNull(sky.recent.retry())
                return
            }
            assertEquals(0, sent)
            if (readOnly) assertTrue(sky.status, sky.status.contains("read-only"))
            else assertEquals(sky.status, !near, screen.reviewing)
            if (searchFirst) {
                ShadowAlertDialog.getLatestAlertDialog()
                    .getButton(AlertDialog.BUTTON_POSITIVE)
                    .performClick()
                clock.idleFor(Duration.ofSeconds(6))
                assertEquals(sky.status, 1, sent)
            }
        } finally {
            host.destroy()
        }
    }

    @Test
    fun keyboardEntersOnlyVerifiedTextOnce() {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", false).apply()
        try {
            val box =
                Node.obtain().apply {
                    packageName = "example.notes"
                    isVisibleToUser = true
                    isEnabled = true
                    isEditable = true
                    isFocused = true
                    setBoundsInScreen(Rect(8, 30, 510, 121))
                    addAction(Node.AccessibilityAction.ACTION_IME_ENTER)
                }
            shadowOf(box).setRefreshReturnValue(true)
            var submitted = 0
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            shadowOf(box).setOnPerformActionListener { action, args ->
                if (action == Node.ACTION_SET_TEXT) {
                    seal.invoke(box, false)
                    box.text = args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)
                    seal.invoke(box, true)
                }
                if (action == Node.AccessibilityAction.ACTION_IME_ENTER.id) submitted++
                true
            }
            seal.invoke(box, true)
            shadowOf(screen).setRootInActiveWindow(box)
            val floating = requireNotNull(dev.mufasaxz.freefall.control.BluControl.localRequest)
            assertTrue(
                floating("Hey Blu, please type on the keyboard hello Blu and press Enter.", true)
            )
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertEquals(sky.status, "hello Blu", box.text.toString())
            assertEquals(sky.status, 1, submitted)
            sky.engine.run("press enter")
            assertEquals(2, submitted)
            assertTrue(floating("Hey Blu, hit the return key on the keyboard", true))
            assertEquals(3, submitted)
            assertEquals(
                "Pixel 10",
                KeyboardRequest.text("type \"Pixel 10\", then hit Enter on the keyboard"),
            )
            assertNull(KeyboardRequest.text("type hello, don't ever press Enter"))
            assertNull(KeyboardRequest.text("type hello and do not press enter"))
        } finally {
            host.destroy()
        }
    }

    @Test
    fun noSelectionOnAFocusedTelegramChannelIsNotADraft() =
        conversation(
            Apps.TG,
            "open telegram and send hello to Studio channel",
            "Studio",
            false,
            telegramWidgets = true,
            review = false,
            expectDirect = true,
            missingSelection = true,
            emptyField = {
                isFocused = true
                text = "\u200eSilent Broadcast\u200f"
            },
        )

    @Test
    fun telegramResourceIdAndEllipsisDoNotTurnBroadcastIntoADraft() =
        conversation(
            Apps.TG,
            "open telegram and send hello to Music channel",
            "Music",
            false,
            telegramWidgets = true,
            review = false,
            expectDirect = true,
            emptyField = {
                viewIdResourceName = "${Apps.TG}:id/message_edit_text"
                text = "Broadcast…"
                setTextSelection(0, 0)
            },
        )

    @Test
    fun whatsappEntryWithAnUnflaggedHintIsEmpty() =
        conversation(
            Apps.WA,
            "open whatsapp and send hello to Kiran",
            "Kiran",
            false,
            review = false,
            expectDirect = true,
            emptyField = {
                hintText = null
                text = "Type a message…"
                setTextSelection(0, 0)
            },
        )

    @Test
    @Config(sdk = [32])
    fun aPlaceholderClearedByFocusWorksWithoutKeyboardAccess() =
        conversation(
            Apps.WA,
            "open whatsapp and send hello to Neha",
            "Neha",
            false,
            review = false,
            expectDirect = true,
            clearPromptOnFocus = true,
            emptyField = { text = "Message" },
        )

    @Test
    fun whatsappBusinessIgnoresOnlyInvisiblePadding() =
        conversation(
            Apps.BUSINESS,
            "open whatsapp business and send hello to Arun",
            "Arun",
            false,
            review = false,
            expectDirect = true,
            emptyField = { text = " \u200b\u200e\u00a0" },
        )

    @Test
    fun aRealMessageNamedLikeAWhatsappPromptIsLeftAlone() =
        conversation(
            Apps.WA,
            "open whatsapp and send hello to Kiran",
            "Kiran",
            false,
            review = false,
            existing = "Message",
        )

    @Test
    fun requestedChannelPostAlreadyInDraftIsSentOnceWithoutRewriting() =
        conversation(
            Apps.TG,
            "open telegram and send hi message to tides channel",
            "Tides",
            false,
            telegramWidgets = true,
            existing = "hi",
            review = false,
            expectDirect = true,
            expected = "hi",
            resume = true,
        )

    @Test
    fun reviewStillAppliesWhenTheDraftMatches() =
        conversation(
            Apps.TG,
            "open telegram and send hi message to tides channel",
            "Tides",
            false,
            searchFirst = true,
            telegramWidgets = true,
            existing = "hi",
            expected = "hi",
        )

    @Test
    fun unfocusedTelegramComposerHasNoSelection() =
        conversation(
            Apps.TG,
            "open telegram and send hi message to tides channel",
            "Tides",
            false,
            telegramWidgets = true,
            missingSelection = true,
            review = false,
            expectDirect = true,
            expected = "hi",
        )

    @Test
    fun restoredWhatsappDraftDuringNavigationIsNotTypedTwice() =
        conversation(
            Apps.WA,
            "open whatsapp and send hello message to Daniel",
            "Daniel",
            false,
            lateDraft = "hello",
            review = false,
            expectDirect = true,
            expected = "hello",
        )

    @Test
    fun aDifferentDraftIsNeverAccidentallySent() =
        conversation(
            Apps.WA,
            "open whatsapp and send hello message to Daniel",
            "Daniel",
            false,
            existing = "hello John",
            review = false,
        )

    @Test
    fun movedRowIsReacquiredByName() =
        conversation(
            Apps.WA,
            "open whatsapp and send hii message to daniel",
            "Daniel",
            false,
            review = false,
            expectDirect = true,
            expected = "hii",
            moving = true,
        )

    @Test
    fun previousTaskReturnsToTelegramList() =
        conversation(
            Apps.TG,
            "open telegram and send hi message to tides channel",
            "TIDES",
            false,
            review = false,
            expectDirect = true,
            expected = "hi",
            previousChat = true,
            resume = true,
        )

    @Test
    fun explicitPostInWritableChannel() =
        conversation(
            Apps.TG,
            "open telegram and post hello to tides channel",
            "TIDES",
            false,
            review = false,
            expectDirect = true,
            expected = "hello",
        )

    @Test
    fun browserReceivesTheActualQuery() {
        for (request in
            listOf(
                "search on web for C++ & kotlin",
                "open Google and search C++ & kotlin",
                "search for C++ & kotlin on google",
            )) {
            val uri = requireNotNull(WebQuery.parse(request)).intent().data!!
            assertEquals("C++ & kotlin", uri.getQueryParameter("q"))
            assertEquals("www.google.com", uri.host)
        }
        assertNull(WebQuery.parse("search for apples on google and open first result"))
    }

    @Test
    fun whatsappRecoversFromAnUnchangedFocusedSearchFieldAndSharesTheLastReply() =
        conversation(
            Apps.WA,
            "send this mesaage to daniel on whats",
            "Daniel",
            false,
            searchFirst = true,
            previousReply = "Some highly competitive exams include the Gaokao and JEE Advanced.",
            review = false,
            expectDirect = true,
            retry = true,
        )

    @Test
    fun whatsappSearchPromptWithNoCaretIsNotMistakenForText() =
        conversation(
            Apps.WA,
            "send hello message to Kabir on whatsapp",
            "Kabir",
            false,
            searchFirst = true,
            review = false,
            expected = "hello",
            expectDirect = true,
            searchText = "Ask Meta AI or Search",
        )

    @Test
    fun anOldSearchIsReplacedInsteadOfStopping() =
        conversation(
            Apps.WA,
            "send hello message to Farah Khan on whatsapp",
            "Farah Khan",
            false,
            searchFirst = true,
            review = false,
            expected = "hello",
            expectDirect = true,
            searchText = "someone else",
        )

    @Test
    fun sharesPreviousReplyInAChannel() =
        conversation(
            Apps.TG,
            "send this message on Tides channel on Telegram",
            "Tides",
            false,
            searchFirst = true,
            telegramWidgets = true,
            previousReply = "Here are some exams.",
            review = false,
            expectDirect = true,
        )

    @Test
    fun matchingWhatsAppTitleIsCheckedBeforeDrafting() =
        conversation(Apps.WA, "open whatsapp app and write hello to dani", "Daniel", true)

    @Test
    fun clearNamedSendCanFinishHandsFree() {
        val request = "open telegram and send hello message in Tides channel"
        conversation(
            Apps.TG,
            request,
            "Tides",
            false,
            review = false,
            spoken = request,
            expectDirect = true,
        )
    }

    @Test
    fun sayingHiSendsWithoutAPreviewWhenPreviewsAreOff() {
        val request = "open telegram and say hello to Tides"
        conversation(Apps.TG, request, "Tides", false, review = false, spoken = request, expectDirect = true)
    }

    @Test
    fun conflictingWordsStillRequireReview() {
        conversation(
            Apps.TG,
            "open telegram and send hello message in Tides channel",
            "Tides",
            false,
            review = false,
            spoken = "open telegram and send goodbye message in Tides channel",
        )
    }

    @Test
    fun telegramEntersChannelThenReviewsMessage() =
        conversation(Apps.TG, "open telegram and send hello message in Tides channel", "Tides", false)

    @Test
    fun openThenWriteThenSendUsesSearchAndOneSimulatedSend() =
        conversation(
            Apps.TG,
            "open telegram , open tides channel and send write hey and send iy",
            "Tides",
            false,
            searchFirst = true,
        )

    @Test
    fun exactChannelWinsOverEarlyNearMatchWithTelegramCustomHintText() =
        conversation(
            Apps.TG,
            "open telegram , open tides channel and send write hey and send iy",
            "Tides",
            false,
            searchFirst = true,
            telegramWidgets = true,
        )

    @Test
    fun doNotOverwriteADraftIdenticalToAPlaceholder() =
        conversation(
            Apps.TG,
            "open telegram , open tides channel and send write hey and send iy",
            "Tides",
            false,
            searchFirst = true,
            telegramWidgets = true,
            existing = "Silent Broadcast",
        )

    @Test
    fun noPostingInReadOnlyChannel() =
        conversation(
            Apps.TG,
            "open telegram and send hello message in Tides channel",
            "Tides",
            false,
            true,
        )
}
