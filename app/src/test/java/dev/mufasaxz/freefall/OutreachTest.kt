package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.Outreach.Way.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rIN")
class OutreachTest {
    private fun reads(said: String, kind: String, body: String, way: Outreach.Way = WHATSAPP, place: String = "near me", limit: Int = Outreach.MOST) =
        assertEquals(said, Outreach(kind, place, body, way, limit), Outreach.parse(said))

    @Test
    fun oneRequestInFourWaysOfSpeaking() {
        val hello = "I need a check-up tomorrow, are you open?"
        reads("find all doctors near my location and send this message to them through my whatsapp: $hello", "doctors", hello)
        reads("Find all the dentists in my area and message them on WhatsApp saying $hello", "dentists", hello)
        reads("message all pharmacies near me on whatsapp saying $hello", "pharmacies", hello)
        reads("search for 5 vets near me and text them via SMS saying that we have a sick puppy", "vets", "we have a sick puppy", SMS, limit = 5)
        reads("send do you repair bikes to all bike shops near me on whatsapp", "bike shops", "do you repair bikes")
        reads("kindly find all medical stores nearby and send them a message on whatsapp saying need two inhalers", "medical stores", "need two inhalers")
        reads("email all architects near me saying please share your rates", "architects", "please share your rates", MAIL)
        reads("find all plumbers in Lark Valley and whatsapp them saying is anyone free today", "plumbers", "is anyone free today", place = "in Lark Valley")
        reads("mere aas paas ke saare doctors ko whatsapp pe message bhejo ki kal appointment chahiye", "doctors", "kal appointment chahiye")
        reads("aas paas ke medical stores dhundo aur unko whatsapp par bhejo ki kya insulin hai", "medical stores", "kya insulin hai")
        reads("मेरे आस पास के सभी डॉक्टर ढूंढो और उन्हें व्हाट्सएप पर मैसेज भेजो कि कल अपॉइंटमेंट चाहिए", "डॉक्टर", "कल अपॉइंटमेंट चाहिए")
    }

    @Test
    fun wordsAsTheMicrophoneWritesThem() {
        reads("Find all doctors in my area and send them this message on my WhatsApp. Is the clinic open on Sunday?", "doctors", "Is the clinic open on Sunday?")
        reads("मेरे आसपास के सभी डॉक्टरों को WhatsApp पर मैसेज भेजो कि मुझे कल का अपॉइंटमेंट चाहिए।", "डॉक्टरों", "मुझे कल का अपॉइंटमेंट चाहिए।")
        reads("मेरे आसपास के सारे मेडिकल स्टोर्स को WhatsApp पे मैसेज भेजो कि क्या इंसुलिन अवेलेबल है?", "मेडिकल स्टोर्स", "क्या इंसुलिन अवेलेबल है?")
        reads("Find all the dentists near me and message them on WhatsApp saying I need an appointment for tomorrow morning.", "dentists", "I need an appointment for tomorrow morning.")
    }

    @Test
    fun aMissingMessageIsAskedFor() {
        reads("find all doctors near my location or in my area and send this message to them through my whatsapp", "doctors", "")
        reads("find all clinics near me and message them on whatsapp", "clinics", "")
        assertEquals("I need an appointment", Outreach.answer("tell them I need an appointment"))
        assertEquals("kal aana hai", Outreach.answer("bolo ki kal aana hai"))
    }

    @Test
    fun otherRequestsStayWhatTheyAre() {
        for (said in listOf(
            "find doctors near me", "send a message to Maya on WhatsApp saying I am near me", "message all my friends near me saying hi",
            "text Maya that all cafes near me are closed", "send this photo to Rohan on whatsapp", "share it to all phones nearby",
            "find all doctors near me and open the first one", "send all the files to phone 2",
            "send a message to Rohan on whatsapp saying find all doctors near me and send them this",
        )) assertNull(said, Outreach.parse(said))
    }

    @Test
    fun onlyPhoneNumbersAreRead() {
        assertEquals("+91 98765 43210", Outreach.number("+91 98765 43210"))
        assertEquals("098765 43210", Outreach.number("Call 098765 43210"))
        assertEquals("(022) 2345 6789", Outreach.number("Phone: (022) 2345 6789"))
        assertEquals("080 4123 4567", Outreach.number("Phone number, 080 4123 4567, Copy phone number"))
        for (label in listOf("4.6 (1,234)", "Open 9:00 – 18:00", "560001", "2019 - 2024", "9 am–6 pm", "12 min", "Call", "11 Rose Street 560001"))
            assertNull(label, Outreach.number(label))
        assertEquals("desk@larkclinic.example", Outreach.mail("Write to desk@larkclinic.example today"))
        val app = RuntimeEnvironment.getApplication()
        assertEquals("+919876543210", Outreach.international(app, "098765 43210"))
        assertEquals("+919876543210", Outreach.international(app, "+91 98765-43210"))
    }
}
