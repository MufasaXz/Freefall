package dev.mufasaxz.freefall

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import dev.mufasaxz.freefall.control.BluInk.Stroke

internal object DrawingArt {
    // Match the complete title. A change of style, location, subject or pose
    // needs a new illustration, even when it mentions a familiar work.
    fun reference(idea: String): Int? {
        val title =
            Commands.clean(idea)
                .trim('"', '“', '”', '.', '!', '?')
                .removePrefix("very ")
                .removePrefix("detailed ")
                .removePrefix("portrait of ")
                .removePrefix("painting of ")
                .removePrefix("the ")
                .removeSuffix(" painting")
        return when (title) {
            "mona lisa",
            "monalisa",
            "mona liza",
            "mona leesa",
            "la gioconda",
            "la joconde",
            "leonardo da vinci’s mona lisa",
            "leonardo da vinci's mona lisa",
            "mona lisa by leonardo da vinci" -> R.drawable.art_mona_lisa
            "starry night",
            "starry night by vincent van gogh",
            "starry night by van gogh" -> R.drawable.art_starry_night
            "girl with a pearl earring",
            "girl with the pearl earring",
            "girl with a pearl earring by johannes vermeer" -> R.drawable.art_pearl_earring
            else -> null
        }
    }

    suspend fun trace(resources: Resources, id: Int): SketchLayers {
        val source = requireNotNull(BitmapFactory.decodeResource(resources, id))
        return try {
            PhotoSketch.create(source, original = true, fullScene = true)
        } finally {
            source.recycle()
        }
    }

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
