package dev.mufasaxz.freefall

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** Deliberate foreground gestures. Coordinates are display pixels within one allowed window. */
internal data class Touch(val kind: String, val points: List<Int>, val ms: Long) {
    companion object {
        fun parse(text: String): Touch? {
            val m =
                Regex(
                        """(?i)^(tap|double tap|long press|swipe|pinch in|pinch out)(?: at| from)? (\d{1,5})[, ]+(\d{1,5})(?:(?: to|,)? +(\d{1,5})[, ]+(\d{1,5}))?(?: for (\d{2,4})(?: ?ms| milliseconds))?$"""
                    )
                    .matchEntire(text) ?: return null
            val kind = m.groupValues[1].lowercase()
            val points = m.groupValues.slice(2..5).mapNotNull(String::toIntOrNull)
            if ((kind == "swipe") != (points.size == 4)) return null
            val time =
                m.groupValues[6].toLongOrNull()
                    ?: when (kind) {
                        "long press" -> 680L
                        "swipe",
                        "pinch in",
                        "pinch out" -> 420L
                        else -> 50L
                    }
            if (
                time !in 40L..3000L ||
                    kind == "long press" && time < 500 ||
                    kind.endsWith("tap") && time > 150
            )
                return null
            return Touch(kind, points, time)
        }
    }

    fun build(bounds: Rect): GestureDescription? {
        val builder = GestureDescription.Builder()
        val (x, y) = points
        fun add(ax: Int, ay: Int, bx: Int = ax, by: Int = ay, start: Long = 0): Boolean {
            if (!bounds.contains(ax, ay) || !bounds.contains(bx, by)) return false
            val path =
                Path().apply {
                    moveTo(ax.toFloat(), ay.toFloat())
                    if (ax != bx || ay != by) lineTo(bx.toFloat(), by.toFloat())
                }
            builder.addStroke(GestureDescription.StrokeDescription(path, start, ms))
            return true
        }
        val ok =
            when (kind) {
                "swipe" -> add(x, y, points[2], points[3])
                "double tap" -> add(x, y) && add(x, y, start = ms + 75)
                "pinch in",
                "pinch out" -> {
                    val r = bounds.width() / 5
                    val a = if (kind == "pinch in") r else r / 4
                    val b = if (kind == "pinch in") r / 4 else r
                    add(x - a, y, x - b, y) && add(x + a, y, x + b, y)
                }
                else -> add(x, y)
            }
        return if (ok) builder.build() else null
    }
}

internal suspend fun Screen.inject(touch: Touch, window: Int, packageId: String): Boolean {
    val root = root() ?: return false
    if (
        root.windowId != window ||
            root.packageName?.toString() != packageId ||
            packageId == packageName ||
            reviewing
    )
        return false
    val region = root.rect()
    val current =
        windows.singleOrNull {
            it.id == window && it.type == AccessibilityWindowInfo.TYPE_APPLICATION
        } ?: return false
    val (x, y) = touch.points
    val pad = if (touch.kind.startsWith("pinch")) region.width() / 5 else 1
    val area = Rect(x - pad, y - 1, x + pad, y + 1)
    if (touch.points.size == 4) area.union(touch.points[2], touch.points[3])
    if (clear(area)) kotlinx.coroutines.delay(80)
    // A slow phone needs more than a frame to move Blu’s own card away.
    if (blocks(area)) settle(600) { !blocks(area) }
    if (
        blocks(area) ||
            windows.any {
                it.id != window &&
                    it.layer > current.layer &&
                    it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
                    Rect.intersects(area, Rect().also(it::getBoundsInScreen))
            }
    )
        return false
    return perform(touch.build(region) ?: return false, touch.ms)
}

/** Presses one key of the open keyboard while [app] stays in front. */
internal suspend fun Screen.tapKey(at: Rect, app: String): Boolean {
    if (app == packageName || reviewing) return false
    if (clear(at)) kotlinx.coroutines.delay(80)
    if (blocks(at)) settle(600) { !blocks(at) }
    if (blocks(at) || root()?.packageName?.toString() != app) return false
    val spot = Touch("tap", listOf(at.centerX(), at.centerY()), 60L)
    return perform(spot.build(Rect(at).apply { inset(-2, -2) }) ?: return false, spot.ms)
}

private suspend fun Screen.perform(gesture: GestureDescription, ms: Long): Boolean {
    acted()
    return withTimeoutOrNull(ms + 1200L) {
        suspendCancellableCoroutine { pending ->
            val callback =
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(description: GestureDescription) {
                        if (pending.isActive) pending.resume(true)
                    }

                    override fun onCancelled(description: GestureDescription) {
                        if (pending.isActive) pending.resume(false)
                    }
                }
            if (!dispatchGesture(gesture, callback, null) && pending.isActive) pending.resume(false)
        }
    } ?: false
}
