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
}
