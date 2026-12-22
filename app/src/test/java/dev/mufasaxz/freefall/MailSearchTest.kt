package dev.mufasaxz.freefall

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MailSearchTest {
    @Test
    fun targetsTheMailboxForNamesSubjectsOrKeywords() {
        for ((text, query) in
            mapOf(
                "Open Gmail and search for emails from Maya Singh about tickets" to
                    "from:\"Maya Singh\" tickets",
                "find unread emails from dev@example.org with attachments in Gmail" to
                    "is:unread has:attachment from:dev@example.org",
                "find the email with subject Summer Plans in Gmail app" to
                    "subject:\"Summer Plans\"",
                "search gmail for train booking" to "train booking",
                "look for an email from maya at example dot com" to "from:maya@example.com",
                "in gmail find mail from Mira with subject Flight details" to
                    "from:\"Mira\" subject:\"Flight details\"",
                "find starred emails with attachments" to "is:starred has:attachment",
                "open gnail and search hotel booking" to "hotel booking",
                "find the email in Gmail from Google about a subscription" to
                    "from:\"Google\" a subscription",
                "open Gmail and then look up the last mail from Anil containing invoice" to
                    "from:\"Anil\" invoice",
                "find my sent messages to anu at the rate example dot org in Gmail" to
                    "in:sent to:anu@example.org",
                "find unread emails in Gmail from Maya about tickets in the past week" to
                    "is:unread newer_than:7d from:\"Maya\" tickets",
                "find mail with attachments from the last 30 days" to
                    "newer_than:30d has:attachment",
            )) {
            val parsed = requireNotNull(MailSearch.parse(text)) { text }
            assertEquals(text, MailSearch(query, false), parsed)
            val app = parsed.appIntent()
            assertEquals(FollowUp.GMAIL, app.getPackage())
            assertEquals(Intent.ACTION_SEARCH, app.action)
            assertEquals(query, app.getStringExtra(SearchManager.QUERY))
        }
    }

    @Test
    fun webSearchNeverSendsTheQueryToPublicGoogle() {
        for (text in
            listOf(
                "find email about Travel & Rail on Google website",
                "open Gmail website and search Travel & Rail",
                "search for Travel & Rail in Gmail website",
                "on the Google website find emails about Travel & Rail",
                "find the email on Google website about Travel & Rail",
                "open Chrome and search for emails about Travel & Rail",
            )) {
            val search = requireNotNull(MailSearch.parse(text)) { text }
            assertTrue(search.web)
            val uri = search.webIntent().data!!
            assertEquals("mail.google.com", uri.host)
            assertNull(uri.query)
            assertEquals("search/Travel & Rail", uri.fragment)
        }
    }

    @Test
    fun spokenRequestTargetsGmailAndWebRequestsUseTheBrowser() {
        val sky = RuntimeEnvironment.getApplication() as Sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .commit()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        try {
            val pm = shadowOf(sky.packageManager)
            fun install(pkg: String, action: String, category: String) {
                val component = ComponentName(pkg, "TestActivity")
                pm.addActivityIfNotPresent(component).exported = true
                pm.addIntentFilterForActivity(
                    component,
                    IntentFilter(action).apply {
                        addCategory(Intent.CATEGORY_DEFAULT)
                        addCategory(category)
                        if (action == Intent.ACTION_VIEW) {
                            addDataScheme("https")
                            if (pkg == FollowUp.GMAIL) addDataAuthority("mail.google.com", null)
                        }
                    },
                )
            }
            install(FollowUp.GMAIL, Intent.ACTION_SEARCH, Intent.CATEGORY_DEFAULT)
            install(FollowUp.GMAIL, Intent.ACTION_VIEW, Intent.CATEGORY_BROWSABLE)
            install("test.browser", Intent.ACTION_VIEW, Intent.CATEGORY_BROWSABLE)
            host.get().submitVoice("Hey Blu, find emails in Gmail from Ravi about tickets")
            val app = requireNotNull(shadowOf(sky).nextStartedActivity)
            assertEquals(FollowUp.GMAIL, app.`package`)
            assertEquals("from:\"Ravi\" tickets", app.getStringExtra(SearchManager.QUERY))
            sky.engine.run("Find my email with subject Flight Details on the Google website")
            val web = requireNotNull(shadowOf(sky).nextStartedActivity)
            assertEquals("test.browser", web.`package`)
            assertEquals("mail.google.com", web.data?.host)
            assertEquals("search/subject:\"Flight Details\"", web.data?.fragment)
            sky.engine.run("Find emails from Ravi and delete them")
            assertNull(shadowOf(sky).nextStartedActivity)
        } finally {
            host.pause().stop().destroy()
        }
    }

    @Test
    fun preserveUnrelatedActions() {
        for (s in
            listOf(
                "open gmail",
                "find a contact",
                "search WhatsApp for Tanya",
                "write an email to Mira",
                "open gmail and compose a letter",
                "email this to me",
                "find best laptop on Google website",
                "how to search Gmail",
                "find messages from Alice on Telegram",
            )) assertNull(s, MailSearch.parse(s))
        assertTrue(MailSearch.parse("find emails from Mira and delete them")!!.query.isEmpty())
        assertTrue(MailSearch.parse("find emails containing my password")!!.query.isEmpty())
    }
}
