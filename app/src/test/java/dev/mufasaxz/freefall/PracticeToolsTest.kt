package dev.mufasaxz.freefall

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Everyday requests in maps, a clock, a recorder, a calculator and the first three practice apps. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
abstract class PracticeRequests : PracticeRounds() {
    /** What is said, and what has to be true afterwards. */
    internal class Case<T>(val said: String, val good: (T) -> Boolean)

    private val quiet: (PracticePhone) -> Unit = {}

    internal fun <T> try1(name: String, pkg: String, label: String, case: Case<T>, limit: Long, make: (PracticePhone) -> T, open: (T, android.content.Intent) -> Unit, state: (T) -> String, trouble: (PracticePhone) -> Unit = quiet, watch: Boolean = false) {
        val phone = PracticePhone(pkg, label)
        try {
            val app = make(phone)
            phone.open = { open(app, it) }
            trouble(phone)
            phone.trace = watch
            val ms = phone.say(case.said)
            // A Save button that shows nothing may have worked. Saying so is right, pressing it again is not.
            val honest = trouble !== quiet && Regex("I pressed (?:Save|Share|Play)\\b.* didn’t change\\.").matches(phone.sky.status)
            note(name, phone, ms, limit, if (case.good(app) || honest) null else state(app))
        } finally {
            phone.close()
        }
    }

    internal fun <T : SmallApp> all(kind: String, pkg: String, label: String, cases: List<Case<T>>, make: (PracticePhone, Press) -> T, start: (T) -> Unit) {
        fun open(app: T, i: android.content.Intent) {
            if (!(app is Maps && app.asked(i.data)) && app.where.isEmpty()) start(app)
        }
        fun state(app: T) = "at ${app.where} after ${app.log}"
        val only = System.getenv("FREEFALL_SAY")
        for (case in cases) if (only == null || only == case.said) try1(case.said, pkg, label, case, 9_000, { make(it, Press.CLICK) }, ::open, ::state, watch = only != null)
        finish(kind)
    }

    /** The same requests while the app is slow, loses a press or only answers to a finger. */
    internal fun <T : SmallApp> many(kind: String, pkg: String, label: String, cases: List<Case<T>>, make: (PracticePhone, Press) -> T, start: (T) -> Unit) {
        val dice = kotlin.random.Random(seed())
        for (n in 1..rounds(24)) {
            val case = cases.random(dice)
            val press = Press.entries.random(dice)
            var told = ""
            val luck = kotlin.random.Random(dice.nextInt())
            // Every step may take up to a second longer in a slow app.
            val limit = 14_000L + 2_600 * case.said.split(Regex(" and | then |, | \\d")).size
            try1("$n $press “${case.said}”", pkg, label, case, limit, { make(it, press) },
                { app, i -> if (!(app is Maps && app.asked(i.data)) && app.where.isEmpty()) start(app) }, { "at ${it.where} after ${it.log} with $told" }, { told = it.trouble(luck) }, watched(n))
        }
        finish("many-$kind")
    }
}

class PracticeMapsTest : PracticeRequests() {
    private fun at(where: String) = { m: Maps -> m.where.equals(where, true) }

