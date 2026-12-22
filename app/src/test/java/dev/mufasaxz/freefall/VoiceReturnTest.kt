package dev.mufasaxz.freefall

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import org.robolectric.RuntimeEnvironment
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceReturnTest {
    private val sky
        get() = RuntimeEnvironment.getApplication() as Sky

    private fun configure(enabled: Boolean = true) {
        sky.prefs
            .edit()
            .clear()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", enabled)
            .apply()
        shadowOf(sky).grantPermissions(Manifest.permission.RECORD_AUDIO)
    }

    @Test
    fun permissionAndConsentRestoreVoiceAcrossRepeatedReturnsButExplicitStopWins() {
        configure()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val app = shadowOf(sky)
        repeat(3) {
            assertEquals("voice", app.nextStartedService?.action)
            host.get().restoreVoice()
            assertNull(app.nextStartedService)
            host.pause().stop().restart().start().resume()
        }
        assertEquals("voice", app.nextStartedService?.action)
        sky.stopListening()
        host.pause().stop().restart().start().resume()
        assertNull(app.nextStartedService)
        host.pause().stop().destroy()
    }

    @Test
    fun permissionAloneDoesNotStartAnOptedOutMicrophone() {
        configure(false)
        val host = Robolectric.buildActivity(Main::class.java).setup()
        assertNull(shadowOf(sky).nextStartedService)
        host.pause().stop().destroy()
    }

    @Test
    fun unlockAfterResumeRetriesTheMissedStart() {
        configure()
        val keyguard = shadowOf(sky.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager)
        keyguard.setIsDeviceLocked(true)
        val host = Robolectric.buildActivity(Main::class.java).setup()
        assertNull(shadowOf(sky).nextStartedService)
        keyguard.setIsDeviceLocked(false)
        host.get().onWindowFocusChanged(true)
        assertEquals("voice", shadowOf(sky).nextStartedService?.action)
        host.pause().stop().destroy()
    }

    @Test
    fun quickMicHandoffsKeepDistinctLeasesEvenWithSameWakeName() {
        val first = Session.WakeLease("Blu")
        val flow = kotlinx.coroutines.flow.MutableStateFlow(first)
        val resumed = Session.WakeLease("Blu")
        flow.value = resumed
        assertSame(resumed, flow.value)
        assertNotSame(first, flow.value)
    }
}
