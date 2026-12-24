package dev.mufasaxz.freefall

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.Settings
import android.view.KeyEvent

/** Translate only explicit requests. Android owns the final switches on restricted panels. */
object DeviceControls {
    sealed interface Action

    data class Panel(val key: String, val intent: String, val desired: String = "") : Action

    data class Torch(val on: Boolean) : Action

    sealed interface Level : Action {
        val kind: String

        fun target(current: Int, low: Int, high: Int): Int =
            when (this) {
                is Percent -> ((value * high + 50) / 100).coerceIn(low, high)
                is Adjust -> {
                    val units = maxOf(1, ((high - low) * kotlin.math.abs(delta) + 50) / 100)
                    (current + if (delta > 0) units else -units).coerceIn(low, high)
                }
            }
    }

    data class Percent(override val kind: String, val value: Int) : Level

    data class Adjust(override val kind: String, val delta: Int) : Level

    data class Timer(val seconds: Int) : Action

    data class Playback(val key: Int) : Action

    data object Battery : Action

    data object QuickSettings : Action

    private val panels =
        mapOf(
            "settings" to Settings.ACTION_SETTINGS,
            "wifi" to Settings.Panel.ACTION_WIFI,
            "internet" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY,
            "mobile data" to Settings.Panel.ACTION_INTERNET_CONNECTIVITY,
            "bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS,
            "hotspot" to Settings.ACTION_WIRELESS_SETTINGS,
            "airplane mode" to Settings.ACTION_AIRPLANE_MODE_SETTINGS,
            "nfc" to Settings.Panel.ACTION_NFC,
            "data usage" to Settings.ACTION_DATA_USAGE_SETTINGS,
            "vpn" to Settings.ACTION_VPN_SETTINGS,
            "battery" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
            "battery saver" to Settings.ACTION_BATTERY_SAVER_SETTINGS,
            "location" to Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            "display" to Settings.ACTION_DISPLAY_SETTINGS,
            "brightness" to Settings.ACTION_DISPLAY_SETTINGS,
            "auto rotate" to Settings.ACTION_DISPLAY_SETTINGS,
            "dark mode" to Settings.ACTION_DISPLAY_SETTINGS,
            "night light" to Settings.ACTION_NIGHT_DISPLAY_SETTINGS,
            "screen timeout" to Settings.ACTION_DISPLAY_SETTINGS,
            "sound" to Settings.ACTION_SOUND_SETTINGS,
            "volume" to Settings.Panel.ACTION_VOLUME,
            "do not disturb" to Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS,
            "storage" to Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            "apps" to Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
            "default apps" to Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
            "notifications" to Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS,
            "privacy" to Settings.ACTION_PRIVACY_SETTINGS,
            "security" to Settings.ACTION_SECURITY_SETTINGS,
            "accessibility" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
            "language" to Settings.ACTION_LOCALE_SETTINGS,
            "keyboard" to Settings.ACTION_INPUT_METHOD_SETTINGS,
            "date and time" to Settings.ACTION_DATE_SETTINGS,
            "about phone" to Settings.ACTION_DEVICE_INFO_SETTINGS,
            "about tablet" to Settings.ACTION_DEVICE_INFO_SETTINGS,
            "cast" to Settings.ACTION_CAST_SETTINGS,
            "connected devices" to Settings.ACTION_BLUETOOTH_SETTINGS,
        )
    private val playback =
        mapOf(
            "pause music" to KeyEvent.KEYCODE_MEDIA_PAUSE,
            "pause playback" to KeyEvent.KEYCODE_MEDIA_PAUSE,
            "play music" to KeyEvent.KEYCODE_MEDIA_PLAY,
            "resume music" to KeyEvent.KEYCODE_MEDIA_PLAY,
            "resume playback" to KeyEvent.KEYCODE_MEDIA_PLAY,
            "next song" to KeyEvent.KEYCODE_MEDIA_NEXT,
            "skip track" to KeyEvent.KEYCODE_MEDIA_NEXT,
            "previous song" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        )

    private val media =
        Regex(
            """^(pause|stop playing|stop|play|resume|continue|unpause|next|skip|previous|last)(?: playing)?(?: (?:the|this|that|my))?(?: (video|music|song|track|playback|audio|media|podcast|movie|youtube|spotify|it))$|^(resume|unpause|play)()$"""
        )

