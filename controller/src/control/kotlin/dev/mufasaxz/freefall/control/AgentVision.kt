package dev.mufasaxz.freefall.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.ScreenshotResult
import android.graphics.*
import android.os.Build
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.util.concurrent.RejectedExecutionException
import kotlin.math.roundToInt

// Window capture excludes notifications, the keyboard and Pip's own overlay.
internal fun ControlService.agentImage(
    source: SelectionSource,
    marks: AgentScreen,
    onBusy: (() -> Unit)? = null,
    ready: (String?) -> Unit,
) {
    if (Build.VERSION.SDK_INT < 34 || !agentVision || tree.activeWindowId() != source.windowId)
        return ready(null)
    if (
        marks.source.windowId != source.windowId ||
            marks.source.packageName != source.packageName ||
            !marks.source.visionSafe ||
            marks.source.requiresPerson()
    )
        return ready(null)
    val window = windows.singleOrNull { it.id == source.windowId } ?: return ready(null)
    val bounds = Rect().also(window::getBoundsInScreen)
    if (bounds.isEmpty) return ready(null)
    try {
        takeScreenshotOfWindow(
            source.windowId,
            mainExecutor,
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) {
                    if (
                        errorCode ==
                            AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT &&
                            onBusy != null
                    )
                        onBusy()
                    else ready(null)
                }

                override fun onSuccess(screenshot: ScreenshotResult) {
                    if (!agentVision || tree.activeWindowId() != source.windowId) {
                        screenshot.hardwareBuffer.close()
                        return ready(null)
                    }
                    try {
                        reads.execute {
                            val image =
                                try {
                                    screenshot.hardwareBuffer.use { buffer ->
                                        Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
                                            ?.jpegThumbnail(marks, bounds)
                                    }
                                } catch (_: RuntimeException) {
                                    null
                                }
                            mainExecutor.execute { ready(image) }
                        }
                    } catch (_: RejectedExecutionException) {
                        screenshot.hardwareBuffer.close()
                        ready(null)
                    }
                }
            },
        )
    } catch (_: RuntimeException) {
        ready(null)
    }
}

// Number only the same reviewed rows the model is permitted to act on.
internal fun AgentScreen.mark(canvas: Canvas, bounds: Rect) {
    if (bounds.isEmpty || !source.visionSafe || source.requiresPerson()) return
    val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
        }
    val xScale = canvas.width.toFloat() / bounds.width()
    val yScale = canvas.height.toFloat() / bounds.height()
    val occupied = mutableListOf<RectF>()
    for ((id, _, target) in
        items.sortedByDescending {
            (it.target.right - it.target.left) * (it.target.bottom - it.target.top)
        }) {
        if (!target.available || !target.actionable) continue
        val r =
            RectF(
                (target.left - bounds.left) * xScale,
                (target.top - bounds.top) * yScale,
                (target.right - bounds.left) * xScale,
                (target.bottom - bounds.top) * yScale,
            )
        if (!r.intersect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat())) continue
        p.style = Paint.Style.STROKE
        p.color = 0xff7738dc.toInt()
        p.strokeWidth = 2f
        canvas.drawRect(r, p)
        val number = "[$id]"
        val w = p.measureText(number) + 7f
        val x = r.left.coerceAtMost(canvas.width - w).coerceAtLeast(0f)
        val y = r.top.coerceAtMost(canvas.height - 20f).coerceAtLeast(0f)
        val tag = RectF(x, y, x + w, y + 20)
        while (occupied.any { RectF.intersects(it, tag) } && tag.right + w < r.right) tag.offset(
            w,
            0f,
        )
        occupied.add(tag)
        p.style = Paint.Style.FILL
        p.color = 0xff442392.toInt()
        canvas.drawRoundRect(tag, 4f, 4f, p)
        p.color = Color.WHITE
        canvas.drawText(number, tag.left + 3.5f, tag.top + 15f, p)
    }
}

private fun Bitmap.jpegThumbnail(marks: AgentScreen, bounds: Rect): String? {
    val ratio = minOf(1f, 960f / maxOf(width, height))
    val resized =
        Bitmap.createBitmap(
            maxOf(1, (width * ratio).roundToInt()),
            maxOf(1, (height * ratio).roundToInt()),
            Bitmap.Config.ARGB_8888,
        )
    return try {
        val copy = copy(Bitmap.Config.ARGB_8888, false) ?: return null
        val canvas = Canvas(resized)
        try {
            canvas.drawBitmap(
                copy,
                null,
                Rect(0, 0, canvas.width, canvas.height),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
        } finally {
            copy.recycle()
        }
        marks.mark(canvas, bounds)
        val bytes = ByteArrayOutputStream()
        if (!resized.compress(Bitmap.CompressFormat.JPEG, 78, bytes) || bytes.size() > 480 * 1024)
            return null
        "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
    } finally {
        if (resized !== this) resized.recycle()
        recycle()
    }
}
