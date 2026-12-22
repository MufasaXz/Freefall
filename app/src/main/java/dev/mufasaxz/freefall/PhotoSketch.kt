package dev.mufasaxz.freefall

import android.graphics.*
import androidx.core.graphics.ColorUtils
import kotlin.math.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Trace the selected image itself. Keep high-frequency detail that would be lost in a text model's
 * point budget.
 */
internal object PhotoSketch {
    private val trace =
        Regex(
            """(?i)^(?:(?:can you|could you|please|help me) )*(?:draw|trace|outline|sketch|paint|doodle|make (?:me )?(?:a )?(?:sketch|drawing) of)(?: (?:me|this|that|the|my|his|her|their|a|an|of|it|picture|image|photo|pic|portrait|face|as|is|same|exactly|like|detailed|with|all|details|please|in|full|original|colou?rs?|black|and|white|ink|only|monochrome|without|attached|high|detail|sketch|again))*[.!?]*$"""
        )

    fun direct(words: String) = trace.matches(words.trim())

    /**
     * Ignore a flat background only when it reaches the image border. Retain matching interior
     * highlights.
     */
    private fun paper(pixels: IntArray, w: Int, h: Int): BooleanArray {
        val exterior = BooleanArray(pixels.size)
        val samples =
            intArrayOf(0, w - 1, pixels.size - w, pixels.lastIndex, w / 2, pixels.size - w / 2 - 1)
        fun similar(a: Int, b: Int) =
            abs(Color.red(a) - Color.red(b)) +
                abs(Color.blue(a) - Color.blue(b)) +
                abs(Color.green(a) - Color.green(b)) +
                abs(Color.alpha(a) - Color.alpha(b)) < 73
        val base =
            samples
                .map { pixels[it] }
                .firstOrNull { a -> samples.count { similar(a, pixels[it]) } >= 4 }
                ?: return exterior
        val queue = IntArray(pixels.size)
        var head = 0
        var tail = 0
        fun visit(i: Int) {
            if (exterior[i] || !similar(pixels[i], base)) return
            exterior[i] = true
            queue[tail++] = i
        }
        for (x in 0 until w) {
            visit(x)
            visit(pixels.size - w + x)
        }
        for (y in 0 until h) {
            visit(y * w)
            visit(y * w + w - 1)
        }
        while (head < tail) {
            val i = queue[head++]
            if (i >= w) visit(i - w)
            if (i + w < pixels.size) visit(i + w)
            if (i % w != 0) visit(i - 1)
            if (i % w != w - 1) visit(i + 1)
        }
        return exterior
    }