    private val small =
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen"
            .split(" ")
    private val tens = "twenty thirty forty fifty sixty seventy eighty ninety".split(" ")

    internal fun number(raw: String): Int? {
        raw.toIntOrNull()?.let {
            return it
        }
        if (raw == "one hundred") return 100
        val words = raw.replace('-', ' ').split(' ')
        if (words.size == 1 && raw in small) return small.indexOf(raw)
        if (words.first() !in tens || words.size > 2) return null
        val units =
            if (words.size == 1) 0
            else small.indexOf(words.last()).takeIf { it in 1..9 } ?: return null
        return (tens.indexOf(words.first()) + 2) * 10 + units
    }

    private const val level =
        """(?:screen brightness|display brightness|brightness|media volume|music volume|call volume|in call volume|phone volume|volume)"""
    private const val quantity = """(?:[0-9]{1,3}|[a-z]+(?:[- ][a-z]+)??)"""
    private val levels =
        Regex(
            """(?:(increase|raise|lower|decrease|reduce|turn up|turn down|set|change|turn|put|adjust|bring up|bring down) )?(?:the |my )?($level)(?: (up|down))?(?: (by|to|at))?(?: ($quantity)(?: ?%| percent)?)?"""
        )

    private val filler =
        Regex(""" (?:a (?:bit|little|lot)(?: bit)?|slightly|some|more|please|now|(?:a )?little more)$""")
    private val most = Regex("""^(?:full|max|maximum) ($level)$""")
    private val least = Regex("""^(?:min|minimum|lowest) ($level)$""")
    private val silence =
        Regex("""^(?:mute|silence) (?:the |my )?(?:volume|sound|media|music|video|audio|phone)$""")
    private val hindi =
        Regex(
            """^(?:(?:phone|mobile|screen) (?:ka|ki|ke) )?(volume|sound|awaa?z|aawaa?z|brightness|roshni)(?: ko)?(?: thod[aie](?: sa| si)?)? (badha(?:o|do| do|iye)?|zyada kar(?:o|do| do)|tez kar(?:o|do| do)|full kar(?:o|do| do)|kam kar(?:o|do| do)|ghata(?:o|do| do)|dheem[aie] kar(?:o|do| do)|band kar(?:o|do| do))$"""
        )

    /** Rewrites everyday phrasing to the short form the level grammar reads. */
    private fun plain(text: String): String {
        hindi.matchEntire(text)?.let {
            val name =
                if (it.groupValues[1] in setOf("brightness", "roshni")) "brightness" else "volume"
            val verb = it.groupValues[2]
            return when {
                verb.startsWith("full") -> "$name full"
                verb.startsWith("band") -> if (name == "volume") "volume 0" else text
                verb.startsWith("badha") || verb.startsWith("zyada") || verb.startsWith("tez") ->
                    "$name up"
                else -> "$name down"
            }
        }
        if (silence.matches(text)) return "volume 0"
        most.matchEntire(text)?.let { return it.groupValues[1] + " full" }
        least.matchEntire(text)?.let { return it.groupValues[1] + " min" }
        return text.replace(filler, "")
    }

    private fun parseLevel(spoken: String): Level? {
        val text = plain(spoken)
        val raw =
            when (text) {
                "louder",
                "a little louder",
                "make it louder",
                "turn it up" -> "volume up"
                "quieter",
                "a little quieter",
                "make it quieter",
                "turn it down",
                "make it softer" -> "volume down"
                "dim the screen",
                "dim screen",
                "make it dimmer",
                "make the screen dimmer" -> "brightness down"
                "brighten the screen",
                "make it brighter",
                "make the screen brighter" -> "brightness up"
                else -> text
            }
        val (action, name, direction, unit, amount) =
            levels.matchEntire(raw)?.destructured ?: return null
        val kind =
            when {
                name == "volume" || name == "phone volume" -> "auto volume"
                name.contains("brightness") -> "brightness"
                name.contains("call") -> "call volume"
                else -> "volume"
            }
        val up = action in setOf("increase", "raise", "turn up", "bring up") || direction == "up"
        val down =
            action in setOf("decrease", "reduce", "lower", "turn down", "bring down") ||
                direction == "down"
        if (up && down) return null
        val value =
            when (amount) {
                "" -> null
                "full",
                "maximum",
                "max" -> 100
                "minimum",
                "min" -> 0
                else -> number(amount)?.takeIf { it in 0..100 } ?: return null
            }
        if (unit in setOf("to", "at") || !up && !down)
            return if (value == null || unit == "by") null else Percent(kind, value)
        if (
            unit == "by" && value == null || value == 0 || amount in setOf("full", "maximum", "max")
        )
            return null
        return Adjust(kind, (if (up) 1 else -1) * (value ?: 10))
    }

