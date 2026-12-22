package dev.mufasaxz.freefall

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*

/** Kept out of the planner, the last action, and any peer requests. */
internal class ConnectionRequest(
    val radio: String,
    val name: String,
    val drop: Boolean,
    val key: String? = null,
) {
    companion object {
        private const val wifi = """(?:wi[- ‑]?fi|why fi|wlan)"""
        private const val bluetooth = """(?:blue ?tooth|bluetooh|blue tooth)"""
        private val credential =
            Regex(
                """(?i)\b(?:pass ?word|pass ?phrase|passcode|security key|network key|wifi key|wlan key|पासवर्ड)\b"""
            )
        private val network = Regex("""(?i)\b$wifi\b""")
        private val field =
            Regex(
                """(?i)[, ]+(?:(?:and|with|using) )?(?:the |its |my )?(?:pass ?word|pass ?phrase|passcode|security key|network key|key)(?: is| as)?[:, ]+"""
            )
        private val command =
            Regex(
                """(?i)^(?:(?:open|turn on|enable) (?:my |the )?($wifi|$bluetooth)(?: settings)?[, ]+(?:(?:and then|then|and) )?)?(connect|join|pair|disconnect)(?: (?:to|from|with))? (?:(?:my |the )?($wifi|$bluetooth)(?: (?:network|device|speaker|headphones))?(?: (?:to|from|with))?(?= |$) *)?(?:(?:a )?(?:device|network) )?(?:(?:named|called|with (?:the )?name) )?(.{0,80}?)$"""
            )
        private val ending = Regex("""(?i) (?:on|via|using|over|through) ($wifi|$bluetooth)$""")

        fun sensitive(text: String) =
            credential.containsMatchIn(text) ||
                (field.containsMatchIn(text) &&
                    Regex("""(?i)\b(?:connect|join|pair)\b""").containsMatchIn(text)) ||
                (network.containsMatchIn(text) && Regex("""(?i)\bkey\b""").containsMatchIn(text))

        fun display(text: String) = if (sensitive(text)) "Private request" else text

        fun phoneTarget(name: String): String {
            val target =
                Commands.clean(name)
                    .removePrefix("the ")
                    .removePrefix("my ")
                    .replaceFirst(Regex("""^(?:this (?:phone|device)|me) from (?:my |the )?"""), "")
                    .replaceFirst(
                        Regex(""" from (?:my |the )?(?:main|this) (?:phone|device)$"""),
                        "",
                    )
            return when (target) {
                "main",
                "main one" -> "main phone"
                "other connected phone",
                "other connected device",
                "connected one",
                "other one",
                "paired one" -> "other phone"
                else -> target
            }
        }

        fun parse(raw: String): ConnectionRequest? {
            val source =
                raw.trim().replaceFirst(Regex("""(?i)^(?:(?:please|can you|could you) )+"""), "")
            val divider = field.find(source)
            val head =
                source
                    .substring(0, divider?.range?.first ?: source.length)
                    .trim()
                    .trimEnd('.', '?', '!')
            val tail = ending.find(head)
            val parts =
                command.matchEntire(head.removeSuffix(tail?.value.orEmpty()))?.groupValues
                    ?: return null
            val drop = parts[2].equals("disconnect", true)
            val name = parts[4].trim().removeSurrounding("\"")
            if (
                Regex(
                        """(?i)\b(?:then|cancel|never|not|except|instead|and disconnect|and send)\b"""
                    )
                    .containsMatchIn(name)
            )
                return null
            val types =
                listOfNotNull(parts[1], parts[3], tail?.groupValues?.get(1))
                    .filter(String::isNotBlank)
                    .map { if (network.matches(it)) "wifi" else "bluetooth" }
                    .distinct()
            if (types.size > 1) return null
            val radio =
                types.singleOrNull()
                    ?: when {
                        drop -> "phone"
                        parts[2].equals("join", true) || divider != null -> "wifi"
                        parts[2].equals("pair", true) -> "bluetooth"
                        else -> return null
                    }
            if (divider != null && (drop || radio != "wifi")) return null
            val key = divider?.let { spell(source.substring(it.range.last + 1)) }
            return ConnectionRequest(radio, name, drop, key)
        }

        /** Plain keys stay literal. Spelling mode accepts both “capital C” and “C capital”. */
        fun spell(raw: String): String {
            val text = raw.trim()
            if (text.startsWith('"') && text.endsWith('"') && text.length >= 2)
                return text.drop(1).dropLast(1)
            val mark =
                Regex(
                    """(?i)\b(upper ?case|lower ?case|capital|small|space|dash|underscore|at sign|hash|dot|exclamation mark|plus sign|dollar sign)\b"""
                )
            if (!mark.containsMatchIn(text) && !text.startsWith("spell ", true)) return text
            val words =
                text
                    .replaceFirst(Regex("(?i)^spell "), "")
                    .trimEnd('.', '।')
                    .replace(",", " ")
                    .replace(Regex("""(?i)\b(upper|lower) case\b"""), "$1case")
                    .replace(Regex("""(?i)\b(plus|at|dollar) sign\b"""), "$1sign")
                    .replace(Regex("""(?i)\bexclamation mark\b"""), "exclamation")
                    .split(Regex("""\s+"""))
                    .filterNot { it.equals("and", true) || it.equals("with", true) }
            val numbers = "zero one two three four five six seven eight nine".split(" ")
            val symbols =
                mapOf(
                    "space" to " ",
                    "dash" to "-",
                    "dot" to ".",
                    "underscore" to "_",
                    "atsign" to "@",
                    "hash" to "#",
                    "exclamation" to "!",
                    "plussign" to "+",
                    "dollarsign" to "$",
                )
            val cases = setOf("uppercase", "lowercase", "capital", "small")
            return buildString {
                var i = 0
                while (i < words.size) {
                    val word = words[i++]
                    val key = word.lowercase()
                    val next = words.getOrNull(i)
                    val postfix =
                        word.length == 1 && word.first().isLetter() && next?.lowercase() in cases
                    if (key in cases || postfix) {
                        val directive = if (postfix) next!!.lowercase() else key
                        val letter = if (postfix) word else next ?: return ""
                        if (letter.isEmpty() || !letter.first().isLetter()) return ""
                        append(
                            if (directive in setOf("capital", "uppercase"))
                                letter.first().uppercaseChar()
                            else letter.first().lowercaseChar()
                        )
                        append(letter.drop(1))
                        i++
                    } else
                        append(
                            symbols[key]
                                ?: if (key in numbers) numbers.indexOf(key).toString() else word
                        )
                }
            }
        }
    }

    fun wifiIntent(context: Context): Intent? {
        if (
            Build.VERSION.SDK_INT < 30 ||
                name.encodeToByteArray().size !in 1..32 ||
                key == null ||
                key.length !in 8..63 ||
                key.any { it.code !in 32..126 } ||
                drop
        )
            return null
        return runCatching {
                // Never offer a credential to a third-party activity claiming this intent.
                val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS)
                val target =
                    context.packageManager
                        .queryIntentActivities(
                            intent,
                            PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY,
                        )
                        .map { it.activityInfo }
                        .firstOrNull { it.exported } ?: return null
                val suggestion =
                    WifiNetworkSuggestion.Builder()
                        .setSsid(name)
                        .setWpa2Passphrase(requireNotNull(key))
                        .build()
                intent
                    .setClassName(target.packageName, target.name)
                    .putParcelableArrayListExtra(
                        Settings.EXTRA_WIFI_NETWORK_LIST,
                        arrayListOf(suggestion),
                    )
            }
            .getOrNull()
    }

    @SuppressLint("MissingPermission")
    suspend fun bluetooth(ui: Main): String {
        val adapter =
            ui.getSystemService(BluetoothManager::class.java)?.adapter
                ?: return "Bluetooth isn’t available."
        fun settings(message: String): String {
            ui.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return message
        }
        if (drop || name.isBlank())
            return settings(
                if (name.isBlank()) "Choose a device in Bluetooth settings."
                else "Choose $name and tap Disconnect."
            )
        if (!adapter.isEnabled) return settings("Turn on Bluetooth and choose $name.")
        fun matches(device: BluetoothDevice) =
            name.equals(device.name, true) ||
                Build.VERSION.SDK_INT >= 30 && name.equals(device.alias, true)
        val paired = adapter.bondedDevices.filter(::matches)
        if (paired.isNotEmpty())
            return settings(
                if (paired.size == 1) "Tap $name to connect."
                else "Several devices share that name. Choose one."
            )
        val devices = mutableSetOf<BluetoothDevice>()
        val finished = CompletableDeferred<Unit>()
        val callback =
            object : BroadcastReceiver() {
                @Suppress("DEPRECATION")
                override fun onReceive(context: Context, intent: Intent) {
                    when (intent.action) {
                        BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> finished.complete(Unit)
                        BluetoothDevice.ACTION_FOUND ->
                            runCatching {
                                intent
                                    .getParcelableExtra<BluetoothDevice>(
                                        BluetoothDevice.EXTRA_DEVICE
                                    )
                                    ?.takeIf(::matches)
                                    ?.let(devices::add)
                            }
                    }
                }
            }
        ContextCompat.registerReceiver(
            ui,
            callback,
            IntentFilter(BluetoothDevice.ACTION_FOUND).apply {
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        var started = false
        try {
            started = !adapter.isDiscovering && adapter.startDiscovery()
            if (started) withTimeoutOrNull(16000L) { finished.await() }
        } finally {
            ui.unregisterReceiver(callback)
            if (started && adapter.isDiscovering) adapter.cancelDiscovery()
        }
        currentCoroutineContext().ensureActive()
        val sky = ui.application as Sky
        if (!sky.unlocked || sky.ui !== ui) return "Device search stopped."
        val device = devices.singleOrNull()
        if (finished.isCompleted && device != null && matches(device) && device.createBond())
            return "Pairing requested. Check Android’s prompt for $name."
        return settings("Select $name in Bluetooth settings.")
    }
}
