package dev.mufasaxz.freefall

/** Bind spoken names to installed apps before considering screen labels. */
internal object SocialApps {
    const val names =
        """(?:facebook messenger|messenger|facebook|fb|instagram|insta|ig|x|twitter|reddit|snap ?chat|threads|linked ?in|pinterest|tik ?tok|share ?chat|moj|discord|signal|true ?caller|slack|microsoft teams|ms teams|teams|viber|line|quora|tumblr|blue ?sky|mastodon|kakao ?talk|we ?chat|zalo|imo|arattai|google ?chat|vk|qq|botim|bip|threema|element|telegram ?x|facebook ?lite|instagram ?lite)"""
    val packages =
        mapOf(
            "facebook" to "com.facebook.katana",
            "messenger" to "com.facebook.orca",
            "instagram" to Apps.INSTAGRAM,
            "x" to "com.twitter.android",
            "reddit" to "com.reddit.frontpage",
            "snapchat" to "com.snapchat.android",
            "threads" to "com.instagram.barcelona",
            "linkedin" to "com.linkedin.android",
            "pinterest" to "com.pinterest",
            "tiktok" to "com.zhiliaoapp.musically",
            "sharechat" to "in.mohalla.sharechat",
            "moj" to "in.mohalla.video",
            "discord" to "com.discord",
            "signal" to "org.thoughtcrime.securesms",
            "messages" to "com.google.android.apps.messaging",
            "truecaller" to "com.truecaller",
            "slack" to "com.Slack",
            "teams" to "com.microsoft.teams",
            "viber" to "com.viber.voip",
            "line" to "jp.naver.line.android",
            "quora" to "com.quora.android",
            "tumblr" to "com.tumblr",
            "bluesky" to "xyz.blueskyweb.app",
            "mastodon" to "org.joinmastodon.android",
            "kakaotalk" to "com.kakao.talk",
            "wechat" to "com.tencent.mm",
            "qq" to "com.tencent.mobileqq",
            "zalo" to "com.zing.zalo",
            "imo" to "com.imo.android.imoim",
            "arattai" to "com.aratai.chat",
            "googlechat" to "com.google.android.apps.dynamite",
            "vk" to "com.vkontakte.android",
            "botim" to "im.thebot.messenger",
            "bip" to "com.turkcell.bip",
            "threema" to "ch.threema.app",
            "element" to "im.vector.app",
            "telegramx" to "org.thunderdog.challegram",
            "facebooklite" to "com.facebook.lite",
            "instagramlite" to "com.instagram.lite",
        )
    val chats =
        setOf(Apps.WA, Apps.TG, Apps.BUSINESS) +
            listOf("signal", "messenger", "slack", "discord", "teams", "line", "viber", "snapchat", "kakaotalk", "wechat", "qq", "zalo", "imo", "arattai", "googlechat", "vk", "botim", "bip", "threema", "element", "telegramx")
                .map(packages::getValue)
    val profiles =
        listOf(
                "instagram",
                "x",
                "linkedin",
                "reddit",
                "threads",
                "tiktok",
                "pinterest",
                "bluesky",
                "facebook",
                "facebooklite",
                "instagramlite",
            )
            .map(packages::getValue)
            .toSet()
    private val chatWords =
        Regex(
            """(?i)\b(?:send|type|message|msg|text|draft|write|chat|dm|contact|channel|group|grp|saying|read latest)\b"""
        )

    fun conversation(action: String) = chatWords.containsMatchIn(action)

    private val browse =
        Regex(
            """(?i)^(?:open |in |on |use )?($names)(?: app)?[, ]+(?:(?:and then|then|and|to) )?(?:search(?: for)?|find|look up) (.{1,180})$"""
        )
    private val after =
        Regex("""(?i)^(?:search(?: for)?|find|look up) (.{1,180}?) (?:on|in|using) ($names)$""")

    fun lookup(words: String): Pair<String, String>? {
        val input = words.trim().trimEnd('.', '!', '?')
        val (name, query) =
            browse.matchEntire(input)?.let { it.groupValues[1] to it.groupValues[2] }
                ?: after.matchEntire(input)?.let { it.groupValues[2] to it.groupValues[1] }
                ?: return null
        if (
            Regex(
                    """(?i)\b(?:and then|then|and (?:send|open|tap|select|follow|type|play|like|write|message))\b"""
                )
                .containsMatchIn(query) || !ChatIntent.safe(query)
        )
            return null
        return name to query
    }
}
