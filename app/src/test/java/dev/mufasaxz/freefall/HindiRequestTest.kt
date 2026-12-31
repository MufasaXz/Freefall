package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HindiRequestTest {
    private fun same(expected: String, vararg said: String) =
        said.forEach { assertEquals(it, expected, HindiRequest.parse(it)) }

    @Test
    fun aSpokenPlaceStartsNavigation() {
        same(
            "start navigation to जयपुर",
            "ब्लू, एक काम करो, जयपुर की लोकेशन लगाओ मुझे जयपुर जाना है।",
            "जयपुर की लोकेशन लगा दो",
            "मुझे जयपुर जाना है",
            "मुझे जयपुर जाना है, लोकेशन लगा दो",
            "जयपुर का रास्ता दिखाओ",
            "जयपुर के लिए नेविगेशन शुरू करो",
            "गूगल मैप्स पर जयपुर का रास्ता दिखा दो",
            "मुझे जयपुर ले चलो",
        )
        same(
            "start navigation to city hospital",
            "city hospital ka rasta dikhao",
            "Ultron, mujhe city hospital jana hai",
            "zara city hospital ki location laga do",
            "city hospital ke liye navigation start karo",
        )
        same("start navigation to home", "मुझे घर जाना है", "ghar le chalo")
    }

    @Test
    fun songsPlayWithoutNamingAnApp() {
        same(
            "play popular Hindi songs on YouTube",
            "बैकग्राउंड पर सॉन्ग चला दो",
            "ब्लू बैकग्राउंड में गाना चला दो।",
            "कोई अच्छा सा गाना बजाओ",
            "koi gaana chala do",
            "youtube pe koi gaana chala do",
        )
        same("play नीला आसमान on YouTube", "नीला आसमान गाना चलाओ", "यूट्यूब पर नीला आसमान चला दो")
        same("play neela aasman on Spotify", "spotify pe neela aasman bajao")
        same("play लता मंगेशकर songs on YouTube", "लता मंगेशकर के गाने चलाओ")
        same("play popular songs on YouTube", "play a song in the background", "play some music")
        assertTrue(Requests.parse(Commands.request("बैकग्राउंड पर सॉन्ग चला दो")) is Request.Youtube)
    }

    @Test
    fun phoneControlsAndAppsWorkInBothScripts() {
        same("volume up", "आवाज़ बढ़ाओ", "फ़ोन की आवाज थोड़ी बढ़ा दो", "awaaz badhao")
        same("volume down", "आवाज़ कम करो", "volume thoda kam kar do")
        same("brightness down", "ब्राइटनेस कम कर दो")
        same("turn on flashlight", "टॉर्च जलाओ", "torch on karo")
        same("turn off flashlight", "टॉर्च बंद करो")
        same("pause music", "गाना बंद करो", "gaana rok do")
        same("next song", "अगला गाना चलाओ")
        same("go back", "पीछे जाओ")
        same("open Instagram", "इंस्टाग्राम खोलो", "इंस्टाग्राम ऐप खोल दो")
        same("open calculator", "कैलकुलेटर ओपन करो")
        for (s in listOf("volume up", "volume down", "brightness down", "turn on flashlight", "turn off flashlight", "pause music", "next song"))
            assertNotNull(s, DeviceControls.parse(s))
    }

    @Test
    fun otherSentencesAreLeftForTheModel() {
        for (s in listOf(
            "गाना मत चलाओ", "मुझे जयपुर नहीं जाना है", "लोकेशन चालू करो", "रवि को लोकेशन भेजो",
            "मुझे इंस्टाग्राम पर जाना है", "मुझे सोने जाना है", "मौसम कैसा है",
            "रवि को मैसेज भेजो कि मुझे जयपुर जाना है", "open camera", "play music", "send hi to Ravi",
        )) {
            val out = HindiRequest.parse(s)
            assertNull("$s -> $out", out)
        }
    }

    @Test
    fun directionsOpenTheRightRoute() {
        val go = Directions.parse("start navigation to जयपुर")!!
        assertTrue(go.start)
        assertEquals("google.navigation", go.uri().scheme)
        assertEquals("जयपुर", android.net.Uri.decode(go.uri().toString().substringAfter("q=").substringBefore("&")))
        val show = Directions.parse("Show me directions to the city museum by train")!!
        assertEquals("city museum", show.place)
        assertEquals("transit", show.uri().getQueryParameter("travelmode"))
        assertEquals(Directions.Mode.MOTORBIKE, Directions.parse("start navigation to the lake by bike")!!.mode)
        assertEquals("the lake", Directions.parse("navigate to the lake on Google Maps")!!.place)
        for (s in listOf("navigate to settings", "go to downloads", "open maps", "directions", "start navigation to the lake and send it to Ravi"))
            assertNull(s, Directions.parse(s))
    }

    @Test
    fun aTranslationMayStartARouteButNeverSend() {
        val said = "यार जयपुर वाले किले तक पहुँचा दो"
        assertEquals("start navigation to Jaipur fort", SpokenLanguage.accept(said, "start navigation to Jaipur fort."))
        assertEquals(said, SpokenLanguage.accept(said, "start navigation to Jaipur fort and send it to Ravi"))
    }

    @Test
    fun everydayTasksWorkInBothScriptsAndMixed() {
        same("open Calculator", "Calculator खोलो.", "ब्लू, Calculator खोल दो")
        same("open calculator", "कैलकुलेटर खोलो", "calculator kholo")
        same("open Notification settings", "Notification settings खोलो.")
        same("search for wireless earphones on Amazon", "Amazon पे wireless earphones search करो.", "wireless earphones Amazon पर ढूँढो", "amazon pe wireless earphones search kar do".replace("amazon", "Amazon"), "अमेज़न पर wireless earphones सर्च करो")
        same("add this to my cart", "इसको cart में डाल दो.", "इसे कार्ट में डाल दो", "isko cart mein daal do", "इसे cart में add करो", "bhai isko cart mein daal de", "is product ko cart mein add kar do", "इस प्रोडक्ट को कार्ट में ऐड करो", "yeh wala cart mein add kar dena")
        same("go to checkout", "Checkout पे जाओ.", "चेकआउट पर जाओ", "checkout karo")
        same("open my wishlist", "मेरी wishlist दिखाओ.", "meri wishlist kholo")
        same("find petrol pump near me", "मेरे आसपास petrol pump ढूँढो.", "mere aas paas petrol pump dhundo", "नज़दीकी petrol pump दिखाओ", "petrol pump मेरे आस पास search करो")
        same("set an alarm for 6:30 am tomorrow", "कल सुबह साढ़े छह बजे का alarm लगाओ.", "kal subah saadhe chhe baje ka alarm lagao", "कल सुबह 6:30 बजे का अलार्म लगाओ")
        same("set an alarm for 7:45 pm", "शाम पौने आठ बजे का अलार्म लगा दो")
        same("set an alarm for 5:00", "पांच बजे का अलार्म सेट करो")
        same("set a timer for 10 minutes", "10 मिनट का timer लगाओ", "das minute ka timer laga do")
        same("turn on bluetooth", "Bluetooth चालू करो", "ब्लूटूथ ऑन करो")
        same("turn off wifi", "WiFi बंद कर दो", "wifi band karo")
        same("scroll down", "नीचे scroll करो.")
    }

    @Test
    fun peopleAndDoubtsAreNotTurnedIntoTasks() {
        for (s in listOf("WhatsApp पर Omar को ढूँढो", "दरवाज़ा खोलो", "darwaza kholo", "मेरे आसपास के सारे clinics को WhatsApp पे message भेजो कि क्या आप खुले हैं", "alarm मत लगाओ", "is app ki settings kholo", "इस app की settings खोलो", "Omar का message खोलो", "sabse sasta wala bag mein daal do", "सबसे सस्ता वाला cart में डाल दो", "दूसरा वाला cart में डाल दो", "Amazon pe shoes dhundo aur cart mein daal do", "Amazon पे shoes search करो और cart में डाल दो"))
            assertNull("$s -> ${HindiRequest.parse(s)}", HindiRequest.parse(s))
    }

    @Test
    fun theEnglishFormIsOneTheAppActsOn() {
        for (s in listOf("कल सुबह साढ़े छह बजे का alarm लगाओ", "10 मिनट का timer लगाओ", "Bluetooth चालू करो", "WiFi बंद करो"))
            assertNotNull(s, DeviceControls.parse(requireNotNull(HindiRequest.parse(s))))
        for (s in listOf("इसको cart में डाल दो", "Checkout पे जाओ", "मेरी wishlist दिखाओ", "मेरा cart खोलो", "मेरे orders दिखाओ", "YouTube पे cooking videos search करो"))
            assertNotNull(s, Here.parse(requireNotNull(HindiRequest.parse(s)), true) { false })
        assertEquals("wireless earphones", Shopping.parse(requireNotNull(HindiRequest.parse("Amazon पे wireless earphones search करो")))?.query)
        assertNotNull(Nearby.parse(requireNotNull(HindiRequest.parse("मेरे आसपास पेट्रोल पंप ढूँढो")), false))
    }

    @Test
    fun aHindiMessageNamesThePersonTheAppAndTheWords() {
        fun reads(said: String, to: String, body: String, app: String = Apps.WA) = assertEquals(said, Request.Chat(app, to, body, true), Requests.parse(said))
        reads("Omar को WhatsApp पर मैसेज भेजो कि मैं 10 मिनट लेट आऊंगा.", "Omar", "मैं 10 मिनट लेट आऊंगा.")
        reads("ओमर को WhatsApp पे message भेजो कि मैं रास्ते में हूँ", "ओमर", "मैं रास्ते में हूँ")
        reads("Omar ko WhatsApp pe message bhejo ki main late hoon", "Omar", "main late hoon")
        reads("Yuki Tanaka ko telegram par bol do ki meeting 5 baje hai", "Yuki Tanaka", "meeting 5 baje hai", Apps.TG)
        reads("WhatsApp पर Lena को बता दो कि खाना तैयार है", "Lena", "खाना तैयार है")
        reads("व्हाट्सएप पर लीना को मैसेज करो कि कल मिलते हैं", "लीना", "कल मिलते हैं")
        reads("Lena ko WhatsApp pe happy birthday bhej do", "Lena", "happy birthday")
        reads("Omar ko WhatsApp pe message bhejo ki main paise nahi bhej sakta", "Omar", "main paise nahi bhej sakta")
        for (s in listOf("Omar को WhatsApp पर मैसेज मत भेजो", "Omar ko WhatsApp pe message mat bhejo", "Omar ko WhatsApp pe kuch nahi bhejna", "Omar को WhatsApp पर मत बताओ कि मैं लेट हूँ", "Omar को WhatsApp पर photo भेजो", "मेरे आसपास के सभी डॉक्टरों को WhatsApp पर मैसेज भेजो कि कल appointment चाहिए", "WhatsApp खोलो"))
            assertNull(s, (Requests.parse(s) as? Request.Chat)?.takeIf { it.send })
    }
}
