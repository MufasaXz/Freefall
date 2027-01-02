package dev.mufasaxz.freefall

import java.util.Locale

/** One downloaded file of the speech recognizer on this phone. [full] is its size once unpacked. */
internal data class SpeechPack(
    val name: String,
    override val size: Long,
    val full: Long,
    override val sha: String,
    private val spoken: String,
) : VoicePacks.Download {
    val languages = spoken.split(' ').filter(String::isNotEmpty)
    override val key get() = "hearing-$name"
    val file get() = if (this === SpeechPacks.LANGUAGE) "$name.bin" else "$name.tzf"
    override val url get() = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/${SpeechPacks.VERSION}/models/$file.gz"
}

/** The languages Freefall understands on the phone, and which files they need. Nothing here ships with the app. */
internal object SpeechPacks {
    const val VERSION = "cff162d1ec1a8cd3bd18ad1ac893c5718f9a4f98"

    /** Tells the languages apart. */
    val LANGUAGE = SpeechPack("tinylid", 3877996L, 4443098L, "40237963d6012b31ac8a62a3efe887f0a1a1a07ed6dd99bf0b3e48b739029876", "")

    val all = listOf(
        SpeechPack("hi-mr-ur", 31845582L, 42916681L, "e3e961db0dfb0fc7508b70015280a1e7aae97d5a458840ca08b7d475e59a94ed", "hi mr ur"),
        SpeechPack("en", 35370459L, 39890767L, "90099a89382206519d84202a902d818cac6779187932e2b1f4571c48ba314574", "en"),
        SpeechPack("en-es-it-pt", 32201841L, 36923569L, "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20", "en es it pt"),
        SpeechPack("en-ru-uk", 33400935L, 38257705L, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53", "en ru uk"),
        SpeechPack("en-fa", 30111631L, 34619127L, "026ec5da9f9eede7619f2c18e1fe2766a389dd6368f998572d2edc7cb9e36411", "en fa"),
        SpeechPack("en-km", 30127841L, 34618350L, "3c967ecf85208ef859f8610084df306b844f01a82f072aeda1413f960774d590", "en km"),
        SpeechPack("am", 36730123L, 41182851L, "51a75b6df8bdc1b1d220015c5a9849499dfe63b8e1c59b7e9d4fa5777f6bb827", "am"),
        SpeechPack("ar", 31288180L, 47732701L, "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3", "ar"),
        SpeechPack("be", 36771925L, 41182431L, "550c75a2e67f7d9a8f9a294a30d174ea3d4e6823035ce7905581f034c406f744", "be"),
        SpeechPack("bg-sr-hr-bs-sl-mk", 36792910L, 41178617L, "5a0818f88129b4ca15a6e5684901329a056661d9b8b8025d69ac8bb242d9d189", "bg sr hr bs sl mk"),
        SpeechPack("bn", 35834382L, 40115488L, "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791", "bn"),
        SpeechPack("el", 35845004L, 40113843L, "d3f8672c1908d2bcc34c92ee33b32ea89deea0c0e94559b923d5b4a7f3cc2361", "el"),
        SpeechPack("fa", 35815690L, 40114515L, "88dce8f9af55e337f325834222808017fe5764a35e5a8ac52375b4779808e71f", "fa"),
        SpeechPack("fr-de", 32274593L, 37013290L, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226", "fr de"),
        SpeechPack("gu-bn-pa-si-or-as", 38290793L, 42788832L, "5199fb8981ed019731d7baa1b078043607814b9c10ee76f0ef741a4583d9c83d", "gu bn pa si or as"),
        SpeechPack("he", 37799563L, 42249722L, "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365", "he"),
        SpeechPack("hu-fi-et", 37774766L, 42240304L, "1a9748a89206e1dd0d34111d36e9c26e6ce81118da9258287601adcaaebca353", "hu fi et"),
        SpeechPack("id-ms", 31307736L, 37020915L, "5f4dc3a9a59b4ffbac3dfcef3cbd487c1859cb3967f38c1400e7a85230ae7eac", "id ms"),
        SpeechPack("ja", 38764152L, 43302166L, "a45ae9ceefd835f445129186d305162ee40a2c7603b2c8bd762e4a51cbb303d7", "ja"),
        SpeechPack("ka-hy", 36813389L, 41183471L, "28977ea8f4dae34968e1bc8f717dc8c34773fdbad97e5991c4fa369e22e5d73b", "ka hy"),
        SpeechPack("kk-ky", 37766858L, 42249763L, "9af0bc3bb49824d7c5e02a9f81118b19d5d8984af75479a8ab18e8e0ccc7bd12", "kk ky"),
        SpeechPack("ko", 37771646L, 42241406L, "90628502ceb88b0d06f7d47a0d01f2a2c5be7ff5df940050c8a58837396a24f0", "ko"),
        SpeechPack("ku", 36787158L, 41178347L, "142e1985f19571e75761fecd7d40d27d67f6c21090e4245cdebbb28205b08ae8", "ku-Kurmanji ku-Sorani"),
        SpeechPack("lt-lv", 36807639L, 41175992L, "908d833e27a77289c20ff114b9567e45836d33eb7b79af037df649906b7d6991", "lt lv"),
        SpeechPack("mn", 36715471L, 41184009L, "4ad0c074a4996f2e7de27a96504b5967fb53dc218b1c701c7c7b34d87f50f295", "mn"),
        SpeechPack("my", 35838550L, 40117529L, "d0deec7b8c745e5f66424c3b98e745d300b0c5f881372a040216dfcbdffda7ce", "my"),
        SpeechPack("nl-sv-no-da-is-af", 38278216L, 42774575L, "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234", "nl sv no da is af"),
        SpeechPack("pl-cs-sk", 31813763L, 39697123L, "66ecf9a7b787e9dc77e8b1eb56357e38f309101ea8c531825b34961f8da891fd", "pl cs sk"),
        SpeechPack("ro-sq", 36809390L, 41175750L, "3ded1e7a2330cf38ebabbf1521d90f91ab6f3c32fbf01be009910fc190546d91", "ro sq"),
        SpeechPack("ta-te-kn-ml", 38749394L, 43324246L, "650a602c38c3472f0edc7aed79419fa059dc1b8887dc2e49e2333503add04853", "ta te kn ml"),
        SpeechPack("tg", 36742394L, 41182427L, "362f72d70df36b7c7dfeb78b440165d2c3035468dcb39eed0997aa371ebe2f69", "tg"),
        SpeechPack("th-lo", 36804870L, 41183271L, "0293cfe94a3a344c308365e348570427d6436f7bcc737da961d69eedc4c2b7d8", "th lo"),
        SpeechPack("tk", 36778359L, 41178490L, "17c8a03f92f6a80f3d20536fea81b685b8fe801f7b2226c767cf0f27fb27c967", "tk"),
        SpeechPack("tr-az", 31313496L, 37020527L, "8c24de3262e4615cb0734a32be7ebf9e48eaddf60d9a9bfd4f95d16bb0691a78", "tr az"),
        SpeechPack("tt-ba", 37754681L, 42248672L, "3417ec872ce7cd9fff0935534a01d788d05b66d5c3e1b6c84f2b46d020442052", "tt ba"),
        SpeechPack("uz", 34192838L, 39151265L, "28593eb4d94907077162a508c3953913e25ee1ae7e1c49888812e86e4a955546", "uz"),
        SpeechPack("vi", 36794068L, 41179177L, "57435cb0ccc03aabd571b15fe550dcb5474f7abc75d4e7f541aaa7d5cf6d25fe", "vi"),
        SpeechPack("yue", 39728127L, 44359429L, "8e7cce5aed5c546930259bb7f0eb5073b72194c2a403775b5b30e00c32fec29e", "yue"),
        SpeechPack("zh", 37248428L, 49852403L, "533cd1ccf30fc6f4e0308dfa81f80f0323bacc51a927c1850a24e7a8e176bb59", "zh-Hans zh-Hant"),
    )

    val languages = all.flatMap { it.languages }.distinct()

    /** The language’s name in that language, then in English. */
    fun title(code: String): String {
        val it = locale(code)
        val own = when (code) {
            "ku-Kurmanji" -> "Kurmancî"
            "ku-Sorani" -> "کوردیی ناوەندی"
            else -> it.getDisplayName(it).replaceFirstChar { c -> c.titlecase(it) }
        }
        val english = when (code) {
            "ku-Kurmanji" -> "Kurdish (Kurmanji)"
            "ku-Sorani" -> "Kurdish (Sorani)"
            else -> it.getDisplayName(Locale.ENGLISH)
        }
        return if (own.equals(english, true)) english else "$own  ·  $english"
    }

    private fun locale(code: String) = Locale.forLanguageTag(code)

    /** The recognizer’s code for a language of the phone. Null when it isn’t supported. */
    fun code(locale: Locale): String? {
        val code = when (val it = locale.language) {
            "iw" -> "he"
            "in" -> "id"
            "nb", "nn" -> "no"
            "ckb" -> "ku-Sorani"
            "ku", "kmr" -> if (locale.country == "IQ" || locale.country == "IR") "ku-Sorani" else "ku-Kurmanji"
            "zh" -> when {
                locale.script == "Hant" || locale.script.isEmpty() && locale.country in setOf("TW", "HK", "MO") -> "zh-Hant"
                else -> "zh-Hans"
            }
            else -> it
        }
        return code.takeIf { it in languages }
    }

    /**
     * What someone probably speaks: the languages of their phone, and English. In India also Hindi, whose
     * model follows Indian English and sentences that mix both.
     */
    fun usual(phone: List<Locale>, india: Boolean): List<String> {
        val own = phone.mapNotNull(::code)
        return (own.filter { it != "en" } + listOfNotNull("hi".takeIf { india }) + "en").distinct().let { it.take(MOST - 1) + "en" }.distinct()
    }

    /** The fewest files that cover all of [spoken]. Some hold several languages. */
    fun cover(spoken: List<String>): List<SpeechPack> {
        val left = spoken.filter { it in languages }.toMutableSet()
        val out = mutableListOf<SpeechPack>()
        while (left.isNotEmpty()) {
            // The first one listed wins a tie.
            val best = all.maxBy { p -> p.languages.count { it in left } }
            out += best
            left -= best.languages.toSet()
        }
        return out
    }

    /** Everything to download for [spoken]. One language needs nobody to tell it apart. */
    fun needed(spoken: List<String>) = cover(spoken).let { if (spoken.size > 1) listOf(LANGUAGE) + it else it }

    /** More languages than this make short sentences hard to tell apart. */
    const val MOST = 4
}
