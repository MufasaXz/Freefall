package dev.mufasaxz.freefall

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WebPictureTest {
    @Test
    fun aSubjectIsLookedUpWholeAndThenByItsMainWords() {
        assertEquals(listOf("harbour"), WebPicture.titles("a harbour"))
        assertEquals(listOf("old stone bridge", "stone bridge", "bridge"), WebPicture.titles("the old stone bridge"))
        assertEquals(listOf("lantern on a windowsill", "lantern"), WebPicture.titles("a lantern on a windowsill"))
        assertTrue(WebPicture.titles("a | b").none { '|' in it })
    }

    @Test
    fun theClosestArticleWithARealPictureIsUsed() {
        fun page(title: String, name: String, url: String) =
            """{"title":"$title","pageimage":"$name","thumbnail":{"source":"$url"}}"""
        val host = "https://thumb.wikimedia.org/a.jpg"
        fun reply(vararg pages: String) =
            """{"query":{"normalized":[{"from":"stone bridge","to":"Stone bridge"},{"from":"bridge","to":"Bridge"}],"redirects":[{"from":"Stone bridge","to":"Arch bridge"}],"pages":[${pages.joinToString(",")}]}}"""
        val titles = listOf("old stone bridge", "stone bridge", "bridge")
        assertEquals("Arch bridge", WebPicture.choose(reply(page("Bridge", "b.jpg", host), page("Arch bridge", "a.jpg", host)), titles)?.title)
        assertEquals("Bridge", WebPicture.choose(reply(page("Bridge", "b.jpg", host), page("Arch bridge", "Arch_logo.png", host)), titles)?.title)
        assertNull(WebPicture.choose(reply(page("Bridge", "b.jpg", "https://example.test/b.jpg")), titles))
        assertNull(WebPicture.choose("""{"batchcomplete":true}""", titles))
    }
}
