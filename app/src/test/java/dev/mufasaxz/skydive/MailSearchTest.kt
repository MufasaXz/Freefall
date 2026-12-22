package dev.mufasaxz.skydive

import android.app.SearchManager
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
