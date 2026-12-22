package dev.mufasaxz.freefall

import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import dev.mufasaxz.freefall.control.BluInk.Stroke

internal object DrawingArt {
    // Word count cannot distinguish a two-word portrait from a two-word symbol.
    fun needsDetail(idea: String): Boolean =
        DrawingRequest.detailed(idea) ||
            (Markings.illustration(idea) == null && Illustrations.detailed(idea) == null)

    // Validate the visible result as well as the JSON. A single filled silhouette,
    // repeated outlines or a cluster of pen taps isn't a finished illustration.
    fun detailed(rows: List<Stroke>) = hasDetail(rows.map { it.path })

    fun hasDetail(paths: List<Path>): Boolean {
        val marks = mutableSetOf<RectF>()
        val bounds = RectF(100f, 100f, 0f, 0f)
        val line = Path()
        val rect = RectF()
        for (path in paths) {
            val cursor = PathMeasure(path, false)
            do {
                if (cursor.length < 2f) continue
                line.rewind()
                if (!cursor.getSegment(0f, cursor.length, line, true)) continue
                line.computeBounds(rect, true)
                marks.add(RectF(rect))
                bounds.union(rect.left, rect.top)
                bounds.union(rect.right, rect.bottom)
            } while (cursor.nextContour())
        }
        return marks.size >= 8 && bounds.width() >= 25f && bounds.height() >= 25f
    }
}
