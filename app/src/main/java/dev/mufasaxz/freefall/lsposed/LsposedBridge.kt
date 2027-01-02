package dev.mufasaxz.freefall.lsposed

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper

/**
 * The app side of the LSPosed companion. The framework pushes a binder through
 * [XposedServiceHelper]; writes go to RemotePreferences, which the system_server hook reads.
 * Without LSPosed the bridge simply reports absent and the app keeps its normal features.
 */
object LsposedBridge : XposedServiceHelper.OnServiceListener {
    const val PREFS_GROUP = "freefall_lsposed"
    const val KEY_GUARD = "accessibility_guard"
    const val TARGET_PACKAGE = "dev.mufasaxz.skydive"

    val SERVICES: List<ComponentName> = listOf(
        ComponentName(TARGET_PACKAGE, "dev.mufasaxz.freefall.Screen"),
        ComponentName(TARGET_PACKAGE, "dev.mufasaxz.freefall.control.ControlService"),
    )

    data class Status(
        val frameworkConnected: Boolean,
        val frameworkName: String,
        val guardEnabled: Boolean,
        val screenAssistanceEnabled: Boolean,
        val serviceInScope: Boolean,
    )

    @Volatile
    private var service: XposedService? = null
    @Volatile
    private var cachedPreferences: SharedPreferences? = null
    private var appContext: Context? = null
    private var started = false

    fun initialize(context: Context) {
        if (started) return
        started = true
        appContext = context.applicationContext
        runCatching { XposedServiceHelper.registerListener(this) }
    }

    override fun onServiceBind(service: XposedService) {
        this.service = service
        cachedPreferences = runCatching { service.getRemotePreferences(PREFS_GROUP) }.getOrNull()
    }

    override fun onServiceDied(service: XposedService) {
        if (this.service === service) {
            this.service = null
            cachedPreferences = null
        }
    }

    val connected: Boolean get() = service != null

    fun remotePreferences(): SharedPreferences? = cachedPreferences

    fun guardEnabled(context: Context): Boolean =
        remotePreferences()?.getBoolean(KEY_GUARD, false)
            ?: context.getSharedPreferences("lsposed", Context.MODE_PRIVATE)
                .getBoolean(KEY_GUARD, false)

    /** Turns the system_server guard on or off. Returns false when LSPosed is not reachable. */
    fun setGuardEnabled(context: Context, enabled: Boolean): Boolean {
        val prefs = remotePreferences() ?: return false
        val written = runCatching {
            prefs.edit().putBoolean(KEY_GUARD, enabled).commit()
            true
        }.getOrDefault(false)
        if (written) {
            context.getSharedPreferences("lsposed", Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_GUARD, enabled).apply()
        }
        return written
    }

    fun status(context: Context): Status {
        val active = service
        val guard = guardEnabled(context)
        val enabledServices = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull().orEmpty()
        val screened = SERVICES.any { component ->
            enabledServices.split(':').any { it.equals(component.flattenToString(), ignoreCase = true) }
        }
        val inScope = runCatching {
            active?.scope?.contains("system") == true
        }.getOrDefault(false)
        return Status(
            frameworkConnected = active != null,
            frameworkName = runCatching { active?.frameworkName }.getOrNull().orEmpty(),
            guardEnabled = guard,
            screenAssistanceEnabled = screened,
            serviceInScope = inScope,
        )
    }
}
