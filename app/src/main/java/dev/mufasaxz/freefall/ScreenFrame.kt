package dev.mufasaxz.freefall

import android.graphics.Rect
import kotlin.math.roundToInt

/** Capture only one window and return OCR boxes to its physical display coordinates. */
internal data class ScreenFrame(
    val pkg: String,
    val window: Int,
    val rotation: Int,
    val bounds: Rect,
    val display: Rect,
) {
    fun crop(width: Int, height: Int): Rect? = transform(bounds, display, Rect(0, 0, width, height))

    fun map(box: Rect, width: Int, height: Int): Rect? =
        transform(box, Rect(0, 0, width, height), bounds)

    private fun transform(value: Rect, source: Rect, dest: Rect): Rect? {
        if (source.isEmpty || dest.isEmpty || !source.contains(value) || value.isEmpty) return null
        fun x(v: Int) =
            dest.left + ((v - source.left).toDouble() * dest.width() / source.width()).roundToInt()
        fun y(v: Int) =
            dest.top + ((v - source.top).toDouble() * dest.height() / source.height()).roundToInt()
        return Rect(x(value.left), y(value.top), x(value.right), y(value.bottom)).takeUnless {
            it.isEmpty
        }
    }
}
