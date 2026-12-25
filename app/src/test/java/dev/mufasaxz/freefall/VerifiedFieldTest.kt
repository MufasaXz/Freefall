package dev.mufasaxz.freefall

import android.app.AlertDialog
import android.graphics.Rect
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.inputmethod.EditorInfo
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
class VerifiedFieldTest {
    private val host = Robolectric.buildService(Screen::class.java)
    private lateinit var screen: Screen
    private lateinit var view: View
    private val sky
        get() = screen.application as Sky

    private var attempts = 0
    private var accept = true
    private var update = true
    private val clock
        get() = shadowOf(Looper.getMainLooper())

    @Before
    fun setup() {
        screen = host.create().get()
        sky.screen = screen
        view = View(screen)
    }

    @After
    fun stop() {
        sky.prefs.edit().remove("review").commit()
        host.destroy()
    }

    private fun page(textValue: String, type: Int = InputType.TYPE_CLASS_TEXT) {
        val root = Node(View(screen)).apply { packageName = "sample.notes" }
        val field =
            Node(view).apply {
                packageName = "sample.notes"
                text = textValue
                viewIdResourceName = "sample.notes:id/body"
                isVisibleToUser = true
                isEnabled = true
                isEditable = true
                isFocused = true
                inputType = type
                setBoundsInScreen(Rect(10, 10, 200, 60))
            }
        shadowOf(field).setRefreshReturnValue(true)
        shadowOf(field).setOnPerformActionListener { action, args ->
            if (action == Node.ACTION_SET_TEXT || action == Node.ACTION_PASTE) {
                attempts++
                if (update)
                    page(
                        if (action == Node.ACTION_PASTE) "clipboard"
                        else
                            args
                                .getCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE)
                                .toString()
                    )
            }
            accept
        }
        shadowOf(root).addChild(field)
        val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
        seal.invoke(root, true)
        seal.invoke(field, true)
        shadowOf(screen).setRootInActiveWindow(root)
    }

    private fun confirm() {
        assertTrue(sky.status, screen.reviewing)
        ShadowAlertDialog.getLatestAlertDialog()
            .getButton(AlertDialog.BUTTON_POSITIVE)
            .performClick()
        clock.idleFor(Duration.ofSeconds(2))
    }

    @Test
    fun verifiesDraftEvenIfTheAppReportsFailure() {
        page("")
        accept = false
        sky.engine.run("type Hello world")
        clock.idleFor(Duration.ofSeconds(1))
        assertEquals(sky.status, 1, attempts)
        assertEquals("Draft ready.", sky.status)
        assertEquals(ActionLog.Outcome.VERIFIED, sky.activityLog.items().first().outcome)
    }

    @Test
    fun neverRetriesAnAcceptedButMissingDraft() {
        page("")
        update = false
        sky.engine.run("type Hello world")
        clock.idleFor(Duration.ofSeconds(1))
        assertEquals(sky.status, 1, attempts)
        assertTrue(sky.status, sky.status.contains("couldn’t verify"))
    }

    @Test
    fun sameLengthEditDuringReviewIsNeverOverwritten() {
        sky.prefs.edit().putBoolean("review", true).commit()
        page("mine")
        sky.engine.run("type Hello world")
        page("ours")
        confirm()
        assertEquals(0, attempts)
        assertTrue(sky.status.contains("changed"))
    }

    @Test
    fun searchUsesTheKeyboardActionAndMultilineKeepsOrdinaryEnter() {
        assertTrue(
            KeyboardRequest.useEditorAction(
                EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            )
        )
        assertFalse(KeyboardRequest.useEditorAction(EditorInfo.IME_ACTION_NONE))
        assertFalse(KeyboardRequest.useEditorAction(EditorInfo.IME_ACTION_UNSPECIFIED))
        assertFalse(
            KeyboardRequest.useEditorAction(
                EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION
            )
        )
    }

    @Test
    fun enterWaitsForAnExactDraftAndTheOriginalEditor() {
        page("")
        update = false
        sky.engine.run("type hello and press enter")
        clock.idleFor(Duration.ofSeconds(1))
        assertEquals(1, attempts)
        assertTrue(sky.status, sky.status.contains("couldn’t verify"))

        sky.prefs.edit().putBoolean("review", true).commit()
        page("before")
        sky.engine.run("type hello and press enter")
        page("edited")
        confirm()
        assertEquals(1, attempts)
        assertTrue(sky.status, sky.status.contains("changed"))
    }

    @Test
    fun neverTypesIntoPasswordVariations() {
        page("", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        sky.engine.run("type Hello world")
        clock.idleFor(Duration.ofSeconds(1))
        assertEquals(0, attempts)
        assertFalse(screen.reviewing)
    }

    @Test
    fun pasteGoesAheadWithoutAPreviewWhenPreviewsAreOff() {
        page("")
        sky.engine.run("paste")
        clock.idleFor(Duration.ofSeconds(2))
        assertFalse(screen.reviewing)
        assertEquals(1, attempts)
    }

    @Test
    fun pasteRequiresReviewAndAnObservedChange() {
        sky.prefs.edit().putBoolean("review", true).commit()
        page("")
        sky.engine.run("paste")
        assertEquals(0, attempts)
        confirm()
        assertEquals(1, attempts)
        assertEquals(ActionLog.Outcome.CHANGED, sky.activityLog.items().first().outcome)
    }
}