    private val inside = listOf(
        Case("open Maps and click on Restaurants", at("results Restaurants")), Case("open Maps, click on layers and then click on satellite") { it.layer == "Satellite" },
        Case("open Maps, open layers, turn on traffic and close it") { it.traffic && it.where == "map" }, Case("open Maps and go to saved", at("saved")),
        Case("open Maps and click on saved then click on favourites") { "favourites" in it.log }, Case("open Maps and click on directions", at("route  Driving")),
        Case("open Maps, search city museum, open City Museum and click directions", at("route City Museum Driving")), Case("open Maps, search central park and save it") { it.saved == listOf("Central Park") },
        Case("open Maps, search city museum, click on City Museum, click on directions, click on walking and click start", at("driving City Museum")),
        Case("open Maps, search museum, open the second one and click on reviews") { it.where == "place Museum Road Bakery" && "tab Reviews" in it.log }, Case("open Maps and click on my profile then offline maps", at("offline")),
        Case("open Maps and click my location") { "centred" in it.log }, Case("open Maps, search central park, click on Central Park, press start then press exit", at("map")),
        Case("open Maps and click on contribute then click on write review") { "write review" in it.log }, Case("open Maps, search restaurants, open the second one and click save") { it.saved == listOf("restaurants Two") },
        Case("open Maps and search city museum", at("results city museum")), Case("search city museum on Maps", at("results city museum")), Case<Maps>("Maps kholo aur city museum search karo", at("results city museum")),
    )
    private val nearby = listOf(
        Case("find restaurants near me", at("results restaurants")), Case("restaurants near me", at("results restaurants")), Case("show me cafes near me", at("results cafes")), Case("nearest ATM", at("results ATM")),
        Case("find the nearest petrol pump", at("results petrol pump")), Case("find a hotel near City Museum on Maps", at("results hotel near City Museum")), Case("find restaurants", at("results restaurants")), Case("is there any hospital nearby", at("results hospital")),
        Case("where is the closest pharmacy", at("results pharmacy")), Case("open Maps and find restaurants near me", at("results restaurants")), Case("open Maps, find restaurants and open the first one", at("place restaurants One")),
        Case("find restaurants on Maps and get directions to the first one", at("route restaurants One Driving")), Case("find pharmacies near me and open the first one", at("place pharmacies One")), Case("mere paas restaurants dhundo", at("results restaurants")),
        Case("sabse paas wala ATM", at("results ATM")), Case("navigate to City Museum", at("driving City Museum")), Case("directions to City Museum", at("route City Museum Driving")), Case("take me to Central Park", at("driving Central Park")),
        Case<Maps>("find parking near me and open the second one", at("place parking Two")),
    )
    /** Another maps app has no link to open, so its pages have to be used. */
    private val other = inside.map { Case(it.said.replace("Maps", "Wayfinder"), it.good) }

    @Test fun placesAreFoundAndOpened() = all("maps", Directions.MAPS, "Maps", inside + nearby, ::Maps) { it.map() }
    @Test fun anotherMapIsUsedByHand() = all("wayfinder", "com.wayfinder.maps", "Wayfinder", other, ::Maps) { it.map() }
    @Test fun manyThingsGoWrongInMaps() = many("maps", Directions.MAPS, "Maps", inside + nearby, ::Maps) { it.map() }
}

class PracticeWayfinderTest : PracticeRequests() {
    private val cases = listOf(
        Case<Maps>("open Wayfinder and search city museum") { it.where == "results city museum" }, Case("open Wayfinder, search central park and save it") { it.saved == listOf("Central Park") },
        Case("open Wayfinder, open layers, turn on traffic and close it") { it.traffic && it.where == "map" }, Case("open Wayfinder, search city museum, open City Museum and click directions") { it.where == "route City Museum Driving" },
        Case("open Wayfinder and click on saved then click on want to go") { "want to go" in it.log },
    )

    @Test fun manyThingsGoWrongInAnotherMap() = many("wayfinder", "com.wayfinder.maps", "Wayfinder", cases, ::Maps) { it.map() }
}

class PracticeClockTest : PracticeRequests() {
    private val cases = listOf(
        Case<Clock>("open Clock and go to stopwatch") { it.where == "stopwatch" }, Case("open Clock and click on stopwatch then click start") { it.running }, Case("open Clock, click on stopwatch, press start, press lap, press lap and press pause") { it.log == listOf("started", "lap", "lap", "paused") },
        Case("start the stopwatch") { it.running }, Case("open Clock and start the stopwatch") { it.running }, Case("open Clock, click timer, press 5, press 00 and press start") { it.log == listOf("timer 500") },
        Case("open Clock and click on world clock then add city then type Tokyo then click on Tokyo") { "city Tokyo" in it.log }, Case("open Clock and turn off the 7:00 AM alarm") { it.on.isEmpty() }, Case("open Clock and turn on the 6:30 AM alarm") { it.on == setOf("7:00 AM", "6:30 AM") },
        Case("turn off the 7 am alarm in Clock") { it.on.isEmpty() }, Case("turn on the 7 am alarm in Clock") { it.on == setOf("7:00 AM") }, Case("open Clock, click on add alarm, click on 6 and click OK") { "alarm set 6:00" in it.log }, Case("open Clock and click on bedtime") { it.where == "bedtime" },
        Case("open Clock and click on timer then go back then click on stopwatch") { it.where == "stopwatch" }, Case("Clock kholo aur stopwatch pe click karo") { it.where == "stopwatch" },
    )

    @Test fun alarmsTimersAndStopwatch() = all("clock", "com.google.android.deskclock", "Clock", cases, ::Clock) { it.alarm() }
    @Test fun manyThingsGoWrongInTheClock() = many("clock", "com.google.android.deskclock", "Clock", cases, ::Clock) { it.alarm() }
}

