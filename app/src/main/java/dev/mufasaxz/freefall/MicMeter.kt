package dev.mufasaxz.freefall

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.TextView

/** Reads the existing hands-free level. Visiting Settings never starts a recorder. */
internal class MicMeter(context: Context, private val state: TextView) : View(context) {
    private val sky = context.applicationContext as Sky
    private val palette = context.palette()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val history = FloatArray(16)
    private var live = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun refresh() {
        val session = sky.session
        live = session?.ready == true && session.listening && sky.unlocked
        state.text =
            when {
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                    PackageManager.PERMISSION_GRANTED -> "Mic permission needed"
                session?.micBlocked == true -> "Mic muted or busy"
                live -> "Mic on · Say “Hey ${sky.wake}”"
                session?.listening == true -> "Preparing the mic"
                else -> "Hands-free voice is off"
            }
        if (!live) history.fill(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val step = width.toFloat() / history.size
        paint.strokeWidth = step * .6f
        val running = live && sky.ui === context && isShown
        if (running) {
            history.copyInto(history, 0, 1)
            history[history.lastIndex] = kotlin.math.sqrt(sky.level.coerceIn(0f, 1f))
        }
        for ((i, v) in history.withIndex()) {
            val x = step * (i + .5f)
            val mid = height / 2f
            val length = (mid - step) * v + step * .12f
            paint.color = palette.accent
            paint.alpha = if (live) (120 + v * 135).toInt() else 88
            canvas.drawLine(x, mid - length, x, mid + length, paint)
        }
        if (running) postInvalidateDelayed(80)
    }
}
