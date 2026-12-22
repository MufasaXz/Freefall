package dev.mufasaxz.freefall

import android.graphics.Rect
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.time.Duration
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstagramTest {
    @Test
    fun spokenAndTypedUsernamesLaunchTheExactProfile() {
        for (text in
            listOf(
                "follow @Free_fall.dev on Instagram",
                "Open Insta and follow free underscore fall dot dev",
                "open Instagram and search for @free_fall.dev then follow them",
                "on instagram follow at free_fall.dev",
            )) {
            val profile = parse(text)
            assertTrue(profile.follow)
            assertEquals(Apps.INSTAGRAM, profile.intent().getPackage())
            assertEquals("https://www.instagram.com/free_fall.dev/", profile.intent().dataString)
        }
        assertFalse(parse("open instagram and open @free_fall.dev").follow)
        for (text in
            listOf(
                "don't follow blu on instagram",
                "follow everyone on insta",
                "follow me on ig",
                "follow @aaa/bbb on insta",
                "follow a..b on instagram",
                "follow blu and bob on insta",
                "open instagram and send hello to blu",
            )) assertNull(text, Instagram.parse(text))
    }

    private fun parse(text: String): Instagram {
        val input = Commands.request(ChatIntent.words(text))
        return requireNotNull(Instagram.parse(input)) { input }
    }

    @Test
    fun noFollowFromSimilarNamesSearchListsOrSuggestions() {
        val task = parse("follow blu on insta")
        val title = Control("Blu", "action_bar_title", true)
        val button = Control("Follow", "profile_header_follow_button", clickable = true)
        fun match(vararg fields: Control) = task.match(Page(1, fields.toList()))
        assertNull(match(title.copy(label = "blue"), button))
        assertNull(match(title, button, button))
        assertNull(match(title, button.copy(id = "suggested_follow_button")))
        assertNull(match(title, button, Control("Search", editable = true)))
        assertTrue(match(title, button.copy(label = "Requested"))!!.done)
    }

    @Test
    fun oneVerifiedTapInUnderASecondAndNeverUnfollow() {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        val clock = shadowOf(Looper.getMainLooper())
        var taps = 0
        fun node(label: String, id: String, y: Int) =
            Node.obtain().apply {
                packageName = Apps.INSTAGRAM
                text = label
                viewIdResourceName = "${Apps.INSTAGRAM}:id/$id"
                isVisibleToUser = true
                isEnabled = true
                setBoundsInScreen(Rect(10, y, 400, y + 40))
                shadowOf(this).setRefreshReturnValue(true)
            }
        fun profile(label: String) {
            val root = node("", "root", 0)
            val title = node("blu", "action_bar_title", 5)
            val button = node(label, "profile_header_follow_button", 388)
            button.isClickable = true
            shadowOf(button).setOnPerformActionListener { action, _ ->
                if (action == Node.ACTION_CLICK) {
                    taps++
                    profile("Following")
                }
                action == Node.ACTION_CLICK
            }
            shadowOf(root).addChild(title)
            shadowOf(root).addChild(button)
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            listOf(root, title, button).forEach { seal.invoke(it, true) }
            shadowOf(screen).setRootInActiveWindow(root)
        }
        profile("Follow")
        try {
            repeat(2) {
                val request =
                    CoroutineScope(Dispatchers.Main.immediate).async {
                        Navigation(screen, Apps.INSTAGRAM).follow(parse("follow blu on instagram"))
                    }
                clock.idleFor(Duration.ofMillis(950))
                assertTrue(request.isCompleted)
                assertEquals("Following @blu.", runBlocking { request.await() })
                assertEquals(1, taps)
            }
        } finally {
            host.destroy()
        }
    }
}
