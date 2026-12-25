package dev.mufasaxz.freefall.control

import android.content.Context
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenReaderChoiceTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun connect(key: String) {
        ModelSession.current = ModelSession(
            PlannerConfig(ModelProvider.NVIDIA.url, "example/model", key, provider = ModelProvider.NVIDIA), null)
    }

    @After fun clear() {
        ModelSession.current = null
        ModelSession.share(ScreenAccess.GOAL)
    }

    @Test fun agentModeIsOnUntilSomeoneTurnsItOffAndCoversLaterProviders() {
        assertTrue(context.agentMode)
        assertTrue(context.followUpVoiceEnabled)
        context.applyAgentMode()
        connect("local-test-key-one")
        assertTrue(context.screenReaderAllowed())
        assertFalse("Screenshots are a separate choice", context.agentVision)
        context.sharesScreenshots = true
        assertTrue(context.agentVision)
        context.agentMode = false
        assertFalse(context.agentScreenAccess)
        assertFalse(context.screenReaderAllowed())
        connect("local-test-key-two")
        assertFalse(context.screenReaderAllowed())
        context.agentMode = true
        assertTrue(context.screenReaderAllowed())
    }

    @Test fun theChoiceSurvivesARestartButNotAnotherKeyOrTurningItOff() {
        connect("local-test-key-one")
        assertFalse(context.screenReaderAllowed())
        context.agentScreenAccess = true
        connect("local-test-key-one")
        assertFalse(context.agentScreenAccess)
        assertTrue(context.screenReaderAllowed())
        connect("local-test-key-two")
        assertFalse(context.screenReaderAllowed())
        val kept = context.getSharedPreferences("control_options", Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse(kept, "local-test-key" in kept)
        connect("local-test-key-one")
        assertTrue(context.screenReaderAllowed())
        context.agentScreenAccess = false
        connect("local-test-key-one")
        assertFalse(context.screenReaderAllowed())
    }
}
