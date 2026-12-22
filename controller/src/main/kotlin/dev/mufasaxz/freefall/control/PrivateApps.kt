package dev.mufasaxz.freefall.control

import android.content.Context
import android.os.Build
import android.view.accessibility.AccessibilityWindowInfo

/** Both Android accessibility services consult the same local opt-out before reading controls. */
object PrivateApps {
    private const val KEY = "excludedPackages"

    private fun prefs(c: Context) = c.getSharedPreferences("setup", Context.MODE_PRIVATE)

    fun get(c: Context): Set<String> = prefs(c).getStringSet(KEY, emptySet()).orEmpty()

    fun save(c: Context, packages: Collection<String>) {
        prefs(c).edit().putStringSet(KEY, packages.toSet()).apply()
    }

    fun hidden(c: Context, active: String?, windows: () -> List<AccessibilityWindowInfo>): Boolean {
        val excluded = get(c)
        if (excluded.isEmpty()) return false
        if (active in excluded) return true
        return try {
            windows().any { window ->
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) return@any false
                val root = window.root ?: return@any true
                try {
                    (root.packageName?.toString() ?: return@any true) in excluded
                } finally {
                    @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT < 33) root.recycle()
                }
            }
        } catch (_: RuntimeException) {
            true
        }
    }
}
