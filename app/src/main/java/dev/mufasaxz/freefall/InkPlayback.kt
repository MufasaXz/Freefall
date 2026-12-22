package dev.mufasaxz.freefall

import android.graphics.*
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import dev.mufasaxz.freefall.control.BluInk.Stroke
import kotlin.math.*

/** One 100 × 100 drawing timeline for both the editor and touch-through overlays. */
internal class InkPlayback(private val palette: Palette) {
    var monochrome = false
    private val brush =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    private val segment = Path()
    private val nib = FloatArray(2)
    private val previous = FloatArray(2)
    private val lines = mutableListOf<Line>()
    // Keep stream position independent of edits. Undoing a stroke must not resurrect it on the
    // next preview. The provider returns immutable prefix objects for successive snapshots.
    private val received = mutableListOf<Stroke>()
    private var resumed = 0L
    private var offset = 0f
    private val end
        get() = lines.lastOrNull()?.finish ?: 0f

    val count
        get() = lines.size

    private inner class Line(val stroke: Stroke) {
        val measure = PathMeasure(stroke.path, false)
        val length = measure.length
        val filled = measure.isClosed && length > 4f
        private val tint = legible(stroke.color)
        val color
            get() = if (monochrome) palette.fg else tint

        val start = FloatArray(2)
        val stop = FloatArray(2)
        val duration = (68f + length * 4.5f).coerceAtMost(1150f)
        var travel = 0f
        var begin = 0f
        val finish
            get() = begin + duration

        init {
            measure.getPosTan(0f, start, null)
            measure.getPosTan(length, stop, null)
        }
    }

    private fun legible(color: Int): Int {
        val opaque = color or Color.BLACK
        for (step in 0..10) {
            val candidate = ColorUtils.blendARGB(opaque, palette.fg, step / 10f)
            if (ColorUtils.calculateContrast(candidate, palette.base) >= 3.3) return candidate
        }
        return palette.fg
    }

    private fun add(stroke: Stroke) {
        if (lines.size >= 128 || !stroke.width.isFinite()) return
        val line = Line(Stroke(Path(stroke.path), stroke.color, stroke.width.coerceIn(.6f, 3.6f)))
        if (!line.length.isFinite() || line.length <= 0f) return
        lines.lastOrNull()?.let { last ->
            val gap = hypot(line.start[0] - last.stop[0], line.start[1] - last.stop[1])
            line.travel = (38f + gap * 1.9f).coerceAtMost(138f)
            line.begin = last.finish + line.travel
        }
        lines.add(line)
    }

    fun load(strokes: List<Stroke>, now: Long = SystemClock.uptimeMillis()) {
        lines.clear()
        received.clear()
        append(strokes, now)
        replay(now)
    }

    fun update(strokes: List<Stroke>, now: Long = SystemClock.uptimeMillis()) {
        if (strokes.size < received.size || received.indices.any { strokes[it] !== received[it] }) {
            load(strokes, now)
        } else if (strokes.size > received.size) {
            append(strokes.subList(received.size, strokes.size), now)
        }
    }

    fun append(strokes: List<Stroke>, now: Long = SystemClock.uptimeMillis()) {
        // A long queue can run faster but adding a line never moves the tip backwards.
        offset = position(now)
        resumed = now
        for (stroke in strokes) {
            if (received.size >= 128) break
            received.add(stroke)
            add(stroke)
        }
    }

    fun replay(now: Long = SystemClock.uptimeMillis()) {
        resumed = now
        offset = 0f
    }

    fun finish() {
        offset = end
    }

    fun addPen(path: Path) {
        add(Stroke(path, palette.accent, PEN_WIDTH))
        finish()
    }

    fun undo() {
        if (lines.isNotEmpty()) lines.removeAt(lines.lastIndex)
        finish()
    }

    private fun position(now: Long): Float {
        val speed = max(1f, (end - offset) / 8500f)
        return min(end, offset + max(0, now - resumed) * speed)
    }

    fun snapshot(): List<Stroke> = lines.map { it.stroke.run { Stroke(Path(path), color, width) } }

    // The caller owns frame invalidation. A stalled stream draws its last complete state once.
    fun draw(canvas: Canvas, now: Long, animate: Boolean, overlay: Boolean = false): Boolean {
        val at = if (animate) position(now) else end
        for (i in lines.indices) {
            val line = lines[i]
            if (at >= line.finish) {
                ink(canvas, line, line.stroke.path, overlay)
                continue
            }
            if (at < line.begin && i > 0) {
                val last = lines[i - 1].stop
                val t = (1f - (line.begin - at) / line.travel).coerceIn(0f, 1f)
                val f = t * t * (3f - 2f * t)
                val lift = sin(PI.toFloat() * t)
                nib[0] = last[0] + (line.start[0] - last[0]) * f
                nib[1] = last[1] + (line.start[1] - last[1]) * f - lift * 3.8f
                tip(canvas, line.color, lift)
                return true
            }
            val t = ((at - line.begin) / line.duration).coerceIn(0f, 1f)
            val length = line.length * (t - .073f * sin(2f * PI.toFloat() * t))
            segment.rewind()
            if (line.measure.getSegment(0f, length, segment, true))
                ink(canvas, line, segment, overlay, ((t - .74f) / .26f).coerceIn(0f, 1f))
            line.measure.getPosTan(length, nib, null)
            brush.style = Paint.Style.FILL
            for (k in 1..9) {
                val d = length - k * 1.25f
                if (d < 0) break
                line.measure.getPosTan(d, previous, null)
                val wobble = sin(k * 2.7f + at * .012f) * k * .23f
                brush.color = if (k % 3 == 1) line.color else palette.fg
                brush.alpha = 238 - k * 22
                canvas.drawCircle(
                    previous[0] + wobble,
                    previous[1] - k * .13f,
                    1f - .083f * k,
                    brush,
                )
            }
            tip(canvas, line.color, 0f)
            return true
        }
        return false
    }

    private fun ink(canvas: Canvas, line: Line, path: Path, overlay: Boolean, amount: Float = 1f) {
        if (line.filled && !monochrome && amount > 0) {
            brush.style = Paint.Style.FILL
            brush.color = line.stroke.color or Color.BLACK
            brush.alpha = (amount * 255).roundToInt()
            canvas.drawPath(line.stroke.path, brush)
        }
        brush.style = Paint.Style.STROKE
        val width = line.stroke.width
        if (overlay) {
            brush.color = palette.base
            brush.alpha = 211
            brush.strokeWidth = width + .93f
            canvas.drawPath(path, brush)
        }
        brush.strokeWidth = width
        brush.color = line.color
        canvas.drawPath(path, brush)
    }

    private fun tip(canvas: Canvas, color: Int, lift: Float) {
        val x = nib[0]
        val y = nib[1]
        val r = 1.8f + .6f * lift
        brush.style = Paint.Style.FILL
        brush.color = color
        brush.alpha = 64
        canvas.drawCircle(x, y, r * 2.5f, brush)
        brush.color = Color.WHITE
        canvas.drawCircle(x, y, r, brush)
        brush.color = color
        canvas.drawCircle(x, y, r * .72f, brush)
        brush.color = Color.WHITE
        canvas.drawCircle(x - .33f, y - .42f, .4f, brush)
    }

    companion object {
        const val PEN_WIDTH = 1.48f
    }
}
