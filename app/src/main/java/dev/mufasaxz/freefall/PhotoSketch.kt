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

    /** Three box passes are close to a Gaussian, at a cost that doesn't grow with the radius. */
    private fun blur(source: FloatArray, w: Int, h: Int, sigma: Float): FloatArray {
        val r = max(1, (sqrt(4 * sigma * sigma + 1) / 2).roundToInt())
        var from = source
        for (pass in 0 until 2) {
            val across = FloatArray(source.size)
            for (y in 0 until h) {
                var sum = 0f
                val row = y * w
                for (k in -r..r) sum += from[row + k.coerceIn(0, w - 1)]
                for (x in 0 until w) {
                    across[row + x] = sum / (2 * r + 1)
                    sum += from[row + (x + r + 1).coerceAtMost(w - 1)] - from[row + (x - r).coerceAtLeast(0)]
                }
            }
            val down = FloatArray(source.size)
            for (x in 0 until w) {
                var sum = 0f
                for (k in -r..r) sum += across[k.coerceIn(0, h - 1) * w + x]
                for (y in 0 until h) {
                    down[y * w + x] = sum / (2 * r + 1)
                    sum += across[(y + r + 1).coerceAtMost(h - 1) * w + x] - across[(y - r).coerceAtLeast(0) * w + x]
                }
            }
            from = down
        }
        return from
    }

    /**
     * Averages the line response along the direction the picture flows in. Broken texture cancels
     * out and a real contour joins up, which is the difference between scribble and a pen line.
     */
    private fun follow(
        response: FloatArray,
        base: FloatArray,
        w: Int,
        h: Int,
        size: Float,
    ): FloatArray {
        val xx = FloatArray(base.size)
        val yy = FloatArray(base.size)
        val xy = FloatArray(base.size)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val gx = base[i + 1] - base[i - 1]
            val gy = base[i + w] - base[i - w]
            xx[i] = gx * gx
            yy[i] = gy * gy
            xy[i] = gx * gy
        }
        val a = blur(xx, w, h, 4f * size)
        val b = blur(yy, w, h, 4f * size)
        val m = blur(xy, w, h, 4f * size)
        // The tangent runs across the strongest change in brightness.
        for (i in base.indices) {
            val angle = .5f * atan2(2 * m[i], a[i] - b[i])
            xx[i] = -sin(angle)
            yy[i] = cos(angle)
        }
        val out = FloatArray(base.size)
        val reach = 7
        val step = 1.5f * size
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            // Flat areas have nothing to join.
            if (abs(response[i]) < .0012f) continue
            var sum = response[i] * 1.2f
            var weight = 1.2f
            for (side in 0..1) {
                var px = x.toFloat()
                var py = y.toFloat()
                var dx = if (side == 0) xx[i] else -xx[i]
                var dy = if (side == 0) yy[i] else -yy[i]
                for (k in 1..reach) {
                    px += dx * step
                    py += dy * step
                    val nx = px.roundToInt()
                    val ny = py.roundToInt()
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) break
                    val j = ny * w + nx
                    val f = 1f - k / (reach + 2f)
                    sum += response[j] * f
                    weight += f
                    val keep = if (xx[j] * dx + yy[j] * dy < 0) -1 else 1
                    dx = xx[j] * keep
                    dy = yy[j] * keep
                }
            }
            out[i] = sum / weight
        }
        return out
    }

    /** Removes specks, which are what makes a traced picture look dirty. */
    private fun clean(strength: FloatArray, w: Int, h: Int, least: Int) {
        val seen = BooleanArray(strength.size)
        val queue = IntArray(strength.size)
        for (start in strength.indices) {
            if (seen[start] || strength[start] < .12f) {
                if (!seen[start]) strength[start] = 0f
                continue
            }
            var head = 0
            var tail = 0
            queue[tail++] = start
            seen[start] = true
            while (head < tail) {
                val i = queue[head++]
                val x = i % w
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val j = i + dy * w + dx
                    if (nx < 0 || nx >= w || j < 0 || j >= strength.size || seen[j]) continue
                    if (strength[j] < .12f) continue
                    seen[j] = true
                    queue[tail++] = j
                }
            }
            if (tail < least) for (k in 0 until tail) strength[queue[k]] = 0f
        }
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
        val gray = FloatArray(w * h)
        val depth = FloatArray(w * h)
        val job = currentCoroutineContext()
        for (i in pixels.indices) {
            val rgb = pixels[i]
            gray[i] = (Color.red(rgb) * 54 + Color.green(rgb) * 183 + Color.blue(rgb) * 19) / 65280f
            // Equal steps should look equal, or everything in shadow loses its lines.
            depth[i] = gray[i].pow(.55f)
        }
        // Lines are where a small neighbourhood is darker than a slightly larger one. Smoothing
        // first keeps grain, JPEG blocks and brush texture from turning into scribble.
        val size = max(w, h) / 1120f
        val base = blur(depth, w, h, 1.7f * size)
        val fine = blur(base, w, h, 1.15f * size)
        val wide = blur(base, w, h, 3.4f * size)
        val form = blur(base, w, h, 5f * size)
        job.ensureActive()
        val strength = FloatArray(w * h)
        val lines = follow(FloatArray(w * h) { wide[it] - fine[it] }, base, w, h, size)
        job.ensureActive()
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (outside[i] || Color.alpha(pixels[i]) < 36) continue
            strength[i] = ((lines[i] - .0052f) / .011f).coerceIn(0f, 1f)
            val a = if (x > 0) i - 1 else i
            val b = if (x < w - 1) i + 1 else i
            val u = if (y > 0) i - w else i
            val v = if (y < h - 1) i + w else i
            if (outside[a] || outside[b] || outside[u] || outside[v]) strength[i] = 1f
        }
        job.ensureActive()
        clean(strength, w, h, (150 * size * size).roundToInt().coerceAtLeast(24))
        val colors = SketchLayers.spectrum
        val ramp =
            IntArray(w + h) { k ->
                val u = (k * (colors.size - 1f) / (w + h)).coerceIn(0f, colors.size - 1.001f)
                val a = u.toInt()
                ColorUtils.blendARGB(ColorUtils.blendARGB(colors[a], colors[a + 1], u - a), Color.WHITE, .8f)
            }
        val edges = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (outside[i] || Color.alpha(pixels[i]) < 36) {
                pixels[i] = 0
                continue
            }
            edges[i] =
                ColorUtils.setAlphaComponent(
                    ramp[x + y],
                    // Smooth shading under the lines gives the face and folds their form.
                    (max(strength[i], .34f * form[i].coerceIn(0f, 1f).pow(1.8f)) * 255).roundToInt(),
                )
            // The painted plate keeps the picture's own colours.
            val raw = pixels[i] or Color.BLACK
            pixels[i] =
                if (original) raw
                else {
                    val light = (.26f + .74f * sqrt(gray[i])) * (1 - .5f * strength[i])
                    ColorUtils.blendARGB(Color.BLACK, ramp[x + y], light.coerceIn(.01f, 1f))
                }
        }
        val ink = Bitmap.createBitmap(edges, w, h, Bitmap.Config.ARGB_8888)
        val color = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return SketchLayers(ink, color, 90)
    }
}
