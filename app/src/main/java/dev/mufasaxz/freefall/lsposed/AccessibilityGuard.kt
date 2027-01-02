package dev.mufasaxz.freefall.lsposed

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import io.github.libxposed.api.XposedModule
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lives in system_server. When the user turns the guard on in Freefall, it puts Freefall's
 * screen-assistance services back into the enabled list whenever the system or another app
 * switches them off. It never enables a service the user disabled inside Freefall itself.
 */
internal class AccessibilityGuard(
    private val context: Context,
    private val handler: Handler,
    private val remote: SharedPreferences?,
    private val module: XposedModule,
) {
    private val applying = AtomicBoolean(false)
    private val registered = AtomicBoolean(false)
    private var lastRestoreAt = 0L
    private var watchdog: Runnable? = null

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            check("settings_changed")
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == KEY_GUARD) {
            check("preference_changed")
            scheduleWatchdog()
        }
    }

    fun start() {
        if (!registered.compareAndSet(false, true)) return
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED),
                false,
                observer,
            )
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
                false,
                observer,
            )
        }.onFailure { warn("observer registration failed ${it.javaClass.simpleName}") }
        runCatching { remote?.registerOnSharedPreferenceChangeListener(prefListener) }
        check("start")
        scheduleWatchdog()
    }

    private fun isEnabled(): Boolean =
        runCatching { remote?.getBoolean(KEY_GUARD, false) == true }.getOrDefault(false)

    private fun check(reason: String) {
        if (!isEnabled()) return
        if (!applying.compareAndSet(false, true)) return
        try {
            enforce(reason)
        } catch (error: Exception) {
            warn("check failed type=${error.javaClass.simpleName}")
        } finally {
            applying.set(false)
        }
    }

    private fun enforce(reason: String) {
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceLocked == true) return
        val resolver = context.contentResolver
        val targets = LsposedBridge.SERVICES.filter { isServiceStillAvailable(it) }
        if (targets.isEmpty()) return
        val current = Settings.Secure.getString(
            resolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        val enabled = current.split(':').filter { it.isNotBlank() }.toMutableList()
        var missing = false
        targets.forEach { component ->
            val flat = component.flattenToString()
            if (enabled.none { it.equals(flat, ignoreCase = true) }) {
                enabled.add(flat)
                missing = true
            }
        }
        val listRestored = if (missing) {
            Settings.Secure.putString(
                resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                enabled.joinToString(":"),
            )
        } else {
            false
        }
        if (missing && !listRestored) {
            warn("Could not restore the accessibility service list")
            handler.postDelayed({ check("retry_${reason.take(24)}") }, RETRY_MS)
            return
        }
        val master = Settings.Secure.getInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        val switchRestored = master != 1 && Settings.Secure.putInt(
            resolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            1,
        )
        if (listRestored || switchRestored) {
            logRestore(reason, listRestored, switchRestored)
        }
    }

    private fun isServiceStillAvailable(component: ComponentName): Boolean = runCatching {
        val info = context.packageManager.getServiceInfo(component, PackageManager.MATCH_DIRECT_BOOT_AWARE)
        info.enabled && info.applicationInfo.enabled
    }.getOrDefault(false)

    private fun logRestore(reason: String, listRestored: Boolean, masterRestored: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastRestoreAt < LOG_INTERVAL_MS && reason == "watchdog") return
        lastRestoreAt = now
        module.log(
            android.util.Log.INFO,
            TAG,
            "Restored screen assistance reason=$reason list=$listRestored switch=$masterRestored",
        )
    }

    private fun scheduleWatchdog() {
        watchdog?.let { handler.removeCallbacks(it) }
        if (!isEnabled()) return
        val next = Runnable {
            check("watchdog")
            if (isEnabled()) handler.postDelayed(this.watchdog ?: return@Runnable, WATCHDOG_MS)
        }
        watchdog = next
        handler.postDelayed(next, WATCHDOG_MS)
    }

    private fun warn(message: String) {
        module.log(android.util.Log.WARN, TAG, message)
    }

    private companion object {
        const val TAG = "FreefallGuard"
        const val KEY_GUARD = "accessibility_guard"
        const val WATCHDOG_MS = 15_000L
        const val RETRY_MS = 5_000L
        const val LOG_INTERVAL_MS = 30_000L
    }
}
