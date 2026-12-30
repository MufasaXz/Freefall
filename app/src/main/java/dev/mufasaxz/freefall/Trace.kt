package dev.mufasaxz.freefall

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.hypot

/**
 * How a hand would draw one letter of a font. A font only knows the outline of a letter. Where the two
 * sides of a stroke run beside each other, a pen between them draws both, so following the outline from
 * the right place gives back the stroke. A letter with a hole, such as o or e, is drawn as a loop.
 */
internal class Trace private constructor(private val parts: List<Part>) {
    private class Part(val points: FloatArray, val start: Int, val loop: Boolean, val length: Float, val nib: Float)

    val length = parts.sumOf { it.length.toDouble() }.toFloat()

    /** Adds what is covered at [t] to [out], one path for each width of nib, and leaves the tip in [tip]. */
    fun cover(t: Float, tip: FloatArray, draw: (Path, Float) -> Unit) {
        var left = t * length
        for (part in parts) {
            if (left <= 0) return
            val f = (left / part.length).coerceAtMost(1f)
            left -= part.length
            val n = part.points.size / 2
            path.rewind()
            fun x(i: Int) = part.points[(i % n + n) % n * 2]
            fun y(i: Int) = part.points[(i % n + n) % n * 2 + 1]
            path.moveTo(x(part.start), y(part.start))
            val reach = f * if (part.loop) n.toFloat() else n / 2f
            val whole = reach.toInt()
            val rest = reach - whole
            for (i in 1..whole) path.lineTo(x(part.start + i), y(part.start + i))
            val ax = x(part.start + whole) + (x(part.start + whole + 1) - x(part.start + whole)) * rest
            val ay = y(part.start + whole) + (y(part.start + whole + 1) - y(part.start + whole)) * rest
            path.lineTo(ax, ay)
            tip[0] = ax
            tip[1] = ay
            if (!part.loop) {
                path.moveTo(x(part.start), y(part.start))
                for (i in 1..whole) path.lineTo(x(part.start - i), y(part.start - i))
                val bx = x(part.start - whole) + (x(part.start - whole - 1) - x(part.start - whole)) * rest
                val by = y(part.start - whole) + (y(part.start - whole - 1) - y(part.start - whole)) * rest
                path.lineTo(bx, by)
                tip[0] = (ax + bx) / 2
                tip[1] = (ay + by) / 2
            }
            draw(path, part.nib)
        }
    }

    companion object {
        const val SIZE = 100f
        private const val STEPS = 44
        private val path = Path()

        /** Null for words in joined scripts and for empty signs, which are uncovered from the side instead. */
        fun of(text: String, paint: Paint): Trace? {
            val outline = Path()
            val old = paint.textSize
            paint.textSize = SIZE
            paint.getTextPath(text, 0, text.length, 0f, 0f, outline)
            paint.textSize = old
            val measure = PathMeasure(outline, true)
            class Ring(val points: FloatArray, val length: Float, val area: Float, val box: RectF)
            val rings = mutableListOf<Ring>()
            val spot = FloatArray(2)
            do {
                val long = measure.length
                if (long < 4f) continue
                val points = FloatArray(STEPS * 2)
                val box = RectF(1e6f, 1e6f, -1e6f, -1e6f)
                for (i in 0 until STEPS) {
                    measure.getPosTan(long * i / STEPS, spot, null)
                    points[i * 2] = spot[0]
                    points[i * 2 + 1] = spot[1]
                    box.union(spot[0], spot[1])
                }
                box.set(points.filterIndexed { i, _ -> i % 2 == 0 }.min(), points.filterIndexed { i, _ -> i % 2 == 1 }.min(), points.filterIndexed { i, _ -> i % 2 == 0 }.max(), points.filterIndexed { i, _ -> i % 2 == 1 }.max())
                var area = 0f
                for (i in 0 until STEPS) {
                    val j = (i + 1) % STEPS
                    area += points[i * 2] * points[j * 2 + 1] - points[j * 2] * points[i * 2 + 1]
                }
                rings += Ring(points, long, area / 2, box)
            } while (measure.nextContour())
            if (rings.isEmpty() || rings.size > 14) return null
            val main = rings.maxBy { abs(it.area) }
            val solid = rings.filter { it.area * main.area > 0 }
            val holes = rings - solid.toSet()
            val parts =
                solid.map { ring ->
                    val inside = holes.filter { ring.box.contains(it.box) }
                    val stem = 2 * (abs(ring.area) - inside.sumOf { abs(it.area).toDouble() }.toFloat()) / (ring.length + inside.sumOf { it.length.toDouble() }.toFloat())
                    val loop = inside.isNotEmpty()
                    fun gap(a: Int, b: Int): Float {
                        val i = (a % STEPS + STEPS) % STEPS
                        val j = (b % STEPS + STEPS) % STEPS
                        return hypot(ring.points[i * 2] - ring.points[j * 2], ring.points[i * 2 + 1] - ring.points[j * 2 + 1])
                    }
                    val start =
                        if (loop) (0 until STEPS).minBy { ring.points[it * 2 + 1] - ring.points[it * 2] * .35f }
                        else {
                            // Both ends of a stroke fit equally well. A hand begins at the upper left one.
                            val cost = FloatArray(STEPS) { s -> (1 until STEPS / 2).sumOf { gap(s + it, s - it).toDouble() }.toFloat() }
                            val best = cost.min()
                            (0 until STEPS).filter { cost[it] <= best * 1.12f + 1f }.minBy { ring.points[it * 2 + 1] + ring.points[it * 2] * .5f }
                        }
                    Part(ring.points, start, loop, if (loop) ring.length else ring.length / 2, stem.coerceIn(3f, 26f) * if (loop) 2.5f else 1.7f)
                }
            // Dots and accents come after the letter they belong to.
            val big = parts.maxOf { it.length }
            return Trace(parts.sortedWith(compareBy({ it.length < big * .3f }, { it.points.filterIndexed { i, _ -> i % 2 == 1 }.min() })))
        }
    }
}
