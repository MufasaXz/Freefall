package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.LiveTalk
import kotlin.math.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveChatTest {
    private fun shop(till: Till = Till.PLAIN, next: (PracticePhone, Store, (String, List<String>) -> Pair<String, Boolean>) -> Unit) {
        val phone = PracticePhone("com.larkstore.app", "Lark Store")
        try {
            val app = Store(phone, till, false, Press.entries.first())
            phone.open = { if (app.where.isEmpty()) app.home() }
            phone.start { app.home() }
            val talk = LiveChat(phone.sky, { null as LiveTalk? }) {}
            phone.sky.live = talk
            next(phone, app) { said, steps ->
                val work = CoroutineScope(Dispatchers.Main.immediate).async(start = CoroutineStart.LAZY) { talk.perform(steps, said) }
                talk.follow(work)
                work.start()
                var ticks = 0
                while (!work.isCompleted && ticks++ < 4000) phone.tick()
                assertTrue("$steps never finished", work.isCompleted)
                @OptIn(ExperimentalCoroutinesApi::class) work.getCompleted()
            }
        } finally {
            phone.sky.live = null
            phone.close()
        }
    }

    @Test
    fun severalStepsRunInOrder() = shop { _, app, say ->
        val (line, _) = say("search mug, add the first one and check out", listOf("search mug", "add the first one to cart", "go to checkout"))
        assertEquals(line, "checkout", app.where)
        assertEquals(1, app.cart.size)
        say("wishlist kholo", listOf("open wishlist"))
        assertEquals("wishlist", app.where)
    }

    @Test
    fun aStepThatFailsStopsTheRestAndIsSaid() = shop { _, app, say ->
        val (line, aloud) = say("tap velvet harp and check out", listOf("tap \"Velvet harp\"", "go to checkout"))
        assertTrue(line, aloud)
        assertEquals("home", app.where)
    }

    @Test
    fun anAnswerIsSpokenOnceInBlusOwnVoice() = shop { phone, _, _ ->
        val spoken = mutableListOf<String>()
        val talk = LiveChat(phone.sky, { null as LiveTalk? }, speak = { line, _ -> spoken += line }) {}
        talk.heard("What is the capital of France?")
        talk.said("Paris, ")
        talk.said("of course.")
        talk.finished()
        talk.finished()
        // The phone hears its own answer: nothing may run or be said because of it.
        talk.said("It’s a lovely old city on the Seine.")
        talk.finished()
        talk.heard("it's a lovely old city on the Seine")
        talk.act("a", listOf("open wishlist"))
        repeat(40) { phone.tick() }
        assertEquals(listOf("Paris, of course.", "It’s a lovely old city on the Seine."), spoken)
        assertFalse(talk.working)
    }

    @Test
    fun withoutALiveModelThePhoneListensSentenceAfterSentence() = shop { phone, app, _ ->
        val lines = ArrayDeque(listOf("search mug", "add the first one to cart", "checkout karo", "goodbye"))
        var ended: String? = null
        val talk = LiveChat(phone.sky, { null as LiveTalk? }, phone = { { delay(700); lines.removeFirstOrNull() } }) { ended = it }
        phone.sky.live = talk
        assertTrue(talk.start())
        talk.listen()
        var ticks = 0
        while (ended == null && ticks++ < 4000) phone.tick()
        assertEquals("", ended)
        assertEquals("checkout", app.where)
        assertEquals(1, app.cart.size)
    }

    @Test
    fun onlyThePersonConfirms() = shop { phone, app, say ->
        phone.sky.prefs.edit().putBoolean("review", true).commit()
        val (line, aloud) = say("message Maya", listOf("send a message to Maya on WhatsApp saying hello"))
        val refused = if (phone.screen.reviewing) say("message Maya", listOf("tap Confirm")).first else ""
        phone.sky.prefs.edit().putBoolean("review", false).commit()
        assertTrue(line, aloud)
        assertTrue("$line / $refused", refused.isEmpty() || "Only the person" in refused)
        assertEquals("home", app.where)
    }

    @Test
    fun blusOwnVoiceIsNotAnEcho() {
        val said = "Should I open the Downloads folder?"
        assertFalse(Echo.of("open the Downloads folder", said))
        assertFalse(Echo.of("stop", "Say stop to end this"))
        assertTrue(Echo.of("should I open the downloads folder", said))
        assertTrue(Echo.of("मैं आपके लिए क्या कर सकती हूँ आज", "नमस्ते! मैं आपके लिए क्या कर सकती हूँ आज?"))
        assertFalse(Echo.of("send a message to Maya on WhatsApp", "I sent the photo to Maya."))
    }

    @Test
    fun theStartOfASentenceIsKept() {
        val past = PreRoll(5)
        past.add(shortArrayOf(1, 2, 3), 3)
        past.add(shortArrayOf(4, 5, 6, 7), 3)
        var out = shortArrayOf()
        past.drain { pcm, count -> out = pcm.copyOf(count) }
        assertArrayEquals(shortArrayOf(2, 3, 4, 5, 6), out)
        past.drain { _, _ -> fail("Sent twice") }
    }

    /** A voice played in pieces has to sound like the same line played whole. */
    @Test
    fun aStreamedVoiceSoundsLikeAWholeLine() {
        val rate = 24000
        val voice = FloatArray(rate * 2) {
            val t = it / rate.toDouble()
            (.12 * (.6 + .4 * sin(2 * PI * 3 * t)) * (sin(2 * PI * 210 * t) + .5 * sin(2 * PI * 420 * t) + .3 * sin(2 * PI * 1330 * t))).toFloat()
        }
        val clap = FloatArray(9000) { (exp(-it / 1500.0) * if (it % 7 == 0) .12 else -.01).toFloat() }
        for (room in listOf(null, clap)) {
            val whole = StudioVoice.apply(voice, rate, room)
            val stream = StudioVoice.Stream(rate, room)
            val parts = voice.toList().chunked(rate / 5).flatMap { stream.next(it.toFloatArray()).toList() }
            val from = whole.size / 2
            var dot = 0.0; var a = 0.0; var b = 0.0
            // Streaming interpolates half a sample earlier, so the best of a few offsets counts.
            var best = 0.0
            for (shift in -3..3) {
                dot = 0.0; a = 0.0; b = 0.0
                for (i in from until voice.size * 2 - 2000) {
                    val x = whole[i]; val y = parts[i + shift]
                    dot += x * y; a += x * x; b += y * y
                }
                best = max(best, dot / sqrt(a * b))
            }
            assertTrue("room ${room != null}: $best", best > .995)
            assertEquals("loudness", 1.0, sqrt(b / a), .12)
        }
    }
}
