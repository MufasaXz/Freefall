package dev.mufasaxz.freefall

import android.Manifest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rIN-w360dp-h800dp-xhdpi")
class OutreachFlowTest {
    private val body = "are you open tomorrow"

    @Test
    fun placesAreReadFromTheMapAndShownBeforeAnythingIsSent() {
        val phone = PracticePhone(Directions.MAPS, "Maps")
        try {
            shadowOf(phone.sky).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
            val app = Maps(phone)
            app.phones = mapOf("dentists One" to "Phone: 098765 43210", "dentists Three" to "+91 98765 00011")
            phone.open = { if (!app.asked(it.data)) app.map() }
            phone.start { app.map() }
            phone.trace = System.getenv("FREEFALL_TRACE") != null
            phone.sky.engine.run("find all dentists near me and message them on whatsapp saying $body")
            var ticks = 0
            while (!phone.screen.reviewing && ticks++ < 3000) phone.tick()
            assertTrue(phone.sky.status, phone.screen.reviewing)
            val shown = ShadowAlertDialog.getLatestAlertDialog().findViewById<android.widget.TextView>(android.R.id.message)?.text.toString()
            for (part in listOf(body, "dentists One  +919876543210", "dentists Three  +919876500011", "No number: dentists Two")) assertTrue(shown, part in shown)
            assertEquals("Nothing else was pressed", emptyList<String>(), phone.log)
        } finally {
            phone.close()
        }
    }

    private fun send(places: List<Outreach.Place>, gone: Set<String> = emptySet(), then: (Messenger, String) -> Unit) {
        val phone = PracticePhone(Apps.WA, "WhatsApp")
        try {
            val app = Messenger(phone)
            phone.open = { intent ->
                val number = "+" + intent.data?.lastPathSegment.orEmpty()
                val place = places.firstOrNull { it.number == number }
                when {
                    intent.data?.host != "wa.me" -> app.chats()
                    number in gone -> phone.show(listOf(
                        Item("The phone number $number isn’t on WhatsApp.", r(60, 700, 600, 100)),
                        Item("OK", r(500, 820, 160, 90), tap = { app.chats() }),
                    ), true).also { phone.back = { app.chats() } }
                    // A contact saved a second ago may still be shown by its number.
                    place == places.last() -> app.chat(android.telephony.PhoneNumberUtils.formatNumber(number, "IN") ?: number)
                    else -> app.chat(place!!.name)
                }
            }
            phone.start { app.chats() }
            phone.sky.engine.deliver(Outreach("dentists", "near me", body, Outreach.Way.WHATSAPP, 10), places, without = listOf("Quiet Clinic"))
            var ticks = 0
            while ("No number for" !in phone.sky.status && ticks++ < 4000) phone.tick()
            then(app, phone.sky.status)
        } finally {
            phone.close()
        }
    }

    @Test
    fun theMessageGoesOutOneByOne() {
        val places = listOf("Lark Dental" to "+919876543210", "Mint Clinic" to "+918041234567", "Fern Dental" to "+919876500011").map { Outreach.Place(it.first, it.second) }
        send(places, gone = setOf("+918041234567")) { app, said ->
            assertEquals(said, 2, app.sent.size)
            assertEquals("$body > Lark Dental", app.sent[0].lowercase().replace("lark dental", "Lark Dental").trimEnd('.'))
            assertTrue(said, app.sent.all { it.startsWith(body, true) })
            assertEquals("Sent to Lark Dental and Fern Dental on WhatsApp. Not reached on WhatsApp: Mint Clinic. No number for Quiet Clinic.", said)
            assertEquals(emptyList<String>(), app.log)
        }
    }

    /** The live model may shorten or translate a request. The message still goes out as it was spoken. */
    @Test
    fun aSpokenRequestKeepsItsOwnWords() {
        val phone = PracticePhone(Directions.MAPS, "Maps")
        try {
            shadowOf(phone.sky).grantPermissions(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
            val app = Maps(phone)
            app.phones = mapOf("डॉक्टरों One" to "098765 43210")
            phone.open = { if (!app.asked(it.data)) app.map() }
            phone.start { app.map() }
            val talk = LiveChat(phone.sky, { null }) {}
            phone.sky.live = talk
            fun hear(said: String, step: String): Pair<String, Boolean> {
                val work = CoroutineScope(Dispatchers.Main.immediate).async(start = CoroutineStart.LAZY) { talk.perform(listOf(step), said) }
                talk.follow(work)
                work.start()
                var ticks = 0
                while (!work.isCompleted && ticks++ < 4000) phone.tick()
                assertTrue(said, work.isCompleted)
                @OptIn(ExperimentalCoroutinesApi::class) return work.getCompleted()
            }
            val said = "मेरे आसपास के सभी डॉक्टरों को WhatsApp पर मैसेज भेजो कि मुझे कल का अपॉइंटमेंट चाहिए।"
            val step = "find all dentists near me and message them on WhatsApp saying I need an appointment for tomorrow"
            val answer = hear(said, step)
            assertTrue(answer.first, answer.second && phone.screen.reviewing)
            val shown = ShadowAlertDialog.getLatestAlertDialog().findViewById<android.widget.TextView>(android.R.id.message)?.text.toString()
            assertTrue(shown, "मुझे कल का अपॉइंटमेंट चाहिए।" in shown && "डॉक्टरों One  +919876543210" in shown)
            assertEquals("Already working on it.", hear(said, step).first)
            assertTrue("The list is still waiting", phone.screen.reviewing)
        } finally {
            phone.close()
        }
    }
}