class PracticeRecorderTest : PracticeRequests() {
    private val cases = listOf(
        Case<Recorder>("open Recorder and start recording") { it.where == "recording" }, Case("open Recorder and click on record") { it.where == "recording" }, Case("open Recorder and press the record button") { it.where == "recording" }, Case("start recording in Recorder") { it.where == "recording" },
        Case("record my voice") { it.where == "recording" }, Case("open Recorder, start recording, then press pause, then press save") { it.where == "name" && it.log == listOf("paused") }, Case("open Recorder and play Tune idea") { it.log == listOf("play Tune idea") },
        Case("open Recorder, open Lecture two and press play") { it.log == listOf("play Lecture two") }, Case("open Recorder and search lecture") { it.where == "search lecture" }, Case("open Recorder, search tune and open the first one") { it.where == "play Tune idea" },
        Case("open Recorder, press start recording, press save, type physics class and press save") { it.kept.first() == "physics class" }, Case("open Recorder and click on settings then audio quality") { "quality" in it.log }, Case("open Recorder and click on the first recording") { it.where == "play Lecture two" },
    )

    @Test fun recordingsAreMadeAndPlayed() = all("recorder", "com.google.android.apps.recorder", "Recorder", cases, ::Recorder) { it.list() }
    @Test fun manyThingsGoWrongInTheRecorder() = many("recorder", "com.google.android.apps.recorder", "Recorder", cases, ::Recorder) { it.list() }
}

class PracticeCalculatorTest : PracticeRequests() {
    private fun shows(result: String) = { c: Calculator -> c.result == result }
    private val cases = listOf(
        Case("open Calculator and click 7 then plus then 8 then equals", shows("15")), Case("open Calculator, press 7, press plus, press 8 and press equals", shows("15")), Case("open Calculator and press 25 times 4 equals", shows("100")),
        Case("open Calculator and calculate 25 times 4", shows("100")), Case("open Calculator and type 12 plus 30") { it.sum == "12+30" }, Case("open Calculator and do 90 divided by 3", shows("30")), Case("calculate 25 times 4 in Calculator", shows("100")),
        Case("open Calculator and click on 9 minus 4 equals", shows("5")), Case("open Calculator, click 5, click multiply, click 6, click equals", shows("30")), Case("open Calculator and press 7 7 7") { it.sum == "777" }, Case("open Calculator and add 15 and 27", shows("42")),
        Case("open Calculator and click 7 then + then 8 then =", shows("15")), Case("open Calculator and calculate 3.5 times 2", shows("7")), Case<Calculator>("open Calculator and calculate twenty five plus five", shows("30")),
    )

    @Test fun sumsAreEntered() = all("calculator", "com.google.android.calculator", "Calculator", cases, { p, b -> Calculator(p, b) }) { it.pad() }
    @Test fun keysMayOnlyShowSigns() = all("signs", "com.google.android.calculator", "Calculator", cases, { p, b -> Calculator(p, b, spoken = false) }) { it.pad() }
    @Test fun manyThingsGoWrongInTheCalculator() = many("calculator", "com.google.android.calculator", "Calculator", cases, ::Calculator) { it.pad() }
}

/** The same messenger, shop and social apps, asked the way people talk. */
class PracticeEverydayTest : PracticeRequests() {
    @Test
    fun aMessengerUnderstandsEverydayRequests() {
        fun sent(vararg all: String) = { m: Messenger -> m.sent == all.toList() }
        val cases = listOf(
            Case("open WhatsApp and click on calls") { it.where == "calls" }, Case("open WhatsApp, open Noor, type hello and press send", sent("hello > Noor")), Case("open WhatsApp and search Noor then click on Noor") { it.where == "chat Noor" },
            Case("go to WhatsApp and message Noor hello", sent("hello > Noor")), Case("open WhatsApp and send hi to Noor and send hi to Tara", sent("hi > Noor", "hi > Tara")), Case("send hi to Noor and Tara on WhatsApp", sent("hi > Noor", "hi > Tara")),
            Case("open WhatsApp then open Tara then go back then open Noor") { it.where == "chat Noor" }, Case("ask Noor where are you on WhatsApp", sent("where are you > Noor")), Case("WhatsApp kholo aur Noor ko hello bhejo", sent("hello > Noor")),
            Case("open my chat with Noor on WhatsApp") { it.where == "chat Noor" }, Case("open WhatsApp and search for Noor and send hello", sent("hello > Noor")), Case<Messenger>("send hello to Zed on WhatsApp") { it.sent.isEmpty() },
        )
        for (c in cases) try1(c.said, Apps.WA, "WhatsApp", c, 9_000, { Messenger(it) }, { m, _ -> if (m.where.isEmpty()) m.chats() }, { "sent ${it.sent} at ${it.where}" }, watch = System.getenv("FREEFALL_SAY") == c.said)
        finish("everyday-messenger")
    }

