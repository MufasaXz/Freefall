package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.QuickWords.Kind
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Sky::class)
class QuickWordsTest {
    @Test
    fun shortOrdersAreKnownInEveryLanguage() {
        for ((kind, said) in listOf(
            Kind.WAIT to "Wait.|hold on|ruko|एक मिनट|Okay, wait|wait please", Kind.QUIET to "be quiet|Shut up!|chup raho|चुप रहो|please stop talking",
            Kind.CLOSE to "close this app|app band karo|इस ऐप को बंद करो|close the app please", Kind.CLOSE_ALL to "close all apps|saare app band karo|सारे ऐप बंद करो|clear recent apps",
            Kind.STATUS to "what are you doing?|kya kar rahe ho|क्या कर रहे हो?",
        )) for (words in said.split('|')) assertEquals(words, kind, QuickWords.of(words))
    }

    @Test
    fun longerRequestsAreNot() {
        for (words in listOf("wait for me at the station", "tell Omar to wait", "close the door button", "send be quiet to Tara", "close all tabs", "what are you doing tonight", "open the quiet mode settings", "ruko mat"))
            assertNull(words, QuickWords.of(words))
    }

    @Test
    fun closingAnAppGoesHomeAndKeepsNoQuestion() {
        val phone = PracticePhone("com.larkstore.app", "Lark Store")
        try {
            val app = Store(phone, Till.PLAIN, false, Press.entries.first())
            phone.start { app.home() }
            phone.say("app band karo")
            assertTrue(org.robolectric.Shadows.shadowOf(phone.screen).globalActionsPerformed.contains(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME))
        } finally {
            phone.close()
        }
    }

    @Test
    fun appsAreFoundByTheirSound() {
        val apps = listOf("WhatsApp", "YouTube", "Instagram", "Telegram", "Chrome", "Camera", "Calculator", "Gmail", "Flipkart", "Amazon", "Zomato", "Netflix", "PhonePe", "Spotify", "Hotstar", "Paytm", "Facebook", "Settings").map { Launcher("app.$it", it) }
        for ((said, want) in listOf(
            "व्हाट्सएप" to "WhatsApp", "यूट्यूब" to "YouTube", "इंस्टाग्राम" to "Instagram", "टेलीग्राम" to "Telegram", "क्रोम" to "Chrome", "कैमरा" to "Camera", "कैलकुलेटर" to "Calculator", "जीमेल" to "Gmail", "फ्लिपकार्ट" to "Flipkart",
            "अमेज़न" to "Amazon", "ज़ोमैटो" to "Zomato", "नेटफ्लिक्स" to "Netflix", "फोनपे" to "PhonePe", "स्पॉटिफाई" to "Spotify", "हॉटस्टार" to "Hotstar", "पेटीएम" to "Paytm", "फेसबुक" to "Facebook", "spotty fi" to "Spotify", "the chrome browser" to "Chrome", "amazon shopping" to "Amazon",
        )) assertEquals(said, listOf(want), Apps.matches(said, apps).map { it.label })
        for (said in listOf("मौसम", "telegraph", "banking app", "photo editor", "संगीत")) assertTrue(said, Apps.matches(said, apps).isEmpty())
        assertEquals("vtsp", Sounds.key("WhatsApp"))
    }

    @Test
    fun buttonsAnswerToTheirOtherNames() {
        for ((label, said) in listOf("More options" to "three dots", "Log out" to "sign out", "OK" to "okay", "Attach" to "attachment", "Next track" to "next song", "Add to Cart" to "add to bag", "Navigate up" to "go back", "Archive" to "archive it", "Contact driver" to "contact the driver", "Reply all" to "reply to all"))
            assertTrue("$label / $said", ClickTask.score(label, said) >= 84)
        assertTrue(ClickTask.score("Log out", "log in") < 60)
        assertTrue(ClickTask.score("Previous track", "next song") < 60)
        assertEquals(100, ClickTask.score("Menu", "menu"))
    }
}
