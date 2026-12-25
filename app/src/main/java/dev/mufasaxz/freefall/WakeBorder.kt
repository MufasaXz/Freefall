package dev.mufasaxz.freefall

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.*
import android.provider.Settings
import android.view.*
import android.widget.FrameLayout
import dev.mufasaxz.freefall.control.BluInk
import kotlin.math.*

/** One touch-through indicator, moved between the app and the system as visibility changes. */
class WakeBorder(private val sky: Sky) {
    private var host: Context? = null
    private var view: ListeningWave? = null
    private var remove: (() -> Unit)? = null
    val visible
        get() = view != null

    fun restyle() {
        remove?.invoke()
        host = null
        view = null
        remove = null
        sync()
    }

    fun sync() {
        sky.liveStatus.sync()
        val target: Context? =
            when {
                (!sky.active && !sky.engine.navigating) || !sky.unlocked -> null
                sky.screen != null -> sky.screen
                sky.ui != null -> sky.ui
                Settings.canDrawOverlays(sky) -> sky
                else -> null
            }
        sky.screen?.progress()
        if (host === target) return
        runCatching { remove?.invoke() }
        host = null
        view = null
        remove = null
        if (target == null) return
        val wave = ListeningWave(target)
        remove = attachIndicator(target, wave) ?: return
        host = target
        view = wave
    }
}

class ListeningWave(c: Context) : Motion(c) {
    private val field = DotBorder(c)
    private val sky = c.applicationContext as Sky

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    // While Blu works in another app, that app needs the frames more than the border does.
    private val calm
        get() = sky.engine.navigating && !(sky.active && sky.level > .05f)

    override fun pause() = if (calm) 50L else 0L

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        field.draw(canvas, w, h, time, sky.level, calm)
    }
}

/** Cache points and inward normals along the curved perimeter when the screen size changes. */
class DotBorder(c: Context) {
    private val d = c.resources.displayMetrics.density
    private val spectrum = c.palette().edge
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private var width = 0f
    private var height = 0f
    private var points = FloatArray(0)
    private var basis = FloatArray(0)
    private var level = 0f
    private val shadow =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            color = 0x55051b25
        }
    private val rotation = Matrix()
    private lateinit var gradient: SweepGradient

    private fun resize(w: Float, h: Float) {
        width = w
        height = h
        gradient = SweepGradient(w / 2, h / 2, spectrum, null)
        val path = Path().apply { addRoundRect(0f, 0f, w, h, 28 * d, 28 * d, Path.Direction.CW) }
        val m = PathMeasure(path, true)
        val count = max(1, (m.length / (9 * d)).toInt())
        basis = FloatArray(count * 4)
        points = FloatArray(count * 2)
        val pos = FloatArray(2)
        val tan = FloatArray(2)
        for (i in 0 until count) {
            m.getPosTan(i * m.length / count, pos, tan)
            basis[i * 4] = pos[0]
            basis[i * 4 + 1] = pos[1]
            basis[i * 4 + 2] = -tan[1]
            basis[i * 4 + 3] = tan[0]
        }
        paint.shader = gradient
    }

    fun draw(c: Canvas, w: Float, h: Float, time: Float, input: Float, calm: Boolean = false) {
        if (w < 1 || h < 1) return
        if (w != width || h != height) resize(w, h)
        level += (input - level) * if (input > level) .4f else .095f
        rotation.setRotate(time * 52, w / 2, h / 2)
        gradient.setLocalMatrix(rotation)
        paint.style = Paint.Style.STROKE
        for (layer in (if (calm) 3 else 6) downTo 1) {
            paint.strokeWidth = d * (layer * (2.5f + level * .5f) + sin(time * 3f) * .9f)
            paint.alpha = if (layer == 1) 194 else (9 + (6 - layer) * 3 + level * 6).toInt()
            c.drawRoundRect(0f, 0f, w, h, 28 * d, 28 * d, paint)
        }
        paint.style = Paint.Style.FILL
        val count = points.size / 2
        for (i in 0 until count) {
            val u = i * 6.283185f / count
            val wave = (.5f + .5f * sin(u * 7 - time * 4f)) * (.67f + .33f * cos(u * 3 + time * 2))
            val offset = d * (4.2f + wave * (3f + level * 8f))
            points[2 * i] = basis[4 * i] + basis[4 * i + 2] * offset
            points[2 * i + 1] = basis[4 * i + 1] + basis[4 * i + 3] * offset
        }
        shadow.strokeWidth = d * (3.3f + level * .3f)
        c.drawPoints(points, shadow)
        paint.strokeWidth = d * (2.15f + level * .45f)
        paint.alpha = 244
        c.drawPoints(points, paint)
    }
}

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
        handler.postDelayed(clearLater, 14000L)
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
        handler.postDelayed(clearLater, 14000L)
        return true
    }
}