    @Test
    fun aShopUnderstandsEverydayRequests() {
        fun at(where: String) = { s: Shop2 -> s.where == where }
        val mugs = at("results blue mug")
        val cases = listOf(
            Case("open Kettle Mart, search blue mug and open the first result", at("product Blue Mug Large")), Case("open Kettle Mart, search blue mug and click on the second one", at("product Blue Mug Set of 6")), Case("search blue mug on Kettle Mart and open the first one", at("product Blue Mug Large")),
            Case("open Kettle Mart and add blue mug large to cart") { it.cart == listOf("Blue Mug Large") }, Case("order blue mug on Kettle Mart", mugs), Case("open Kettle Mart and scroll down and click on Deal 23", at("product Deal 23")), Case("open Kettle Mart, open Deal 2 and add it to cart") { it.cart == listOf("Deal 2") },
            Case("open Kettle Mart and click on Deal 3 then go back then click on Deal 1", at("product Deal 1")), Case("go to cart in Kettle Mart", at("cart")), Case("open Kettle Mart cart", at("cart")), Case("buy blue mug from Kettle Mart", mugs), Case("open Kettle Mart search blue mug", mugs),
            Case("open Kettle Mart, search blue mug, open Steel Mug, add to cart and open cart") { it.cart == listOf("Steel Mug") && it.where == "cart" }, Case("Kettle Mart search blue mug", mugs), Case("search Kettle Mart for blue mug", mugs), Case("open Kettle Mart and type blue mug in the search bar", mugs),
            Case("Kettle Mart me blue mug dhundo", mugs), Case("open Kettle Mart app and search for blue mug please", mugs), Case<Shop2>("can you search blue mug on Kettle Mart", mugs),
        )
        for (c in cases) try1(c.said, "com.kettlemart.app", "Kettle Mart", c, 9_000, { Shop2(it) }, { s, _ -> if (s.where.isEmpty()) s.home() }, { "cart ${it.cart} at ${it.where}" })
        finish("everyday-shop")
    }

    @Test
    fun aSocialAppUnderstandsEverydayRequests() {
        val hello = { s: Social -> s.sent == listOf("hello there > velvet.quill") }
        val cases = listOf(
            Case("open Sparkgram and like the post") { "like" in it.log }, Case("open Sparkgram and go to reels") { it.where == "reels" }, Case("open Sparkgram and click on comment then type nice and press send") { "commented nice" in it.log }, Case("open Sparkgram and comment nice one on this post") { "commented nice one" in it.log },
            Case("message velvet quill on Sparkgram saying hello there", hello), Case("send hello there to velvet quill on Sparkgram", hello), Case("dm velvet quill hello there on Sparkgram", hello), Case("open Sparkgram and search for velvet quill and open their profile") { it.where == "profile velvet.quill" },
            Case("open velvet quill profile on Sparkgram") { it.where == "profile velvet.quill" }, Case("search velvet quill on Sparkgram and follow") { it.followed == listOf("velvet.quill") }, Case<Social>("open Sparkgram reels and like") { it.where == "reels" && "like" in it.log },
        )
        for (c in cases) try1(c.said, "com.sparkgram.app", "Sparkgram", c, 9_000, { Social(it) }, { s, _ -> if (s.where.isEmpty()) s.feed() }, { "sent ${it.sent} followed ${it.followed} at ${it.where} after ${it.log}" })
        val undo = Case<Social>("unfollow velvet quill on Sparkgram") { it.followed.isEmpty() && "unfollowed" in it.log }
        try1(undo.said, "com.sparkgram.app", "Sparkgram", undo, 9_000, { Social(it).also { s -> s.followed += "velvet.quill" } }, { s, _ -> if (s.where.isEmpty()) s.feed() }, { "followed ${it.followed} at ${it.where} after ${it.log}" })
        finish("everyday-social")
    }
}
