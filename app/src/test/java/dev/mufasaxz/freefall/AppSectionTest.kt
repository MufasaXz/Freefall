package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class AppSectionTest {
    @Test
    fun localOrExplicitApp() {
        val tg = AppSection(Apps.TG, true)
        assertEquals(tg, AppSection.parse("open settings", Apps.TG))
        assertEquals(tg, AppSection.parse("open Telegram settings", Apps.WA))
        assertEquals(tg, AppSection.parse("go to settings in Telegram", null))
        assertNull(AppSection.parse("open phone settings", Apps.TG))
        assertNull(AppSection.parse("open settings", null))
        assertNull(AppSection.parse("type open settings", Apps.TG))
        assertEquals(AppSection(Apps.WA, false), AppSection.parse("go to status", Apps.WA))
        assertEquals("Rakesh", AppSection.parse("open Rakesh’s status", Apps.WA)?.person)
        assertEquals("Rakesh", AppSection.parse("open status of Rakesh in WhatsApp", null)?.person)
        assertEquals("John", AppSection.parse("open WhatsApp then open John status", null)?.person)
        assertNull(AppSection.parse("check battery status", Apps.BUSINESS))
        assertNull(AppSection.parse("open John's status", Apps.TG))
    }

    @Test
    fun actualMenusAndDistinctStatusRowsOnly() {
        val tg = AppSection(Apps.TG, true)
        val fake = Control("Settings", "message_text", clickable = true)
        assertNull(tg.settingsRow(Page(1, listOf(fake, Control("New group")))))
        assertEquals(
            1,
            tg.settingsRow(
                Page(1, listOf(Control("Saved messages"), Control("Settings", clickable = true)))
            ),
        )
        val wa = AppSection(Apps.WA, false, "Rakesh")
        val status = Control("Rakesh", "status_contact_name", clickable = true)
        assertEquals(0, wa.statusRow(Page(1, listOf(status))))
        assertNull(wa.statusRow(Page(1, listOf(status, status))))
        assertNull(wa.statusRow(Page(1, listOf(status.copy(id = "message_text")))))
        assertNull(wa.updates(Page(1, listOf(Control("Status", clickable = true)))))
    }
}
