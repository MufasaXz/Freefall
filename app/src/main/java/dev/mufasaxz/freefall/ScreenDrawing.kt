package dev.mufasaxz.freefall

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Path
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.*
import android.widget.FrameLayout
import dev.mufasaxz.freefall.control.BluInk

// Android 12 limits the combined opacity of overlapping application overlays to 0.8.
// Two layers at 0.55 (listening and sketch) leave touches available underneath.
internal fun attachIndicator(target: Context, view: View): (() -> Unit)? {
    if (target is Main) {
        val root = target.findViewById<FrameLayout>(android.R.id.content)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        return { root.removeView(view) }
    } else {
        val wm = target.getSystemService(WindowManager::class.java)
        val type =
            if (target is AccessibilityService)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val params =
            WindowManager.LayoutParams(
                -1,
                -1,
                type,
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )
        if (type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) params.alpha = .55f
        params.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (runCatching { wm.addView(view, params) }.isFailure) return null
        return { wm.removeView(view) }
    }
}

internal class ScreenDrawing(private val sky: Sky) {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var remove: (() -> Unit)? = null
    val visible
        get() = remove != null

    private var drawing: Edge? = null
    private val clearLater = Runnable { clear() }
    private val lock =
        object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context, intent: android.content.Intent) = clear()
        }

    fun clear() {
        val close = remove ?: return
        drawing = null
        remove = null
        handler.removeCallbacks(clearLater)
        sky.unregisterReceiver(lock)
        runCatching { close() }
        if (sky.status == "Say clear to dismiss.") sky.show("") else sky.update()
    }

    private var external = false

    /** Over other apps a drawing is there to be used, and touches pass through it. */
    private val stay
        get() = if (external) 60_000L else 14_000L

    fun leaveActivity() {
        if (!external) clear()
    }

    fun overlayHost(): Context? =
        sky.screen
            ?: (if (android.os.Build.VERSION.SDK_INT >= 31) dev.mufasaxz.freefall.control.BluControl.overlayService
            else null)
            ?: sky.takeIf { Settings.canDrawOverlays(it) }

    fun appendInk(strokes: List<BluInk.Stroke>) = updateInk(strokes, append = true)

    fun updateInk(strokes: List<BluInk.Stroke>, append: Boolean = false): Boolean {
        if (!sky.unlocked) {
            clear()
            return false
        }
        if (drawing?.updateInk(strokes, append) != true) return false
        handler.removeCallbacks(clearLater)
        handler.postDelayed(clearLater, stay)
        return true
    }

    fun show(
        path: Path? = null,
        words: String? = null,
        outside: Boolean = false,
        strokes: List<BluInk.Stroke>? = null,
    ): Boolean {
        clear()
        if (!sky.unlocked) return false
        val target: Context = sky.ui?.takeUnless { outside } ?: overlayHost() ?: return false
        external = target !is Main
        val picture =
            Edge(target).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (target is Main) {
                    background =
                        android.graphics.drawable.GradientDrawable(
                            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                            intArrayOf(
                                0x00080e23,
                                0xe0080e23.toInt(),
                                0xe0080e23.toInt(),
                                0x00080e23,
                            ),
                        )
                }
                illustration = path
                strokes?.let(::loadInk)
                ink = words
                started = android.os.SystemClock.uptimeMillis()
            }
        remove = attachIndicator(target, picture) ?: return false
        drawing = picture
        sky.registerReceiver(
            lock,
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
        )
        handler.postDelayed(clearLater, stay)
        return true
    }
}