    suspend fun create(
        source: Bitmap,
        original: Boolean,
        fullScene: Boolean = false,
    ): SketchLayers {
        val factor = (1120f / max(source.width, source.height)).coerceAtMost(3f)
        val w = (source.width * factor).roundToInt().coerceAtLeast(3)
        val h = (source.height * factor).roundToInt().coerceAtLeast(3)
        val pixels = IntArray(w * h)
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== source) scaled.recycle()
        // A dark dress or a night sky can touch every edge of a painting.
        val outside = if (fullScene) BooleanArray(pixels.size) else paper(pixels, w, h)
        val gray = IntArray(w * h)
        val soft = IntArray(w * h)
        val histogram = IntArray(256)
        var visible = 0
        for (i in pixels.indices) {
            val rgb = pixels[i]
            val v = (Color.red(rgb) * 54 + Color.green(rgb) * 183 + Color.blue(rgb) * 19) shr 8
            gray[i] = v
            if (!outside[i] && Color.alpha(rgb) > 50) {
                histogram[v]++
                visible++
            }
        }
        fun percentile(f: Float): Int {
            var count = 0
            for (i in histogram.indices) {
                count += histogram[i]
                if (count > visible * f) return i
            }
            return 255
        }
        val low = percentile(.035f)
        val range = max(50, percentile(.965f) - low)
        // A narrow binomial blur suppresses JPEG noise, then use opposite gradients to locate fine
        // edges.
        gray.copyInto(soft)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            soft[i] =
                (gray[i] * 4 +
                    (gray[i - 1] + gray[i + 1] + gray[i - w] + gray[i + w]) * 2 +
                    gray[i - w - 1] +
                    gray[i - w + 1] +
                    gray[i + w - 1] +
                    gray[i + w + 1]) shr 4
        }
        val colors = SketchLayers.spectrum
        val ramp =
            IntArray(w + h) { k ->
                val u = (k * (colors.size - 1f) / (w + h)).coerceIn(0f, colors.size - 1.001f)
                val a = u.toInt()
                ColorUtils.blendARGB(colors[a], colors[a + 1], u - a)
            }
        val edges = IntArray(w * h)
        val job = currentCoroutineContext()
        for (y in 0 until h) {
            if (y % 32 == 0) job.ensureActive()
            for (x in 0 until w) {
                val i = y * w + x
                val raw = pixels[i]
                if (outside[i] || Color.alpha(raw) < 36) {
                    pixels[i] = 0
                    continue
                }
                val a = if (x > 0) i - 1 else i
                val b = if (x < w - 1) i + 1 else i
                val u = if (y > 0) i - w else i
                val v = if (y < h - 1) i + w else i
                val boundary = outside[a] || outside[b] || outside[u] || outside[v]
                val grad = abs(soft[b] - soft[a]) + abs(soft[v] - soft[u])
                val ridge = abs(4 * gray[i] - soft[a] - soft[b] - soft[u] - soft[v])
                val weight =
                    if (boundary) 1f
                    else ((grad * 1.3f + ridge * .27f - 18f) / 57f).coerceIn(0f, 1f)
                val tint = ramp[x + y]
                val tone = ((soft[i] - low).toFloat() / range).coerceIn(0f, 1f)
                if (fullScene) {
                    // Broad, low-contrast features (cheeks, hair, folds) disappear
                    // in an edge map. Layer fine diagonal pencil marks over a tonal
                    // underdrawing, then accent the contours without flattening the color.
                    val shade = sqrt(tone)
                    val hatch = if ((x + 2 * y) % 9 < 2) .16f else 0f
                    val cross = if ((2 * x - y) % 13 == 0) .10f else 0f
                    val contour = ((grad - 5) / 52f).coerceIn(0f, 1f)
                    val strength = tone * .58f + shade * (hatch + cross + .12f) + contour * .46f
                    val pen = ColorUtils.blendARGB(tint, Color.WHITE, .77f)
                    edges[i] =
                        ColorUtils.setAlphaComponent(
                            pen,
                            (strength * 255).roundToInt().coerceIn(0, 255),
                        )
                    pixels[i] = ColorUtils.blendARGB(raw, Color.BLACK, contour * .17f)
                    continue
                }
                if (weight > .04f) {
                    // Thin each ridge in the direction of the steepest gradient.
                    val step = if (abs(soft[b] - soft[a]) > abs(soft[v] - soft[u])) 1 else w
                    val peak =
                        if (boundary || x < 2 || x >= w - 2 || y < 2 || y >= h - 2) true
                        else {
                            val here = abs(soft[i + step] - soft[i - step])
                            here > abs(soft[i] - soft[i - 2 * step]) &&
                                here >= abs(soft[i + 2 * step] - soft[i])
                        }
                    val edge = ColorUtils.blendARGB(tint, Color.WHITE, .4f)
                    edges[i] =
                        ColorUtils.setAlphaComponent(
                            edge,
                            (weight * if (peak) 236f else 49f).roundToInt(),
                        )
                }
                val relief = if (original) raw or Color.BLACK else tint
                val luminance = if (original) 1f else .26f + .74f * sqrt(tone)
                val hatching = if (tone < .4f && (x + 2 * y) % 11 < 2) .13f else 0f
                val light = (luminance - weight * .54f - hatching).coerceIn(.01f, 1f)
                pixels[i] = ColorUtils.blendARGB(Color.BLACK, relief, light)
            }
        }
        val ink = Bitmap.createBitmap(edges, w, h, Bitmap.Config.ARGB_8888)
        val color = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return SketchLayers(ink, color, 90)
    }
}
