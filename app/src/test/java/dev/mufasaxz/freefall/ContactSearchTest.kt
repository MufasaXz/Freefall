package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.control.LiveTalk
import kotlinx.coroutines.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Sky::class, qualifiers = "w360dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ContactSearchTest {
    private val friends = listOf("Lena Hart", "Lena Moss", "Marco", "Marco Silva", "Yuki Tanaka", "Omar")

    private fun messenger(people: List<String> = friends, plus: String? = "New chat", groups: List<String> = emptyList(), check: (PracticePhone, Messenger) -> Unit) {
        val phone = PracticePhone(Apps.WA, "WhatsApp")
        val app = Messenger(phone, people = people, plus = plus, groups = groups)
        phone.open = { if (app.where.isEmpty()) app.chats() }
        try {
            check(phone, app)
            assertTrue(phone.log.toString(), phone.log.none { it.startsWith("WRONG") })
        } finally {
            phone.close()
        }
    }

    @Test
    fun aPersonIsFoundThroughNewChatAndItsSearch() = messenger { phone, app ->
        phone.say("send running late to Yuki Tanaka on WhatsApp")
        assertEquals(phone.sky.status, listOf("running late > Yuki Tanaka"), app.sent)
        assertEquals(1, app.viaContacts)
        assertTrue(phone.questions.isEmpty())
    }

    @Test
    fun aButtonWithoutWordsIsKnownByItsPlace() = messenger(plus = "") { phone, app ->
        phone.say("send running late to Yuki Tanaka on WhatsApp")
        assertEquals(phone.sky.status, listOf("running late > Yuki Tanaka"), app.sent)
        assertEquals(1, app.viaContacts)
    }

    @Test
    fun sharedFirstNamesAreAskedAloudAndAnswered() {
        for ((answer, to) in listOf("the second one" to "Lena Moss", "Lena Hart" to "Lena Hart", "Moss" to "Lena Moss", "pehla wala" to "Lena Hart"))
            messenger { phone, app ->
                phone.answers = { answer }
                phone.say("send running late to Lena on WhatsApp")
                assertEquals(answer + " " + phone.sky.status, listOf("running late > $to"), app.sent)
                assertEquals(listOf("I found Lena Hart and Lena Moss. Which one do you mean?"), phone.questions)
            }
    }

    /** “Marco” alone may still mean the other Marco, so both are offered. */
    @Test
    fun anExactNameNextToALongerOneIsAskedToo() = messenger { phone, app ->
        phone.answers = { "Marco Silva" }
        phone.say("send running late to Marco on WhatsApp")
        assertEquals(phone.sky.status, listOf("running late > Marco Silva"), app.sent)
        assertEquals(1, phone.questions.size)
    }

    @Test
    fun aFullNameGoesStraightThrough() = messenger { phone, app ->
        phone.say("send running late to Marco Silva on WhatsApp")
        assertEquals(phone.sky.status, listOf("running late > Marco Silva"), app.sent)
        assertTrue(phone.questions.toString(), phone.questions.isEmpty())
    }

    @Test
    fun aNameIsFoundByItsSound() {
        for ((said, answer, to) in listOf(Triple("send running late to Leena on WhatsApp", "Moss", "Lena Moss"), Triple("send running late to Yukee Tanaka on WhatsApp", "yes", "Yuki Tanaka"), Triple("send running late to Umar on WhatsApp", "haan", "Omar")))
            messenger { phone, app ->
                phone.answers = { answer }
                phone.say(said)
                assertEquals(said + " " + phone.sky.status, listOf("running late > $to"), app.sent)
                assertEquals(1, phone.questions.size)
            }
        messenger { phone, app ->
            phone.answers = { "no" }
            phone.say("send running late to Umar on WhatsApp")
            assertTrue(app.sent.isEmpty())
            assertEquals(listOf("Did you mean Omar?"), phone.questions)
        }
    }

    /** A group is found by the usual search, because no contact has its name. */
    @Test
    fun aGroupIsStillFound() = messenger(groups = listOf("Weekend Hikers")) { phone, app ->
        val ms = phone.say("send running late to Weekend Hikers on WhatsApp")
        assertEquals(phone.sky.status, listOf("running late > Weekend Hikers"), app.sent)
        assertTrue("$ms ms", ms < 12_000)
    }

    @Test
    fun nobodyOfThatNameGetsNothing() = messenger { phone, app ->
        phone.say("send running late to Quentin on WhatsApp")
        assertTrue(app.sent.isEmpty())
        assertTrue(phone.questions.toString(), phone.questions.isEmpty())
    }

    @Test
    fun cancellingSendsNothing() = messenger { phone, app ->
        phone.answers = { "cancel" }
        phone.say("send running late to Lena on WhatsApp")
        assertTrue(app.sent.isEmpty())
    }

    @Test
    fun withoutTheButtonTheUsualSearchAsksAsWell() = messenger(plus = null) { phone, app ->
        phone.answers = { "second" }
        phone.say("send running late to Lena on WhatsApp")
        assertEquals(phone.sky.status, 1, app.sent.size)
        assertEquals(1, phone.questions.size)
        assertEquals(0, app.viaContacts)
    }

    /** The live model says the question and hands back what the person answered. */
    @Test
    fun aLiveConversationAsksAndTakesTheAnswer() = messenger { phone, app ->
        val talk = LiveChat(phone.sky, { null as LiveTalk? }) {}
        phone.sky.live = talk
        phone.start { app.chats() }
        phone.answers = { "" }
        fun say(said: String, step: String): Pair<String, Boolean> {
            val work = CoroutineScope(Dispatchers.Main.immediate).async(start = CoroutineStart.LAZY) { talk.perform(listOf(step), said) }
            talk.follow(work)
            work.start()
            var ticks = 0
            while (!work.isCompleted && ticks++ < 4000) phone.tick()
            assertTrue("$said never finished", work.isCompleted)
            @OptIn(ExperimentalCoroutinesApi::class) return work.getCompleted()
        }
        try {
            assertEquals("I found Lena Hart and Lena Moss. Which one do you mean?" to true, say("tell Lena I am running late", "send running late to Lena on WhatsApp"))
            say("the second one", "second")
            assertEquals(phone.sky.status, listOf("Running late > Lena Moss"), app.sent)
        } finally {
            phone.sky.live = null
        }
    }

    /** Without a live model the phone listens for the answer itself. */
    @Test
    fun thePhoneAloneHearsTheAnswerToo() = messenger { phone, app ->
        val lines = ArrayDeque(listOf("send running late to Lena on WhatsApp", "Lena Moss", "goodbye"))
        var ended: String? = null
        val talk = LiveChat(phone.sky, { null as LiveTalk? }, phone = { { delay(700); lines.removeFirstOrNull() } }) { ended = it }
        phone.sky.live = talk
        try {
            phone.start { app.chats() }
            assertTrue(talk.start())
            talk.listen()
            var ticks = 0
            while (ended == null && ticks++ < 4000) phone.tick()
            assertEquals(phone.sky.status, listOf("Running late > Lena Moss"), app.sent)
        } finally {
            phone.sky.live = null
        }
    }

    @Test
    fun answersInAnyWording() {
        val rows = listOf("Lena Hart", "Lena Moss", "Lena K")
        for ((said, want) in listOf(
            "first" to 0, "the third one" to 2, "doosra wala" to 1, "दूसरा वाला" to 1, "send it to Lena Moss" to 1,
            "Hart" to 0, "Lina Moss" to 1, "लीना मॉस को" to 1, "हार्ट" to 0, "लीना हार्ट" to 0, "none" to -1, "रहने दो" to -1,
        )) assertEquals(said, want, Choice.spoken(said, rows))
        assertNull(Choice.spoken("Lena", rows))
        assertTrue(Choice.unclear("Lena", rows))
        assertNull(Choice.spoken("लीना", rows))
        assertTrue(Choice.unclear("लीना", rows))
        assertFalse(Choice.unclear("open the camera", rows))
        assertFalse(Echo.of("Lena Moss", Choice.question(rows)))
        assertEquals("I found Lena Hart, Lena Moss and Lena K. Which one do you mean?", Choice.question(rows))
        assertEquals("I found more than one. Which one do you mean?", Choice.question(List(9) { "Lena $it" }))
    }

    /** Newer versions rename the round button or leave it bare, and an assistant’s button floats above it. */
    @Test
    fun theRoundButtonIsFoundUnderAnyNameAndNothingElseIsPressed() {
        for ((plus, id) in listOf("New chat" to "fab", "Send message" to "", "" to "", "" to "fab_second"))
            for (said in listOf("send running late to Yuki on WhatsApp", "open Yuki's chat on WhatsApp")) {
                val phone = PracticePhone(Apps.WA, "WhatsApp")
                val app = Messenger(phone, people = friends, plus = plus, modern = true, plusId = id)
                phone.open = { if (app.where.isEmpty()) app.chats() }
                try {
                    phone.say(said)
                    assertEquals("[$plus|$id] $said ${phone.sky.status}", "chat Yuki Tanaka", app.where)
                    assertEquals(1, app.viaContacts)
                    assertTrue(phone.log.toString(), phone.log.none { it.startsWith("WRONG") })
                } finally {
                    phone.close()
                }
            }
    }

    @Test
    fun lookingForSomebodyAlwaysUsesTheContacts() {
        for (said in listOf(
            "search Yuki in WhatsApp", "find Yuki's contact in WhatsApp", "open WhatsApp and open Yuki chat",
            "WhatsApp mein Yuki ko search karo", "Yuki ko WhatsApp pe dhundo", "WhatsApp pe Yuki ki chat kholo", "व्हाट्सएप में Yuki को ढूंढो",
        )) messenger { phone, app ->
            phone.say(said)
            assertEquals(said + " " + phone.sky.status, "chat Yuki Tanaka", app.where)
            assertEquals(said, 1, app.viaContacts)
            assertTrue(said + phone.questions, phone.questions.isEmpty())
            assertTrue(app.sent.isEmpty())
        }
    }

    /** “Search karke” is a step on the way, never a part of the message. */
    @Test
    fun lookingForSomebodyIsNotPartOfTheMessage() {
        for (said in listOf(
            "WhatsApp kholo aur Yuki ko search karke running late bhejo", "WhatsApp mein Yuki ko dhundke usko running late bhej do",
            "find Yuki in WhatsApp contacts and say running late", "open WhatsApp, search for Yuki and message running late",
        )) messenger { phone, app ->
            phone.say(said)
            assertEquals(said + " " + phone.sky.status, listOf("running late > Yuki Tanaka"), app.sent)
        }
    }

    /** An old search is still open, full of messages that mention the name. */
    @Test
    fun anOpenSearchIsLeftForTheContacts() = messenger { phone, app ->
        phone.open = { app.search("Yuki") }
        phone.say("send running late to Yuki on WhatsApp")
        assertEquals(phone.sky.status, listOf("running late > Yuki Tanaka"), app.sent)
        assertEquals(1, app.viaContacts)
    }
}