    fun parse(text: String): Action? {
        AlarmRequest.parse(text)?.let {
            return it
        }
        val s =
            Commands.clean(text)
                .replace(Regex("""\bwi[- ‑]?fi\b"""), "wifi")
                .replace("blue tooth", "bluetooth")
                .replace("bluetooh", "bluetooth")
                .replace("wlan", "wifi")
                .replace(
                    Regex(
                        """^(open |show )?(?:my |the )?(?:phone|android|system|device) settings?$"""
                    ),
                    "open settings",
                )
                .replace(Regex("""^turn(on|off) """), "turn $1 ")
                .replace(Regex("""\bwhy fi\b"""), "wifi")
                .replace(Regex(""" setting$"""), " settings")
                .replace("flash light", "flashlight")
                .replace("aeroplane mode", "airplane mode")
        if (s in setOf("open quick settings", "show quick settings", "quick settings"))
            return QuickSettings
        if (
            s in
                setOf(
                    "battery level",
                    "battery percentage",
                    "how much battery is left",
                    "what is my battery level",
                    "check battery",
                    "battery status",
                )
        )
            return Battery
        playback[s]?.let {
            return Playback(it)
        }
        media.matchEntire(s.trimEnd('!', '.', '?'))?.groupValues?.let { parts ->
            val verb = parts[1].ifEmpty { parts[3] }
            // “Stop it” means Blu, not the player.
            if (verb == "stop" && parts[2] == "it") return@let
            // A bare “play the …” names something to find, so only known nouns count.
            return Playback(
                when {
                    verb.startsWith("next") || verb.startsWith("skip") -> KeyEvent.KEYCODE_MEDIA_NEXT
                    verb.startsWith("prev") || verb.startsWith("last") ->
                        KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    verb.startsWith("pause") || verb.startsWith("stop") ->
                        KeyEvent.KEYCODE_MEDIA_PAUSE
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY
                }
            )
        }
        parseLevel(s.trimEnd('!', '.', '?'))?.let {
            return it
        }
        Regex(
                """(?:start|set) (?:a )?(?:timer (?:for )?)?(\d{1,4}|[a-z-]+(?: [a-z]+)?) (second|minute|hour)s?(?: timer)?"""
            )
            .matchEntire(s)
            ?.let {
                val seconds =
                    (number(it.groupValues[1]) ?: return null) *
                        when (it.groupValues[2]) {
                            "hour" -> 3600
                            "minute" -> 60
                            else -> 1
                        }
                if (seconds in 1..86400) return Timer(seconds)
            }
        val switch =
            Regex(
                    """(?:(?:turn|switch|put) (on|off)|enable|disable|turn|switch)? ?(?:the |my )?(.+?)(?: (on|off))?"""
                )
                .matchEntire(s) ?: return null
        val desired =
            when {
                s.startsWith("enable ") -> "on"
                s.startsWith("disable ") -> "off"
                else -> switch.groupValues[1].ifBlank { switch.groupValues[3] }
            }
        val key =
            switch.groupValues[2]
                .removePrefix("open ")
                .removePrefix("show ")
                .removeSuffix(" settings")
                .removePrefix("settings for ")
        if (desired.isNotEmpty() && key in listOf("flashlight", "torch", "flash"))
            return Torch(desired == "on")
        if (
            desired.isEmpty() &&
                !s.startsWith("open ") &&
                !s.startsWith("show ") &&
                !s.endsWith(" settings") &&
                s != "settings"
        )
            return null
        return panels[key]?.let { Panel(key, it, desired) }
    }

