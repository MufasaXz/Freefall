package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test

class RowRequestTest {
    @Test
    fun onlyExplicitPositionsAndUniqueOrderedRows() {
        val second = RowRequest(2)
        assertEquals(second, RowRequest.parse(Commands.request("Dusra result kholo")))
        assertEquals(second, RowRequest.parse("open the 2nd result"))
        assertEquals(RowRequest(3, true), RowRequest.parse("highlight the third item"))
        for (word in
            listOf(
                "second opinion",
                "type open first item",
                "open 3 items",
                "open first item and pay",
                "open item 0",
            )) assertNull(RowRequest.parse(word))
        val a = RowRequest.Row(9, 2, 0, 50, 150, "One")
        val b = RowRequest.Row(11, 2, 1, 151, 251, "Two")
        assertEquals(b, second.target(listOf(b, a)))
        for (bad in
            listOf(
                b.copy(list = 3),
                b.copy(order = 2),
                b.copy(top = 145),
                b.copy(label = "One"),
                b.copy(label = "Sponsored"),
                b.copy(label = "Add to Cart"),
                b.copy(label = "Sign in"),
            )) assertNull(second.target(listOf(a, bad)))
    }

    @Test
    fun numberedGoogleLinksExcludeAdsAndMatchTheCurrentQuery() {
        val route =
            GoogleRoute.parse("Open Google and search for Jaipur then open the third result")!!
        val links =
            listOf("Sponsored", "Visit Jaipur", "Jaipur hotels", "Jaipur travel").map {
                Control(it, link = true, clickable = true)
            }
        val current = Control("Jaipur", editable = true, value = "Jaipur")
        assertEquals(4, route.result(Page(8, listOf(current) + links)))
        assertNull(route.result(Page(8, links)))
        assertNull(route.result(Page(8, listOf(current) + links.take(3))))
    }

    @Test
    fun packageLaunchAndShoppingAppsResolveWithoutPartialLabelGuesses() {
        val real = Launcher(Shop.AMAZON.pkg, "Amazon India shopping and payments")
        val clone = Launcher("sample", "Amazon")
        val apps = listOf(real, clone)
        assertEquals(real, Apps.matches(Shop.AMAZON.pkg, apps, false).single())
        assertEquals(real, Apps.matches("Amazon", apps, false).single())
        assertNull(Apps.matches("Amazon clothes", apps, false).singleOrNull())
    }
}
