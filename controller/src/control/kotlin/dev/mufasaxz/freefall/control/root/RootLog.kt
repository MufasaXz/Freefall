package dev.mufasaxz.freefall.control.root

import android.util.Log

/** Android's Log throws in plain JVM tests; root diagnostics must never break the command path. */
internal object RootLog {
    private const val TAG = "FreefallRoot"

    fun debug(message: String) {
        runCatching { Log.d(TAG, message) }
    }

    fun warn(message: String) {
        runCatching { Log.w(TAG, message) }
    }
}
