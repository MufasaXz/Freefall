package dev.mufasaxz.freefall

import android.view.View
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class VoiceChoiceTest {
    private fun all(v: View): Sequence<View> = sequence {
        yield(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) yieldAll(all(v.getChildAt(i)))
    }

    @org.junit.After
    fun restore() = (RuntimeEnvironment.getApplication() as Sky).become(Persona.BLU)

    @Test
    fun choosingUltronChangesTheVoiceTheColoursAndTheName() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs.edit().clear().putBoolean("metBlu9", true).putBoolean("setup", true).putBoolean("handsFree", false).commit()
        assertFalse(sky.ultron)
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val ui = host.get()
        Main::class.java.getDeclaredMethod("showPage", String::class.java).apply { isAccessible = true }.invoke(ui, "settings")
        all(ui.window.decorView).filterIsInstance<CharacterPicker>().single().getChildAt(1).performClick()
        assertTrue(sky.ultron)
        assertEquals(Palette.ULTRON, sky.palette())
        assertTrue(dev.mufasaxz.freefall.control.NeuralCore.chosen)
        assertEquals("Ultron can help. Say “Blu” or Hey Blu.", sky.named("Blu can help. Say “Blu” or Hey Blu."))
        sky.become(Persona.BLU)
        assertEquals("Blu can help.", sky.named("Blu can help."))
    }

    @Test
    fun anOlderVoiceChoiceFallsBackToBlu() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        for (old in listOf("boy", "butler")) {
            sky.prefs.edit().putString("voice", old).commit()
            assertEquals("cute", sky.voice)
            assertNotEquals(Palette.ULTRON, sky.palette())
        }
    }

    @Test
    fun theMetalEffectAddsDepthWithoutClippingOrNoise() {
        val rate = 24000
        val tone = FloatArray(rate) { .4f * kotlin.math.sin(2 * Math.PI * 180 * it / rate).toFloat() }
        val out = MetalVoice.apply(tone, rate)
        assertEquals(tone.size, out.size)
        assertEquals(.9f, out.maxOf { kotlin.math.abs(it) }, .001f)
        assertTrue(out.all { it.isFinite() })
        assertTrue(MetalVoice.apply(FloatArray(4800), rate).all { it == 0f })
    }

    @Test
    fun aGeneratedVoiceGetsTheSoundOfTheFilm() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        val rate = 24000
        fun tone(hz: Int, level: Float) = FloatArray(rate) { level * kotlin.math.sin(2 * Math.PI * hz * it / rate).toFloat() }
        fun level(x: FloatArray, from: Int, to: Int): Float {
            var sum = 0.0
            for (i in from until to) sum += x[i] * x[i]
            return kotlin.math.sqrt(sum / (to - from)).toFloat()
        }
        val room = StudioVoice.room(sky)
        assertEquals(1f, room.fold(0f) { sum, v -> sum + v * v }, .001f)
        // A quiet and a loud recording come out equally loud.
        val quiet = StudioVoice.apply(tone(400, .1f), rate, null)
        val loud = StudioVoice.apply(tone(400, .8f), rate, null)
        assertEquals(2 * rate, quiet.size)
        assertEquals(level(loud, 9600, 38400), level(quiet, 9600, 38400), .01f)
        // Blu loses the rumble and nothing else.
        assertTrue(level(StudioVoice.apply(tone(40, .4f), rate, null), 9600, 38400) < .2f * level(loud, 9600, 38400))
        // Ultron’s room rings on after the last word and then fades to nothing.
        val ultron = StudioVoice.apply(tone(120, .4f), rate, room)
        assertTrue(ultron.size > 2 * rate)
        assertTrue(level(ultron, 2 * rate, 2 * rate + 4800) > .002f)
        assertEquals(0f, ultron.last(), .0001f)
        assertTrue(ultron.all { it.isFinite() && kotlin.math.abs(it) <= 1f })
        assertTrue(StudioVoice.apply(FloatArray(4800), rate, room).all { it == 0f })
    }

    @Test
    fun aNaturalLineKeepsItsSpeed() {
        fun line(seconds: Float) = FloatArray((24000 * seconds).toInt()) { .3f * kotlin.math.sin(it * .05f) }
        val words = "I can open apps, send messages and play music."
        val beats = Pace.syllables(words)
        assertEquals(1f, Pace.steady(words, line(beats / Pace.BLU_FILM), 24000, Pace.BLU_FILM))
        assertEquals(1f, Pace.steady(words, line(beats / 5f), 24000, Pace.BLU_FILM))
        assertTrue(Pace.steady(words, line(beats / 7f), 24000, Pace.BLU_FILM) < .78f)
    }

    @Test
    fun theSpeechFileIsReadWhateverItsHeaderHolds() {
        val file = java.io.File.createTempFile("voice", ".wav")
        val data = java.nio.ByteBuffer.allocate(60).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(52).put("WAVE".toByteArray())
        data.put("LIST".toByteArray()).putInt(4).putInt(0)
        data.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(22050).putInt(44100).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(4).putShort(16384).putShort(-16384)
        file.writeBytes(data.array().copyOf(data.position()))
        val (samples, rate) = MetalVoice.read(file)
        assertEquals(22050, rate)
        assertArrayEquals(floatArrayOf(.5f, -.5f), samples, 0f)
        file.delete()
    }

    @Test
    fun everyFixedLineIsRecordedInEveryVoice() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        val lines =
            Tour.entries.map { it.voice } +
                listOf(
                    "I didn’t get that. Can you say it another way?",
                    "This is how I sound. How is it?",
                    "Is this the one you mean?",
                    "I found more than one. Which one do you mean?",
                    "Tell me who to send them to.",
                    "That phone disconnected.",
                )
        for (voice in Recordings.voices) for (line in lines + Persona.of(voice).hello)
            assertTrue("$voice: $line", Recordings.has(sky, voice, line))
        // Three rounds of tickling earn every reaction once.
        val tickle = Tickle()
        val earned = mutableSetOf<String>()
        repeat(3) { round ->
            repeat(8) { tickle.tap(round * 20f + it * .1f, false) }
            while (true) earned += (tickle.next() ?: break).words
        }
        assertEquals(10, earned.size)
        for (line in earned) assertTrue(line, Recordings.has(sky, "cute", line))
        for ((line) in Tickle.threats) assertTrue(line, Recordings.has(sky, "ultron", line))
        for (words in listOf("hello", "thanks", "how are you", "are you listening", "bye"))
            for (turn in 0..2) for ((voice, machine) in listOf("cute" to false, "ultron" to true)) {
                val line = requireNotNull(ChatIntent.shortReply(words, machine, turn))
                assertTrue("$voice: $line", Recordings.has(sky, voice, line))
            }
        assertFalse(Recordings.has(sky, "cute", "Something new"))
    }
}
