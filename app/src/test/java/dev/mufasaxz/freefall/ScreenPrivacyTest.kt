package dev.mufasaxz.freefall

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import dev.mufasaxz.freefall.control.PrivateApps
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ScreenPrivacyTest {
    private val sky get() = RuntimeEnvironment.getApplication() as Sky

    @Test
    fun scanOnlyWhenNeededAndFailClosedWhenAndroidCannotListWindows() {
        assertFalse(PrivateApps.hidden(sky, "app.a") { error("unexpected scan") })
        val selection = mutableSetOf("app.a", "app.b")
        PrivateApps.save(sky, selection)
        selection.clear()
        assertTrue(PrivateApps.hidden(sky, "app.a") { fail("should stop immediately"); emptyList() })
        assertTrue(PrivateApps.hidden(sky, "app.c") { throw SecurityException() })
        assertFalse(PrivateApps.hidden(sky, "app.c") { emptyList() })
        PrivateApps.save(sky, emptySet())
        assertFalse(PrivateApps.hidden(sky, "app.a") { error("unexpected scan") })
    }

    @Test
    fun settingsSearchMustBeAVisibleTrustedSystemComponentAndRemainPrivate() {
        val host = org.robolectric.Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val pkg = "com.android.settings.intelligence"
        val settings = "com.android.settings"
        val pm = shadowOf(sky.packageManager)
        val component = android.content.ComponentName(pkg, "Search")
        pm.addActivityIfNotPresent(component)
        val node = android.view.accessibility.AccessibilityNodeInfo.obtain().apply {
            packageName = pkg
            isVisibleToUser = true
        }
        node.javaClass.getMethod("setSealed", Boolean::class.javaPrimitiveType).invoke(node, true)
        shadowOf(screen).setRootInActiveWindow(node)
        try {
            assertNull(screen.settingsPanel(settings, search = true))
            val trusted = sky.packageManager.getPackageInfo(pkg, 0)
            val app = requireNotNull(trusted.applicationInfo)
            app.flags = app.flags or android.content.pm.ApplicationInfo.FLAG_SYSTEM
            pm.installPackage(trusted)
            assertNull(screen.root())
            assertNull(screen.settingsPanel(settings))
            assertNotNull(screen.settingsPanel(settings, search = true))
            PrivateApps.save(sky, setOf(settings))
            assertNull(screen.settingsPanel(settings, search = true))
            PrivateApps.save(sky, setOf(pkg))
            assertNull(screen.settingsPanel(settings, search = true))
        } finally {
            PrivateApps.save(sky, emptySet())
            host.destroy()
        }
    }

    @Test
    fun reportIsBoundedNewestFirstAndClearedOnScreenOff() {
        val log = sky.activityLog
        val start = SystemClock.elapsedRealtime()
        repeat(24) {
            log.record(ActionLog.Kind.TAP, ActionLog.Outcome.VERIFIED, start)
            SystemClock.sleep(3)
        }
        val entries = log.items()
        assertEquals(20, entries.size)
        assertTrue(entries.first().millis > entries.last().millis)
        sky.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(log.items().isEmpty())
    }
}
