package dev.mufasaxz.freefall

import android.app.AlertDialog
import android.graphics.Rect
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import dev.mufasaxz.freefall.control.PrivateApps
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NumberedControlsTest {
    private val host = Robolectric.buildService(Screen::class.java)
    private lateinit var screen: Screen
    private val sky
        get() = screen.application as Sky

    private val hits = mutableListOf<String>()
    private val clock
        get() = shadowOf(Looper.getMainLooper())

    private var pkg = "sample.player"

    @Before
    fun start() {
        screen = host.create().get()
        sky.screen = screen
    }

    @After
    fun stop() {
        host.destroy()
    }

    private fun button(name: String, y: Int, checked: Boolean = false) =
        Node(android.view.View(screen)).apply {
            packageName = pkg
            isVisibleToUser = true
            text = name
            isEnabled = true
            isClickable = true
            isCheckable = checked
            setBoundsInScreen(Rect(24, y, 200, y + 60))
            shadowOf(this).setRefreshReturnValue(true)
            shadowOf(this).setOnPerformActionListener { action, _ ->
                if (action == Node.ACTION_CLICK) hits.add(name)
                action == Node.ACTION_CLICK
            }
        }

    private fun page(vararg buttons: Node) {
        val root = button("", 0).apply { isClickable = false }
        buttons.forEach { shadowOf(root).addChild(it) }
        val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
        buttons.forEach { seal.invoke(it, true) }
        seal.invoke(root, true)
        shadowOf(screen).setRootInActiveWindow(root)
    }

    @Test
    fun parsesWholeCommandsOnly() {
        assertEquals(NumberCommand.Tap(23), NumberCommand.parse("Tap number twenty-three."))
        assertEquals(NumberCommand.Tap(10), NumberCommand.parse("Press #10"))
        assertEquals(NumberCommand.Show, NumberCommand.parse("Show controls"))
        assertEquals(NumberCommand.Hide, NumberCommand.parse("hide numbers"))
        listOf(
                "don't tap two",
                "show me numbers in this email",
                "tap 2x",
                "type 3",
                "tap -1",
                "tap three and send",
                "tap number 31",
            )
            .forEach { assertNull(it, NumberCommand.parse(it)) }
    }

    @Test
    fun spokenNumberFollowsSpatialOrderAndConsumesTheReference() {
        page(
            button("Library", 300),
            button("Inbox", 110),
            button("Back", 200),
            button("skip", 400).apply { isEnabled = false },
        )
        sky.engine.run("Hey Blu, show numbers")
        assertEquals(
            sky.status,
            listOf("Inbox", "Back", "Library"),
            screen.numbers?.entries?.map { it.label },
        )
        screen.feedback("Listening")
        screen.finishGlow()
        sky.engine.run("tap number three")
        assertEquals(sky.status, listOf("Library"), hits)
        assertNull(screen.numbers)
        sky.engine.run("tap number 3")
        assertEquals(1, hits.size)
    }

    @Test
    fun rejectsRearrangedButtonsAndSwitches() {
        page(button("Library", 150))
        sky.engine.run("show controls")
        assertNotNull(screen.numbers)
        page(button("Library", 300))
        sky.engine.run("tap one")
        assertTrue(hits.isEmpty())
        assertTrue(sky.status.contains("changed"))
        sky.engine.run("show controls")
        pkg = "sample.other"
        page(button("Library", 300))
        sky.engine.run("tap one")
        assertTrue(hits.isEmpty())
    }

    @Test
    fun confirmationChecksTheFreshScreenAndGuideNeverTaps() {
        page(button("Send", 200))
        sky.engine.run("show numbers")
        sky.engine.run("tap 1")
        assertTrue(screen.reviewing)
        assertTrue(hits.isEmpty())
        page(button("Delete", 200))
        ShadowAlertDialog.getLatestAlertDialog()
            .getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick()
        clock.idleFor(Duration.ofMillis(450))
        assertTrue(hits.isEmpty())
        sky.prefs.edit().putBoolean("guide", true).apply()
        page(button("Back", 200))
        sky.engine.run("show numbers")
        sky.engine.run("tap 1")
        assertTrue(sky.status.contains("Highlighted"))
        assertTrue(hits.isEmpty())
    }

    @Test
    fun reviewSwitchesAndDuplicateNamesButAllowClearOrdinaryTargets() {
        page(
            button("Albums", 100),
            button("Wi-Fi", 200, true),
            button("Inbox", 300),
            button("Inbox", 400),
        )
        val map = requireNotNull(NumberedControls.scan(screen))
        assertFalse(map.review(map.entries[0], false))
        assertTrue(map.review(map.entries[0], true))
        assertTrue(map.review(map.entries[1], false))
        assertTrue(map.review(map.entries[2], false))
        assertTrue(map.review(map.entries[3], false))
    }

    @Test
    fun privatePasswordAndProtectedAppsHaveNoNumbers() {
        page(button("Home", 200), button("Private", 300).apply { isPassword = true })
        assertEquals(0, screen.numberControls())
        PrivateApps.save(sky, setOf(pkg))
        page(button("Home", 200))
        assertEquals(0, screen.numberControls())
        pkg = "com.android.settings"
        page(button("Home", 200))
        assertEquals(0, screen.numberControls())
    }

    @Test
    fun hideScrollExpiryAndLockInvalidateTargets() {
        page(button("Inbox", 150))
        assertEquals(1, screen.numberControls())
        sky.engine.run("Hide numbers")
        assertNull(screen.numbers)
        assertEquals(1, screen.numberControls())
        screen.onAccessibilityEvent(
            AccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SCROLLED).apply { packageName = pkg }
        )
        assertNull(screen.numbers)
        assertEquals(1, screen.numberControls())
        clock.idleFor(Duration.ofMillis(NumberedControls.LIFETIME + 1))
        assertNull(screen.numbers)
        assertEquals(1, screen.numberControls())
        sky.engine.forgetOnLock()
        assertNull(screen.numbers)
    }
}
