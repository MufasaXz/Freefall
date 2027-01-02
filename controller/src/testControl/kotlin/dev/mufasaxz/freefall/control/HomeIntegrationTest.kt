package dev.mufasaxz.freefall.control

import android.speech.RecognizerIntent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HomeIntegrationTest {
    @Test fun androidsServiceIsNeverUsedInPlaceOfTheAppsRecognizer() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val before = LocalVoice.own
        try {
            LocalVoice.own = { null }
            val waiting = LocalVoice(context, network = true, backup = true)
            assertFalse("The languages are still missing", waiting.isAvailable())
            var error = ""
            waiting.start({}, { fail("Nobody listened") }) { error = it }
            assertEquals(context.getString(R.string.voice_error_engine), error)

            var listened = 0
            val engine = object : SpeechEngine {
                override fun listen(events: SpeechEngine.Events) { listened++; events.result(null) }
                override fun finish() = Unit
                override fun cancel() = Unit
            }
            LocalVoice.own = { engine }
            val voice = LocalVoice(context, network = true, backup = true)
            assertTrue(voice.isAvailable())
            voice.start({}, { fail("Nothing was said") }) { error = it }
            assertEquals("No other recognizer gets a second try", 1, listened)
            assertEquals(context.getString(R.string.voice_error_empty), error)
        } finally {
            LocalVoice.own = before
        }
    }

    @Test fun indianEnglishCarriesTheLocaleAndLocalBias() {
        val request = speechIntent("en-IN")
        assertEquals("en-IN", request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertTrue(request.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false))
        val terms = request.getStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS)!!
        assertTrue(terms.containsAll(listOf("PhonePe", "cricket", "Telegram", "draw on my screen")))
        assertNull(speechIntent("fr-FR").getStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS))
    }

    @Test fun networkRecognitionKeepsEnglishAndAllowsSpokenHindi() {
        val request = speechIntent("en-IN", true)
        assertFalse(request.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        assertEquals("en-IN", request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        assertEquals(listOf("en-IN", "hi-IN"), request.getStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES))
        assertEquals("gemini-flash", AgentRouterSetup.select(listOf("tts", "gemini-flash", "gpt-audio")))
        assertNull(AgentRouterSetup.select(listOf("gpt-audio", "imagen")))
    }

    @Test fun customHomeSketchUsesOnlyTheGoal() {
        val turn = AgentTurn("Draw a lighthouse", null, listOf("private action"),
            listOf("private app"), image = "private image", standalone = true,
            availableApps = listOf("private label"), artOnly = true)
        val message = turn.messages(ModelProvider.CHATGPT).toString()
        assertTrue(message.contains("Draw a lighthouse"))
        assertTrue(message.contains("Omit canvas IDs"))
        for (value in listOf("private action", "private app", "private image", "private label"))
            assertFalse(message.contains(value))
        assertTrue(parseAgentAction("""{"draw":[[4,2,8,8,90,90]]}""") is AgentAction.Draw)
        assertThrows(IllegalArgumentException::class.java) {
            parseAgentAction("""{"draw":[[4,2,8,8,101,90]]}""")
        }
    }
}
