package dev.mufasaxz.freefall

import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import dev.mufasaxz.freefall.control.CloudVoice
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepliesTest {
    @Test
    fun shorterRepliesAdaptAndPrivateReadoutsStayLocal() {
        assertTrue(ReplyTone.of("Where next?").pitch > ReplyTone.of("I can help.").pitch)
        assertTrue(ReplyTone.of("Done!").rate > 1f)
        assertEquals(1f, ReplyTone.of("The year is 2026.").rate, .05f)
        for (text in
            listOf(
                "Your OTP",
                "verify 123456",
                "go to https://example.org",
                "hello@example.org",
                "x".repeat(301),
                "<laugh>",
            )) assertFalse(text, ReplyTone.eligible(text))
        assertTrue(ReplyTone.eligible("I can guide you. Try asking me for the price."))
    }

    @Test
    fun googleOfflineIndianEnglishAndInterruptiblePlaybackWithoutAKey() {
        val app = RuntimeEnvironment.getApplication() as Sky
        app.prefs.edit().putBoolean("enIN", true).commit()
        val replies = Replies(app)
        val indian = Voice("localIN", Locale("en", "IN"), 300, 200, false, emptySet())
        ShadowTextToSpeech.addVoice(indian)
        ShadowTextToSpeech.addVoice(Voice("web", Locale("en", "IN"), 500, 100, true, emptySet()))
        ShadowTextToSpeech.addVoice(Voice("US", Locale.US, 500, 100, false, emptySet()))
        try {
            assertFalse(CloudVoice.enabled)
            replies.start()
            val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
            tts.onInitListener.onInit(TextToSpeech.SUCCESS)
            shadowOf(Looper.getMainLooper()).idle()
            replies.say("What can I do?", allowCloud = true)
            assertEquals(indian, tts.currentVoice)
            assertEquals("What can I do?", tts.lastSpokenText)
            replies.stop()
            assertTrue(tts.isStopped)
            assertFalse(replies.speaking)
        } finally {
            replies.shutdown()
        }
    }
}
