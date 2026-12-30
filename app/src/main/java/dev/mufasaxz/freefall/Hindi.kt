package dev.mufasaxz.freefall

/** What Blu says in Hindi. Names, file names and messages inside a line stay exactly as they are. */
internal object Hindi {
    private val lines =
        mapOf(
            Tour.ASK.voice to
                "नमस्ते! मैं ब्लू हूँ। जो भी चाहिए, बोलिए या लिखिए। मैं ऐप खोल सकता हूँ, मैसेज भेज सकता हूँ, गाने चला सकता हूँ और सेटिंग बदल सकता हूँ।",
            Tour.entries[1].voice to
                "कुछ दबाना है? बस कहिए, इस पर क्लिक करो, फिर उस पर। मैं पॉइंटर बनकर ऐप और वेबसाइट, दोनों में यह काम कर दूँगा।",
            Tour.entries[2].voice to
                "फ़ाइल नहीं मिल रही? नाम का कोई भी हिस्सा बताइए। मैं हर फ़ोल्डर देखकर उसे खोल दूँगा, या जहाँ आप कहें वहाँ भेज दूँगा।",
            Tour.entries[3].voice to
                "किसी सवाल में अटक गए? मुझे दिखाइए। मैं ब्लैकबोर्ड पर हल करूँगा, और जो समझ न आए वह आप पूछ सकते हैं।",
            Tour.entries[4].voice to
                "मैं तीन फ़ोन तक सँभाल सकता हूँ। हर फ़ोन पर फ़ोन्स खोलिए, पहले पर कोड दिखाइए और दूसरे से स्कैन कीजिए। बस, हो गया।",
            Tour.entries[5].voice to
                "अब अपनी बात में जोड़िए, फ़ोन दो पर। मैं वहाँ ऐप खोल सकता हूँ, फ़ाइल ढूँढ सकता हूँ और उसे दूसरे फ़ोन पर पहुँचा सकता हूँ। तैयार? चलिए शुरू करते हैं!",
            "Welcome to FreeFall. I’m Blu." to "फ़्रीफ़ॉल में आपका स्वागत है। मैं ब्लू हूँ।",
            "I’m here. What would you like to do next?" to "मैं यहीं हूँ। बताइए, अब क्या करना है?",
            "Hey, I’m ready! What are we doing first?" to "मैं तैयार हूँ! पहले क्या करें?",
            "Good day. Everything is ready. How may I help?" to
                "नमस्ते। सब कुछ तैयार है। कहिए, मैं आपकी क्या सहायता करूँ?",
            "Yes, I’m listening. What can I do?" to "जी, मैं सुन रहा हूँ। क्या करना है?",
            "I didn’t get that. Can you say it another way?" to
                "मैं समझ नहीं पाया। क्या आप इसे दूसरी तरह कह सकते हैं?",
            "Sorry, I didn’t catch that. Can you say it again?" to
                "माफ़ कीजिए, मैं सुन नहीं पाया। क्या आप फिर से कहेंगे?",
            "Hi! What can I do for you?" to "नमस्ते! बताइए, मैं क्या कर सकता हूँ?",
            "This is how I sound. How is it?" to "मेरी आवाज़ ऐसी है। कैसी लगी?",
            "This is my new voice. How is it?" to "यह मेरी नई आवाज़ है। कैसी लगी?",
            "Okay, I left it." to "ठीक है, मैंने इसे छोड़ दिया।",
            "Paused." to "रुक गया।",
            "Closed your recent apps." to "हाल के सभी ऐप बंद कर दिए।",
            "Tap “Clear all” to close them." to "इन्हें बंद करने के लिए “सभी हटाएं” पर टैप कीजिए।",
            "Stopped before making changes." to "कुछ बदले बिना रुक गया।",
            "The screen changed. Try again." to "स्क्रीन बदल गई। फिर से कोशिश कीजिए।",
            "The app screen changed. I stopped." to "ऐप की स्क्रीन बदल गई, इसलिए मैं रुक गया।",
            "The app didn’t open in time. I paused." to "ऐप समय पर नहीं खुला, इसलिए मैं रुक गया।",
            "Enable screen assistance first." to "पहले स्क्रीन सहायता चालू कीजिए।",
            "No phones connected." to "कोई फ़ोन जुड़ा नहीं है।",
            "That phone disconnected." to "वह फ़ोन डिस्कनेक्ट हो गया।",
            "Who should I call?" to "किसे कॉल करूँ?",
            "What would you like to look up?" to "क्या खोजना है?",
            "Blu is floating." to "ब्लू अब स्क्रीन पर है।",
            "Blu is hidden." to "ब्लू छिप गया है।",
            "Drawing ready. Tap Save PNG to keep it." to "चित्र तैयार है। रखने के लिए सेव पी एन जी दबाइए।",
        )

    private val shapes =
        listOf(
            """Starting navigation to (.+?)[.]""" to "$1 का नेविगेशन शुरू कर रहा हूँ।",
            """Showing the way to (.+?)[.]""" to "$1 का रास्ता दिखा रहा हूँ।",
            """Opening YouTube for (.+?)[.]""" to "YouTube पर $1 चला रहा हूँ।",
            """Opening (.+?)[.…]""" to "$1 खोल रहा हूँ।",
            """Sent the file to (.+)\.""" to "$1 को फ़ाइल भेज दी।",
            """Sent the photo to (.+)\.""" to "$1 को फ़ोटो भेज दी।",
            """(?:Message sent|Sent) to (.+)\.""" to "$1 को मैसेज भेज दिया।",
            """Searching (.+) for (.+?)[.…]""" to "$1 पर $2 खोज रहा हूँ।",
            """Searched (.+) for (.+)\.""" to "$1 पर $2 खोज लिया।",
            """I couldn’t find (.+?)\. What name should I look for\?""" to "$1 नहीं मिला। किस नाम से ढूँढूँ?",
            """I couldn’t find (.+?)\.""" to "$1 नहीं मिला।",
            """(.+) isn’t installed\.""" to "$1 इंस्टॉल नहीं है।",
            """Found (.+)\.""" to "$1 मिल गया।",
        )
            .map { (from, to) -> Regex(from) to to }

    val spoken = Regex("""\p{IsDevanagari}""")

    fun isHindi(text: String) = spoken.containsMatchIn(text)

    // Hindi verbs agree with the speaker, so the girl’s voice needs her own endings.
    private val feminine =
        listOf(
            "सकता हूँ" to "सकती हूँ",
            "रहा हूँ" to "रही हूँ",
            "दूँगा" to "दूँगी",
            "करूँगा" to "करूँगी",
            "नहीं पाया" to "नहीं पाई",
            "मैं रुक गया" to "मैं रुक गई",
            "बिना रुक गया" to "बिना रुक गई",
        )

    /** Null when Blu has no Hindi for this line. It is then said in English, never half and half. */
    fun of(text: String, girl: Boolean): String? {
        lines[text]?.let { line ->
            return if (girl) feminine.fold(line) { all, (he, she) -> all.replace(he, she) } else line
        }
        return shapes.firstNotNullOfOrNull { (shape, to) ->
            shape.matchEntire(text)?.let { m ->
                val line = if (girl) feminine.fold(to) { all, (he, she) -> all.replace(he, she) } else to
                line.replace(Regex("""\$(\d)""")) { m.groupValues[it.groupValues[1].toInt()] }
            }
        }
    }
}