    fun torch(sky: Sky, on: Boolean) {
        if (!sky.unlocked) return
        runCatching {
                val manager = sky.getSystemService(CameraManager::class.java)
                val id =
                    manager.cameraIdList.firstOrNull {
                        val c = manager.getCameraCharacteristics(it)
                        c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                            c.get(CameraCharacteristics.LENS_FACING) ==
                                CameraCharacteristics.LENS_FACING_BACK
                    } ?: return sky.speak("This device has no available rear flashlight.")
                manager.setTorchMode(id, on)
                sky.speak(if (on) "Flashlight on." else "Flashlight off.")
            }
            .onFailure { sky.speak("Flashlight unavailable. The camera may be busy.") }
    }

    internal fun brightnessPermission(sky: Sky) =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${sky.packageName}"))

    fun perform(sky: Sky, action: Action, launch: (Intent, String) -> Unit) {
        val audio = sky.getSystemService(AudioManager::class.java)
        try {
            when (action) {
                is Torch -> {
                    if (
                        sky.checkSelfPermission(Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    )
                        torch(sky, action.on)
                    else if (sky.ui != null || sky.screen != null) {
                        sky.pendingTorch = action.on
                        sky.bringUp()
                    } else
                        sky.speak("Open Freefall once to grant camera access for the flashlight.")
                }
                is Panel -> {
                    val label = if (action.key == "wifi") "Wi-Fi" else action.key
                    launch(
                        Intent(action.intent),
                        if (action.desired.isBlank()) "Opening $label."
                        else "Use the Android switch to turn $label ${action.desired}.",
                    )
                }
                is Level -> {
                    val kind = action.kind
                    if (kind != "brightness") {
                        val call =
                            kind == "call volume" ||
                                kind == "auto volume" &&
                                    audio.mode in
                                        setOf(
                                            AudioManager.MODE_IN_CALL,
                                            AudioManager.MODE_IN_COMMUNICATION,
                                        )
                        val stream =
                            if (call) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
                        val maximum = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
                        val actual =
                            action.target(
                                audio.getStreamVolume(stream),
                                audio.getStreamMinVolume(stream),
                                maximum,
                            )
                        audio.setStreamVolume(stream, actual, AudioManager.FLAG_SHOW_UI)
                        val message =
                            "${if (call) "Call" else "Media"} volume is ${audio.getStreamVolume(stream)*100/maximum} percent."
                        if (call) sky.show(message) else sky.speak(message)
                    } else if (Settings.System.canWrite(sky)) {
                        val resolver = sky.contentResolver
                        val current =
                            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                        val value = action.target(current, 5, 255)
                        val ok =
                            Settings.System.putInt(
                                resolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                            ) &&
                                Settings.System.putInt(
                                    resolver,
                                    Settings.System.SCREEN_BRIGHTNESS,
                                    value,
                                )
                        val actual =
                            Settings.System.getInt(
                                resolver,
                                Settings.System.SCREEN_BRIGHTNESS,
                                current,
                            )
                        sky.speak(
                            if (ok) "Manual brightness set to ${(actual*100+127)/255} percent."
                            else "Android declined the brightness change."
                        )
                    } else
                        launch(
                            brightnessPermission(sky),
                            "Allow modify system settings for brightness, then repeat your request.",
                        )
                }
                is AlarmRequest -> {
                    val problem = action.problem()
                    if (problem != null) sky.speak(problem)
                    else
                        launch(
                            action.intent(),
                            "Asked Clock to set an alarm for ${action.display()}.",
                        )
                }
                is Timer ->
                    launch(
                        Intent(AlarmClock.ACTION_SET_TIMER)
                            .putExtra(AlarmClock.EXTRA_LENGTH, action.seconds),
                        "Opening a timer in Clock.",
                    )
                is Playback -> {
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, action.key))
                    audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, action.key))
                    sky.show("Playback request sent.")
                }
                Battery -> {
                    val battery =
                        sky.getSystemService(BatteryManager::class.java)
                            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    sky.speak(
                        if (battery in 0..100) "Battery is at $battery percent."
                        else "Battery level unavailable."
                    )
                }
                QuickSettings -> {
                    sky.screen?.acted()
                    if (
                        sky.screen?.performGlobalAction(
                            AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                        ) != true
                    )
                        sky.speak("Enable screen assistance for Quick Settings.")
                }
            }
        } catch (_: Exception) {
            sky.speak("Android couldn’t make that change on this device.")
        }
    }
}
