package dev.mufasaxz.freefall

import java.io.File
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HearingTest {
    private val clip = ShortArray(16000) { (it % 200 * 40).toShort() }

    /** Knows what each language model would write down for the one sentence that is spoken. */
    private class Script(private val guess: Pair<String, Float>?, private val lines: Map<String, String>) : Ears {
        val asked = mutableListOf<String>()

        override fun language(pcm: ShortArray, among: List<String>) = guess

        override fun words(pcm: ShortArray, language: String) = lines[language].orEmpty().also { asked += language }
    }

    private fun hear(spoken: List<String>, script: Script) = runBlocking { Hearing(script, { spoken }, { true }).words(clip) }

    @Test
    fun aClearLanguageIsHeardOnce() {
        val script = Script("en" to .97f, mapOf("en" to "Search for wireless earphones on Amazon.", "hi" to "Search for wireless airphans on Amazon."))
        assertEquals(Heard("Search for wireless earphones on Amazon.", "en"), hear(listOf("hi", "en"), script))
        assertEquals(listOf("en"), script.asked)
    }

    @Test
    fun mixedSentencesBelongToHindi() {
        val script = Script("en" to .33f, mapOf("en" to "Calculator, callo.", "hi" to "Calculator खोलो."))
        assertEquals("Calculator खोलो.", hear(listOf("hi", "en"), script)?.words)
        assertEquals(listOf("hi"), script.asked)
    }

    @Test
    fun aDoubtfulSentenceIsTheOneThatIsARequest() {
        val script = Script("es" to .41f, mapOf("es" to "Ópen de calculéitor.", "en" to "Open the calculator."))
        assertEquals(Heard("Open the calculator.", "en"), hear(listOf("es", "en"), script))
        val spanish = Script("es" to .44f, mapOf("es" to "Abre la calculadora.", "en" to "Abbey la calculator."))
        assertEquals(Heard("Abre la calculadora.", "es"), hear(listOf("es", "en"), spanish))
    }

    @Test
    fun hindiLettersAreNeverReplacedByAnEnglishGuess() {
        val script = Script("en" to .3f, mapOf("hi" to "मौसम का हाल बताओ.", "en" to "Open the camera."))
        assertEquals(Heard("मौसम का हाल बताओ.", "hi"), hear(listOf("hi", "en"), script))
        assertEquals(listOf("hi"), script.asked)
        assertTrue(Heard("WhatsApp खोलो.", "hi").foreign)
        assertFalse(Heard("Open WhatsApp।", "hi").foreign)
        assertTrue(Heard("Abre la calculadora", "es").foreign)
    }

    @Test
    fun longerEnglishBelongsToTheEnglishModel() {
        val lines = mapOf("hi" to "The sate is made of bamboo and palm.", "en" to "The gate is made of bamboo and palm.")
        assertEquals(Heard("The gate is made of bamboo and palm.", "en"), hear(listOf("hi", "en"), Script("en" to .4f, lines)))
        assertEquals("hi", hear(listOf("hi", "en"), Script("hi" to .4f, lines))?.language)
        // A request the Hindi model already got needs no second try.
        val quick = Script("en" to .4f, mapOf("hi" to "Open WhatsApp.", "en" to "Open what's app?"))
        assertEquals(Heard("Open WhatsApp.", "hi"), hear(listOf("hi", "en"), quick))
    }

    @Test
    fun whatsAppIsWrittenTheUsualWay() {
        for (heard in listOf("HatsApp खोलो.", "Hats app खोलो.", "WhatsApp खोलो.")) {
            assertEquals("WhatsApp खोलो.", Hearing.tidy(heard))
            assertTrue(Hearing.understood(Hearing.tidy(heard)))
        }
        assertEquals("Open WhatsApp?", Hearing.tidy("Open what's app?"))
        assertTrue(Hearing.understood(Hearing.tidy("Open what’s app?")))
        assertEquals("What's apple pie made of?", Hearing.tidy("What's apple pie made of?"))
    }

    @Test
    fun aClippedOrderToOpenAnAppIsStillAnOrder() {
        for (heard in listOf("HatsApp खो.", "WhatsApp को.", "Telegram खोल", "कैमरा को।")) assertTrue(heard, Hearing.understood(Hearing.tidy(heard)))
        assertEquals("Hey Blu, YouTube खोलो.", Hearing.tidy("हे ब्लू, YouTube को."))
        for (said in listOf("Rohan को.", "WhatsApp को बंद करो.", "Settings को खोलो.", "को.")) assertEquals(said, Hearing.tidy(said))
        assertEquals("Brightness बढ़ाओ.", Hearing.tidy("Writness बढ़ाओ."))
        assertEquals("The witness कम बोला.", Hearing.tidy("The witness कम बोला."))
    }

    @Test
    fun theRequestIsWhatFollowsTheName() {
        assertEquals("टॉर्च चालू करो.", Commands.own("Hey Blu, टॉर्च चालू करो.", "Freefall", true))
        assertEquals("", Commands.own("Hey Blu।", "Freefall", true))
        assertNull(Commands.own("टॉर्च चालू करो.", "Freefall", true))
        assertEquals("टॉर्च चालू करो.", Commands.own("टॉर्च चालू करो.", "Freefall", false))
        for (said in listOf("Hey, Blue.", "K Blue.", "Hey Blu।", "Hay blue!")) assertTrue(said, Commands.verifiedBluGreeting("hebrew", said, "Freefall", "hey blue"))
        assertFalse(Commands.verifiedBluGreeting("the sky", "The sky is blue.", "Freefall", "hey blue"))
    }

    @Test
    fun oneLanguageNeedsNoGuess() {
        val script = Script(null, mapOf("ja" to "電卓を開いて。"))
        assertEquals(Heard("電卓を開いて。", "ja"), hear(listOf("ja"), script))
        assertNull(hear(listOf("ja"), Script(null, mapOf("ja" to "。"))))
    }

    @Test
    fun aMissingLibraryGivesWayToTheOtherRecognizers() {
        val hearing = Hearing(object : Ears {
            override fun language(pcm: ShortArray, among: List<String>) = null

            override fun words(pcm: ShortArray, language: String): String = throw UnsatisfiedLinkError()
        }, { listOf("en") }, { true })
        assertTrue(hearing.ready)
        assertNull(runBlocking { hearing.words(clip) })
        assertFalse(hearing.ready)
    }

    @Test
    fun theNameIsTheSameInEveryScript() {
        assertEquals("Hey Blu, Calculator खोलो.", Hearing.tidy(" हे ब्लू, Calculator खोलो."))
        assertEquals("Hey Blu calculator खोलो", Hearing.tidy("अरे blue calculator खोलो"))
        assertEquals("हे भगवान", Hearing.tidy("हे भगवान"))
        assertEquals("Hey Blu, WhatsApp खोलो.", Hearing.tidy("हिबलू, WhatsApp खोलो."))
        assertEquals("A blue shirt", Hearing.tidy("A blue shirt"))
    }

    @Test
    fun wordsKeepTheSpacingOfTheirLanguage() {
        assertEquals("Open the calculator.", PhoneEars.join("""[{"text":"Open"},{"text":"the"}]""" + "\n" + """[{"text":"calculator."}]""" + "\n"))
        assertEquals("부지런한 자", PhoneEars.join("""[{"text":"부"},{"text":"지","join":true},{"text":"런","join":true},{"text":"한","join":true},{"text":"자"}]"""))
        assertEquals("", PhoneEars.join(""))
    }

    @Test
    fun aPhoneBringsItsOwnLanguages() {
        fun usual(vararg tags: String, india: Boolean = false) = SpeechPacks.usual(tags.map(Locale::forLanguageTag), india)
        assertEquals(listOf("en"), usual("en-US"))
        assertEquals(listOf("hi", "en"), usual("en-IN", india = true))
        assertEquals(listOf("ta", "hi", "en"), usual("ta-IN", "en-IN", india = true))
        assertEquals(listOf("es", "en"), usual("es-MX"))
        assertEquals(listOf("zh-Hant", "en"), usual("zh-TW"))
        assertEquals(listOf("zh-Hans", "en"), usual("zh-Hans-CN"))
        assertEquals(listOf("no", "he", "id", "en"), usual("nb-NO", "iw-IL", "in-ID", "fr-FR"))
        assertEquals(listOf("en"), usual("cy-GB"))
    }

    @Test
    fun theFewestFilesCoverEveryLanguage() {
        fun files(vararg spoken: String) = SpeechPacks.cover(spoken.toList()).map { it.name }
        assertEquals(listOf("en"), files("en"))
        assertEquals(listOf("en-es-it-pt"), files("es", "en"))
        assertEquals(listOf("en-ru-uk"), files("ru", "en"))
        assertEquals(listOf("en-fa"), files("fa", "en"))
        assertEquals(setOf("hi-mr-ur", "en"), files("hi", "en").toSet())
        assertTrue(SpeechPacks.LANGUAGE in SpeechPacks.needed(listOf("hi", "en")))
        assertEquals(1, SpeechPacks.needed(listOf("en")).size)
        for (code in SpeechPacks.languages) assertTrue(code, SpeechPacks.cover(listOf(code)).single().languages.contains(code))
    }

    @Test
    fun everyLanguageHasANameAndOneSafeDownload() {
        assertTrue(SpeechPacks.languages.size >= 70)
        val names = SpeechPacks.languages.map(SpeechPacks::title)
        assertEquals(names.size, names.toSet().size)
        for ((code, name) in SpeechPacks.languages.zip(names)) assertFalse("$code $name", name.isBlank() || name.substringAfter("  ·  ").equals(code, true))
        for (pack in SpeechPacks.all + SpeechPacks.LANGUAGE) {
            assertTrue(pack.url, pack.url.startsWith("https://huggingface.co/") && SpeechPacks.VERSION in pack.url && pack.url.endsWith(".gz"))
            assertTrue(pack.name, pack.sha.matches(Regex("[0-9a-f]{64}")) && pack.size in 3_000_000L..40_000_000L && pack.full > pack.size)
        }
    }

    /** What the recognizer really wrote for spoken requests has to be understood, small mistakes included. */
    @Test
    fun spokenHindiAndHinglishBecomeRequests() {
        val lines = listOf(
            "Calculator खोलो.", "Amazon पे wireless earphones search करो.", "Checkout पे जाओ.", "Torch on करो.",
            "मेरे आसपास petrol pump ढूँढो.", "कल सुबह साढ़े छह बजे का alarm लगाओ.", "नीचे scroll करो.",
            "Notification settings खोलो.", "मेरी wishlist दिखाओ.", "इसको cart में डाल दो.", "टॉर्च ऑन करो.",
            "Rohan को WhatsApp पर मैसेज भेजो कि मैं 10 मिनट लेट आऊंगा.",
        )
        for (line in lines) assertTrue(line, Hearing.understood(line))
    }

    @Test
    fun otherLanguagesAreTranslatedButNeverIntoSomethingRisky() {
        assertFalse(SpokenLanguage.interpret("Abre la calculadora"))
        assertTrue(SpokenLanguage.interpret("Abre la calculadora", "es"))
        assertFalse(SpokenLanguage.interpret("Open the calculator", "en"))
        assertTrue("Spanish" in SpokenLanguage.instruction("Abre la calculadora", "es"))
        assertTrue("Hindi or Hinglish" in SpokenLanguage.instruction("कैमरा खोलो"))
        assertEquals("open the calculator", SpokenLanguage.accept("Abre la calculadora", "open the calculator", "es"))
        assertEquals("Borra todo", SpokenLanguage.accept("Borra todo", "delete everything", "es"))
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test
    fun theListShowsWhatIsChosenAndNeverMoreThanFits() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        app.setTheme(android.R.style.Theme_Material_Light)
        val chosen = mutableListOf("hi", "en")
        val list = LanguageList(app, chosen)
        fun lay() {
            list.measure(android.view.View.MeasureSpec.makeMeasureSpec(720, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(900, android.view.View.MeasureSpec.EXACTLY))
            list.layout(0, 0, 720, 900)
        }
        lay()
        System.getenv("SKY_RENDER_DIR")?.let { dir ->
            val image = android.graphics.Bitmap.createBitmap(720, 900, android.graphics.Bitmap.Config.ARGB_8888)
            image.eraseColor(0xfff4f1ff.toInt())
            list.draw(android.graphics.Canvas(image))
            File(dir, "languages.png").outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        list.tap("ta")
        list.tap("bn")
        assertEquals(listOf("hi", "en", "ta", "bn"), chosen)
        list.tap("fr")
        assertEquals(SpeechPacks.MOST, chosen.size)
        for (code in listOf("hi", "en", "ta", "bn")) list.tap(code)
        assertEquals(listOf("bn"), chosen)
    }

    /** Downloads two languages from the real server when SKY_PACK_LIVE is 1. */
    @Test
    fun languagesArriveFromTheServer() {
        org.junit.Assume.assumeTrue(System.getenv("SKY_PACK_LIVE") == "1")
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            val packs = VoicePacks(dir)
            val steps = mutableListOf<DownloadStep>()
            runBlocking { packs.ensureHearing(listOf("hi", "en")) { steps += it } }
            assertTrue(packs.heard(listOf("hi", "en")))
            assertTrue(steps.last().ready && steps.map { it.percent }.let { it == it.sorted() })
            File(dir, "voice-015").mkdirs()
            val old = File(dir, "voice-015/commands.bin").apply { writeText("old") }
            packs.tidy(listOf("en"))
            assertFalse(old.exists() || packs.file(SpeechPacks.cover(listOf("hi")).single()).exists())
            assertTrue(packs.heard(listOf("en")))
            println("LIVE ${File(dir, "hearing").list()!!.toList()} ${steps.size} steps")
        } finally {
            dir.deleteRecursively()
        }
    }

    /** Runs the real models on a computer: SKY_SPEECH_LIB, SKY_SPEECH_HOME with the installed files, SKY_SPEECH_CLIPS. */
    @Test
    fun realModelsHearRealSpeech() {
        val library = System.getenv("SKY_SPEECH_LIB")
        org.junit.Assume.assumeTrue(library != null)
        val home = File(System.getenv("SKY_SPEECH_HOME"))
        val packs = VoicePacks(home)
        val spoken = listOf("hi", "en")
        assertTrue(packs.heard(spoken))
        val hearing = Hearing(PhoneEars(packs, { File(home, "hearing/voice.onnx") }, { System.load(library) }), { spoken }, packs::heard)
        for (file in File(System.getenv("SKY_SPEECH_CLIPS")).listFiles()!!.filter { it.extension == "wav" }.sorted()) {
            val data = java.nio.ByteBuffer.wrap(file.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply { position(44) }.asShortBuffer()
            val pcm = ShortArray(data.remaining()).also(data::get)
            val began = System.nanoTime()
            val heard = runBlocking { hearing.words(pcm) }
            assertTrue(hearing.ready)
            println("${file.name} ${(System.nanoTime() - began) / 1_000_000} ms ${heard?.language} ${heard?.words} | understood=${Hearing.understood(heard?.words.orEmpty())}")
        }
    }
}
