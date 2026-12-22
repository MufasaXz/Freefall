package dev.mufasaxz.skydive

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
    ) {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        val clock = shadowOf(Looper.getMainLooper())
        var opened = 0
        var sent = 0
        var draft = ""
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
        fun thread() {
            val title = item(name, 0, "chat_title")
            if (readOnly) return page(title, item("Join channel", 700))
            val box =
                item(draft, 700, "entry").apply {
                    isEditable = true
                    hintText = if (searchFirst) "Broadcast" else "Message"
                }
            shadowOf(box).setOnPerformActionListener { action, args ->
                if (action == Node.ACTION_SET_TEXT) {
                    draft =
                        args.getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE).toString()
                    thread()
                }
                action == Node.ACTION_SET_TEXT
            }
            page(title, box, item("Send", 800) { sent++ })
        }
        try {
            val search =
                item("", 100, "search").apply {
                    isEditable = true
                    hintText = "Ask Meta AI or Search"
                }
            if (searchFirst) {
                shadowOf(search).setOnPerformActionListener { action, args ->
                    if (action == Node.ACTION_SET_TEXT) {
                        val typed =
                            args
                                .getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)
                                .toString()
                        assertEquals(name.lowercase(), typed.lowercase())
                        page(
                            item(typed, 50, "search").apply { isEditable = true },
                            item("Channel. $name, 500 subscribers", 400) {
                                opened++
                                thread()
                            },
                        )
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
            sky.engine.run(request)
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
            assertEquals(
                sky.status,
                if (readOnly) "" else if (searchFirst) "hey" else "hello",
                draft,
            )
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
    fun matchingWhatsAppTitleIsCheckedBeforeDrafting() =
        conversation(Apps.WA, "open whatsapp app and write hello to dani", "Daniel", true)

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
    fun noPostingInReadOnlyChannel() =
        conversation(
            Apps.TG,
            "open telegram and send hello message in Tides channel",
            "Tides",
            false,
            true,
        )
}
