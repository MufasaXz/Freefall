package dev.mufasaxz.skydive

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

    data class Percent(val kind: String, val value: Int) : Action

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
        Regex(
                """(?:set |change |turn )?(?:the )?(media volume|volume|brightness|screen brightness)(?: to)? (\d{1,3}|[a-z-]+(?: [a-z]+)?)(?:%| percent)?"""
            )
            .matchEntire(s)
            ?.let {
                val n = number(it.groupValues[2].removeSuffix(" percent")) ?: return null
                if (n <= 100)
                    return Percent(
                        if (it.groupValues[1].contains("volume")) "volume" else "brightness",
                        n,
                    )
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
                is Percent ->
                    if (action.kind == "volume") {
                        val stream = AudioManager.STREAM_MUSIC
                        val maximum = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
                        audio.setStreamVolume(
                            stream,
                            (action.value * maximum + 50) / 100,
                            AudioManager.FLAG_SHOW_UI,
                        )
                        sky.speak(
                            "Media volume is ${audio.getStreamVolume(stream)*100/maximum} percent."
                        )
                    } else if (Settings.System.canWrite(sky)) {
                        val ok =
                            Settings.System.putInt(
                                sky.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                            ) &&
                                Settings.System.putInt(
                                    sky.contentResolver,
                                    Settings.System.SCREEN_BRIGHTNESS,
                                    (255 * action.value / 100).coerceAtLeast(5),
                                )
                        sky.speak(
                            if (ok)
                                "Manual brightness set to ${action.value.coerceAtLeast(2)} percent."
                            else "Android declined the brightness change."
                        )
                    } else
                        launch(
                            Intent(
                                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                Uri.parse("package:${sky.packageName}"),
                            ),
                            "Allow modify system settings for brightness, then repeat your request.",
                        )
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
