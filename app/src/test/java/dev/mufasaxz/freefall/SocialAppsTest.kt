package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class SocialAppsTest {
    @Test
    fun galleryAndProfileShortcuts() {
        val albums = Launcher("com.miui.gallery", "Albums")
        assertEquals(albums, Apps.matches("galkery", listOf(albums)).single())
        for (alias in listOf("TG", "ig", "insta")) assertNotNull(Apps.packageFor(alias))
        val a = ProfileAction.parse("Open insta search gndainsaan and follow first person")!!
        assertTrue(a.first && a.follow)
        assertEquals(
            "phone 2",
            ProfileAction.parse("copy their profile url and send it to phone 2")?.destination?.to,
        )
        assertEquals(Apps.TG, WhatsAppCall.parse("video call Bhaiya on tg")?.pkg)
        assertEquals(
            "org.thoughtcrime.securesms",
            WhatsAppCall.parse("open Signal then call Meera")?.pkg,
        )
    }

    @Test
    fun playOnlyInstallsOnVerifiedFreeListing() {
        val item = AppLinks.parse("open play store and search for Subway Surfers and install it")!!
        assertTrue(item.install)
        val title = Control("Subway Surfers", top = true)
        val free = Control("Install", clickable = true)
        assertEquals(1, item.installButton(Page(9, listOf(title, free))))
        assertNull(item.installButton(Page(9, listOf(title, free.copy(label = "₹30")))))
        assertNull(item.installButton(Page(9, listOf(title.copy(label = "Subway Surf"), free))))
        assertEquals(
            "phone 3",
            AppLinks.parse("share the Play Store link for Telegram to phone 3")?.destination?.to,
        )
    }

    @Test
    fun routeEachServiceByPackageAndKeepLiteralText() {
        for ((label, pkg) in SocialApps.packages) {
            val spoken = if (label == "teams") "Microsoft Teams" else label
            assertEquals(pkg, Apps.matches(spoken, listOf(Launcher(pkg, "unrelated"))).single().pkg)
            if (label == "messages") continue
            val send = Requests.parse("send Hello! to Meera on $spoken") as? Request.Chat
            assertEquals(label, Request.Chat(pkg, "Meera", "Hello!", true), send)
            assertEquals(
                label,
                pkg,
                FollowUp.parse("share this picture with Meera via $spoken")?.app,
            )
            assertEquals(label, spoken to "Red Fort", SocialApps.lookup("find Red Fort in $spoken"))
        }
        assertEquals(
            FollowUp.SMS,
            FollowUp.parse("send this message to Meera on Google Messages")?.app,
        )
        assertEquals(Apps.YOUTUBE, FollowUp.parse("share this image on YouTube")?.app)
        assertNull(Requests.parse("open Slack and search for android"))
        assertNull(SocialApps.lookup("search Slack for Blu and send a message"))
    }

    @Test
    fun privateChatRequiresATitleAndComposer() {
        val page =
            Page(
                42,
                listOf(
                    Control("Asha", "thread_name", top = true),
                    Control(
                        "",
                        "compose_text",
                        editable = true,
                        hint = "Signal message",
                        value = "Hello",
                    ),
                    Control("Send", "send_button", clickable = true),
                ),
            )
        val message = Request.Chat("org.thoughtcrime.securesms", "Asha", "Hello", true)
        assertEquals(2, page.sendButton(message, 42))
        assertNull(page.sendButton(message.copy(recipient = "Raj"), 42))
        assertNull(
            Page(
                    42,
                    page.controls.map {
                        if (it.editable) it.copy(id = "", hint = "Write a comment") else it
                    },
                )
                .sendButton(message, 42)
        )
    }
}
