package dev.mufasaxz.skydive

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.provider.Browser
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BrowserTaskTest {
    @Test
    fun recordedRequestsHandleSpokenWordOrderAndKeepAppsSeparate() {
        for (phrase in
            listOf(
                "please open Chrome, YouTube one tab and GitHub one another tab",
                "Open YouTube in one tab and GitHub in another tab",
                "Open Chrome and open YouTube and GitHub in separate tabs",
                "Open YouTube and Git Hub in Chrome",
                "Open Chrome, YouTube in one tab and GitHub in another",
            )) {
            assertEquals(phrase, "TABS,YOUTUBE,GITHUB", BrowserTask.parse(phrase)?.wireValue())
        }
        assertEquals(BrowserTask.Mode.OPEN, BrowserTask.parse("Please open Chrome.")?.mode)
        assertEquals(BrowserTask.Mode.HIDE, BrowserTask.parse("Please close the Chrome")?.mode)
        assertEquals(
            BrowserTask.Mode.RESTORE,
            BrowserTask.parse("Please open Chrome and retrieve all three tabs")?.mode,
        )
        for (phrase in listOf("Open Apple Music on my laptop", "On my PC, open Apple Music")) {
            assertEquals(
                BrowserTask(BrowserTask.Mode.MUSIC, laptop = true),
                BrowserTask.parse(phrase),
            )
        }
        assertTrue(Commands.immediate("open chrome"))
        assertFalse(Commands.immediate("open chrome on my laptop"))
        assertTrue(
            BrowserTask.parse("Open YouTube and GitHub in separate tabs on my laptop")!!.laptop
        )
        for (phrase in
            listOf(
                "don't open chrome",
                "open YouTube",
                "open apple music",
                "find email from Ravi in Chrome",
                "how do i open chrome",
                "open chrome and delete all tabs",
                "open chrome and send a message",
                "open chrome and go to file:///internal",
                "open chrome, YouTube and buy it",
                "open Chrome then open an unknown page",
                "open GitHub and Youtube and Google and Gmail and Maps in separate tabs",
            )) {
            assertNull(phrase, BrowserTask.parse(phrase))
        }
    }

    @Test
    fun separateTabsUseChromeDirectlyAndRestoreDoesNotDuplicateUrls() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        try {
            val pm = shadowOf(sky.packageManager)
            val component = ComponentName(BrowserTask.CHROME, "TestChrome")
            pm.addActivityIfNotPresent(component).exported = true
            pm.addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
            )
            pm.addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_VIEW).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addDataScheme("https")
                },
            )
            host.get().submitVoice("Hey Blu, open YouTube in one tab and GitHub in another tab")
            fun verifyTab(site: String) {
                val i = requireNotNull(shadowOf(sky).nextStartedActivity)
                assertEquals(site, i.data?.host)
                assertEquals(BrowserTask.CHROME, i.getPackage())
                assertTrue(i.getBooleanExtra(Browser.EXTRA_CREATE_NEW_TAB, false))
            }
            verifyTab("www.youtube.com")
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(390))
            verifyTab("github.com")
            sky.engine.run("open chrome and retrieve all three tabs")
            val restored = requireNotNull(shadowOf(sky).nextStartedActivity)
            assertEquals(Intent.ACTION_MAIN, restored.action)
            assertNull(restored.data)
            sky.engine.run("open chrome on my laptop")
            assertNull(shadowOf(sky).nextStartedActivity)
        } finally {
            host.pause().stop().destroy()
        }
    }
}
