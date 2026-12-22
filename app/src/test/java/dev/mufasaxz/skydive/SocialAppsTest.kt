package dev.mufasaxz.skydive

import org.junit.Assert.*
import org.junit.Test

class SocialAppsTest {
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
