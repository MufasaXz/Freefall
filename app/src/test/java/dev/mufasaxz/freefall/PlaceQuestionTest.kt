package dev.mufasaxz.freefall

import dev.mufasaxz.freefall.PlaceQuestion.Kind
import dev.mufasaxz.freefall.PlaceQuestion.Spot
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Sky::class, qualifiers = "w360dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaceQuestionTest {
    private fun named(vararg names: String) = names.map { Spot.Named(it) }

    @Test
    fun distancesAreUnderstoodInManyWords() {
        for (said in listOf(
            "distance between Lake View Cafe and Grand Station", "what's the distance from Lake View Cafe to Grand Station", "how far is Grand Station from Lake View Cafe",
            "how far is it from Lake View Cafe to Grand Station", "how long does it take to get to Grand Station from Lake View Cafe", "Lake View Cafe se Grand Station kitna door hai",
            "Lake View Cafe se Grand Station ki doori batao", "tell me the driving distance between Lake View Cafe and Grand Station by car",
        )) {
            val q = PlaceQuestion.parse(said, false)
            assertEquals(said, Kind.DISTANCE, q?.kind)
            assertEquals(said, named("Lake View Cafe", "Grand Station"), q?.stops)
        }
        for (said in listOf("how far is Grand Station", "how far is the Grand Station from here", "distance to Grand Station", "how long to get to Grand Station", "Grand Station kitni door hai", "how far away is Grand Station by bike"))
            assertEquals(said, named("Grand Station"), PlaceQuestion.parse(said, false)?.stops)
    }

    @Test
    fun placesOnTheMapCanBePointedAt() {
        for ((said, spot) in listOf(
            "start direct to this place" to Spot.This, "start directions to this place on maps" to Spot.This, "take me there" to Spot.This, "navigate to it" to Spot.This,
            "take me to the second one" to Spot.Nth(2), "start navigation to the first restaurant" to Spot.Nth(1), "directions to the last one" to Spot.Nth(-1), "go to number three" to Spot.Nth(3),
            "take me to the nearest one" to Spot.Nth(1), "dusre wale ka raasta dikhao" to Spot.Nth(2), "let's go to the third place" to Spot.Nth(3),
        )) assertEquals(said, listOf(spot), PlaceQuestion.parse(said, true)?.stops)
        for (said in listOf("distance between these places", "what is the distance between them", "how far are these", "which one is closest", "which of Spice Hut, Lake View Cafe and Blue Door is the closest"))
            assertEquals(said, listOf(Spot.All), PlaceQuestion.parse(said, true)?.stops)
        assertEquals(listOf(Spot.Nth(1), Spot.Nth(3)), PlaceQuestion.parse("distance between the first one and the third one", true)?.stops)
    }

    /** Lessons, space and the page in front are not trips. */
    @Test
    fun otherQuestionsAreLeftAlone() {
        for (said in listOf(
            "distance between the points (1, 2) and (4, 6)", "find the distance between two parallel lines", "how far is the moon from earth", "how far is the sun",
            "distance between the plates of a capacitor", "how long does it take to charge the phone", "go to settings", "go back", "go home", "take me to the top", "go to checkout",
            "go to the next page", "open the second one", "how long to cook rice", "go to my profile", "take me to the settings page", "how far along is the project", "start recording", "how are you",
        )) assertNull(said, PlaceQuestion.parse(said, false))
        assertNull(PlaceQuestion.parse("go to the first one", false))
    }

    @Test
    fun placesNearbyAreUnderstoodInManyWords() {
        listOf(
            "search for good noodle restaurants near me", "find a good noodle place nearby", "where can i get good noodles near me", "best noodles near me", "I want to eat noodles, find a place near me",
            "any good noodle shop around here", "show me noodle restaurants around me", "is there a noodle shop close by", "good noodle restaurants near me", "suggest some good noodle restaurants near me",
            "mere paas acchi noodles ki dukan dikhao", "recommend a noodle place near me", "looking for a noodle place around me", "I'm hungry, find noodles near me", "noodle shops in my area",
        ).filterNot { Nearby.parse(it, false)?.query.orEmpty().contains("noodle") }.let { assertEquals(emptyList<String>(), it) }
        for (said in listOf("is there anyone near me", "find devices near me", "tell me a story", "find my phone")) assertNull(said, Nearby.parse(said, false))
    }

    @Test
    fun theRouteIsReadFromThePage() {
        assertEquals("5.2 km" to "14 min", PlaceQuestion.trip(listOf("Your location", "14 min (5.2 km)", "Start"))?.let { it.distance to it.time })
        assertEquals("585 km" to "5 hr 40 min", PlaceQuestion.trip(listOf("Drive mode: 5 hr 40 min", "585 km", "Fastest route"))?.let { it.distance to it.time })
        assertEquals("1,234 mi" to "18 hours", PlaceQuestion.trip(listOf("18 hours (1,234 mi)"))?.let { it.distance to it.time })
        assertNull(PlaceQuestion.trip(listOf("4.3 stars", "Open until 10 pm", "12 Hill Road")))
    }

    private fun maps(pkg: String, check: (PracticePhone, Maps, MutableList<android.content.Intent>) -> Unit) {
        val phone = PracticePhone(pkg, if (pkg == Directions.MAPS) "Maps" else "Chrome")
        try {
            val app = Maps(phone)
            val opened = mutableListOf<android.content.Intent>()
            phone.open = { opened += it; if (!app.asked(it.data)) app.map() }
            check(phone, app, opened)
            assertTrue(phone.log.toString(), phone.log.none { it.startsWith("WRONG") })
        } finally {
            phone.close()
        }
    }

    /** Taxi apps claim map links too. Only Maps, or a browser with the same map, may get them. */
    @Test
    fun withoutMapsTheBrowserShowsTheSameMap() = maps("com.android.chrome") { phone, app, opened ->
        val pm = org.robolectric.Shadows.shadowOf(phone.sky.packageManager)
        val taxi = android.content.ComponentName("com.example.taxi", "com.example.taxi.Main")
        pm.addActivityIfNotPresent(taxi).exported = true
        pm.addIntentFilterForActivity(taxi, android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT); addCategory(android.content.Intent.CATEGORY_BROWSABLE); addDataScheme("geo"); addDataScheme("google.navigation")
        })
        pm.addIntentFilterForActivity(android.content.ComponentName("com.android.chrome", "com.android.chrome.Main"), android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT); addCategory(android.content.Intent.CATEGORY_BROWSABLE); addDataScheme("https")
        })
        phone.say("search for good noodle restaurants near me")
        assertEquals("com.android.chrome", opened.last().`package`)
        assertEquals("www.google.com", opened.last().data?.host)
        assertTrue(phone.sky.status, "good noodle restaurants One" in phone.sky.status)
        phone.say("take me to the second one")
        assertEquals("com.android.chrome", opened.last().`package`)
        assertEquals("driving good noodle restaurants Two", app.where)
        phone.say("start navigation to Grand Station")
        assertEquals(opened.toString() + phone.sky.status, "driving Grand Station", app.where)
        assertTrue(opened.all { it.`package` == "com.android.chrome" })
    }

    @Test
    fun foundPlacesCanBeMeasuredAndVisited() = maps(Directions.MAPS) { phone, app, opened ->
        phone.say("find good noodle restaurants near me")
        assertTrue(phone.sky.status, "I found good noodle restaurants One, good noodle restaurants Two and" in phone.sky.status)
        phone.say("distance between the first one and the third one")
        assertEquals("From good noodle restaurants One to good noodle restaurants Three it’s 5.2 km, about 12 min by car.", phone.sky.status)
        phone.say("how far is the second one")
        assertEquals("good noodle restaurants Two is 5.2 km away, about 12 min by car.", phone.sky.status)
        phone.say("distance between these places")
        assertTrue(phone.sky.status, phone.sky.status.startsWith("Going through good noodle restaurants One, "))
        phone.say("find good noodle restaurants near me")
        app.away = listOf("2.4 km", "850 m", "1.1 mi")
        phone.say("find good noodle restaurants near me")
        phone.say("which one is closest")
        assertEquals("good noodle restaurants Two is the closest, 850 m away.", phone.sky.status)
        phone.say("how far is the nearest noodle restaurant")
        assertEquals("good noodle restaurants Two is 5.2 km away, about 12 min by car.", phone.sky.status)
        phone.say("find good noodle restaurants near me")
        phone.say("how far are these")
        assertTrue(phone.sky.status, phone.sky.status.startsWith("good noodle restaurants Two is 850 m, good noodle restaurants Three is 1.1 mi and"))
        phone.say("start directions to the second one")
        assertEquals(phone.sky.status, "driving good noodle restaurants Two", app.where)
        assertTrue(opened.all { it.`package` == Directions.MAPS })
    }

    @Test
    fun thisPlaceIsTheOneOnThePage() = maps(Directions.MAPS) { phone, app, _ ->
        phone.start { app.place("Lake View Cafe") }
        phone.say("start direct to this place")
        assertEquals(phone.sky.status, "driving Lake View Cafe", app.where)
        phone.start { app.place("City Museum") }
        phone.say("how far is it")
        assertEquals("City Museum is 5.2 km away, about 12 min by car.", phone.sky.status)
    }
}
