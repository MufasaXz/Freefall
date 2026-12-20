package dev.mufasaxz.skydive

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.*
import android.provider.Settings
import android.view.*
import android.widget.FrameLayout
import kotlin.math.*

/** One touch-through indicator, moved between the app and the system as visibility changes. */
class WakeBorder(private val sky: Sky) {
    private var host: Context? = null
    private var view: ListeningWave? = null
    private var remove: (() -> Unit)? = null
    val visible
        get() = view != null

    fun sync() {
        val target: Context? =
            when {
                !sky.active || !sky.unlocked -> null
                sky.screen != null -> sky.screen
                sky.ui != null -> sky.ui
                Settings.canDrawOverlays(sky) -> sky
                else -> null
            }
        if (host === target) return
        runCatching { remove?.invoke() }
        host = null
        view = null
        remove = null
        if (target == null) return
        val wave = ListeningWave(target)
        if (target is Main) {
            val root = target.findViewById<FrameLayout>(android.R.id.content)
            root.addView(wave, FrameLayout.LayoutParams(-1, -1))
            remove = { root.removeView(wave) }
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
            if (type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) params.alpha = .76f
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (runCatching { wm.addView(wave, params) }.isFailure) return
            remove = { wm.removeView(wave) }
        }
        host = target
        view = wave
    }
}

class ListeningWave(c: Context) : Motion(c) {
    private val field = DotBorder(resources.displayMetrics.density)
    private val sky = c.applicationContext as Sky

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun drawFrame(canvas: Canvas, w: Float, h: Float) {
        field.draw(canvas, w, h, time, sky.level)
    }
}

/** Cache points and inward normals along the curved perimeter when the screen size changes. */
class DotBorder(private val d: Float) {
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
        gradient =
            SweepGradient(
                w / 2,
                h / 2,
                intArrayOf(
                    0xff62ffdf.toInt(),
                    0xff71d4ff.toInt(),
                    0xffb59aff.toInt(),
                    0xffffa7d4.toInt(),
                    0xff88cfff.toInt(),
                    0xff62ffdf.toInt(),
                ),
                null,
            )
        val path = Path().apply { addRoundRect(0f, 0f, w, h, 28 * d, 28 * d, Path.Direction.CW) }
        val m = PathMeasure(path, true)
        val count = max(1, (m.length / (5 * d)).toInt())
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

    fun draw(c: Canvas, w: Float, h: Float, time: Float, input: Float) {
        if (w < 1 || h < 1) return
        if (w != width || h != height) resize(w, h)
        level += (input - level) * if (input > level) .4f else .095f
        rotation.setRotate(time * 52, w / 2, h / 2)
        gradient.setLocalMatrix(rotation)
        paint.style = Paint.Style.STROKE
        for (layer in 12 downTo 1) {
            paint.strokeWidth = d * (layer * (3.55f + level * .82f) + sin(time * 3f) * .9f)
            paint.alpha = if (layer == 1) 238 else (9 + (12 - layer) * 2 + level * 7).toInt()
            c.drawRoundRect(0f, 0f, w, h, 28 * d, 28 * d, paint)
        }
        paint.style = Paint.Style.FILL
        val count = points.size / 2
        for (layer in 0..2) {
            for (i in 0 until count) {
                val u = i * 6.283185f / count
                val carrier = sin(u * 8 - time * 4.1f + layer * .58f)
                val pulse = .5f + .5f * cos(u * 3 + time * 2)
                val wave = (.5f + .5f * carrier) * (.3f + .7f * pulse)
                val offset =
                    d * (5.4f + layer * 4.4f + wave * (6f + level * 18f) * (1 + layer * .3f))
                points[2 * i] = basis[4 * i] + basis[4 * i + 2] * offset
                points[2 * i + 1] = basis[4 * i + 1] + basis[4 * i + 3] * offset
            }
            if (layer == 0) {
                shadow.strokeWidth = d * (4.6f + level * .7f)
                c.drawPoints(points, shadow)
                paint.strokeWidth = d * (12 + level * 6)
                paint.alpha = 22
                c.drawPoints(points, paint)
            }
            paint.strokeWidth = d * (3.1f - layer * .52f + level * .85f)
            paint.alpha = 255 - layer * 91
            c.drawPoints(points, paint)
        }
    }
}
