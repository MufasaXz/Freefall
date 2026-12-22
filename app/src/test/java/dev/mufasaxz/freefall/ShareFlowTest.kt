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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareFlowTest {
    private fun share(preview: String, filtered: Boolean = false): Int {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        sky.prefs.edit().putBoolean("review", false).apply()
        val app = "test.unknown.chat"
        var selected = 0
        var sent = 0
        val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
        fun control(label: String, y: Int, id: String = "", click: (() -> Unit)? = null): Node =
            Node.obtain().apply {
                packageName = app
                if (id.isNotEmpty()) viewIdResourceName = "$app:id/$id"
                text = label
                isEnabled = true
                isVisibleToUser = true
                isClickable = click != null
                setBoundsInScreen(Rect(20, y, 510, y + 80))
                shadowOf(this).setRefreshReturnValue(true)
                if (click != null)
                    shadowOf(this).setOnPerformActionListener { action, _ ->
                        if (action == Node.ACTION_CLICK) click()
                        action == Node.ACTION_CLICK
                    }
            }

        fun show(vararg items: Node) {
            val root = control("", 0)
            items.forEach { shadowOf(root).addChild(it) }
            (items.toList() + root).forEach { seal.invoke(it, true) }
            shadowOf(screen).setRootInActiveWindow(root)
        }
        fun picker(y: Int, settled: Boolean) {
            show(
                control("Send to", 210),
                control("Isha M", 330) { fail("Wrong recipient") },
                control("Isha", y) {
                    assertTrue("The picker was still moving", settled)
                    selected++
                    show(
                        control("Isha", 235, "recipient_name"),
                        control(preview, 420, "document_name"),
                        control("Send file", 700) { sent++ },
                    )
                },
            )
        }
        try {
            if (filtered) {
                val query =
                    control("Isha", 30, "search_src_text").apply {
                        isEditable = true
                        isSelected = true
                    }
                val more =
                    control("Next", 910) {
                        show(
                            control("Isha", 205, "recipient_name"),
                            control(preview, 330, "document_name"),
                            control("Send", 790) { sent++ },
                        )
                    }
                show(
                    query,
                    control("Frequently contacted", 175),
                    control("ISHA", 270, "contactpicker_row_name") {
                        selected++
                        show(more)
                        Handler(Looper.getMainLooper())
                            .postDelayed(
                                { show(control("Isha", 685, "selected_contacts"), more) },
                                250L,
                            )
                    },
                    control("Other contacts", 406),
                    control("Isha Patel", 550, "contactpicker_row_name") { fail("Wrong result") },
                    control("Isha S", 700, "contactpicker_row_name") { fail("Wrong result") },
                )
            } else {
                picker(490, false)
                Handler(Looper.getMainLooper()).postDelayed({ picker(590, true) }, 65L)
            }
            sky.engine.selectShareTarget(app, "Isha", false, "Meeting notes.md")
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(12))
            assertEquals(sky.status, 1, selected)
            return sent
        } finally {
            host.destroy()
        }
    }

    @Test
    fun waitsForTheRecipientRowAndSendsOneVerifiedFile() {
        assertEquals(1, share("Meeting notes.md"))
    }

    @Test
    fun expandedSearchWaitsForTheSelectedContactBeforeNext() {
        assertEquals(1, share("Meeting notes.md", filtered = true))
    }

    @Test
    fun neverSendsADifferentDocument() {
        assertEquals(0, share("Private notes.md"))
    }
}
