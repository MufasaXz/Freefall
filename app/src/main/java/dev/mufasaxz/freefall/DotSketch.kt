package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import dev.mufasaxz.freefall.control.BluInk
import kotlin.math.*

/** Uniform spacing along curves, with a separate sample interval for each pen lift. */
internal fun sampleDots(path: Path, spacing: Float, output: FloatArray): Int {
    val measure = PathMeasure(path, false)
    var used = 0
    val point = FloatArray(2)
    do {
        val n = (measure.length / spacing).roundToInt().coerceIn(1, output.size / 2)
        val last = if (measure.isClosed) n - 1 else n
        for (i in 0..last) {
            if (used >= output.size) return used
            if (measure.getPosTan(measure.length * i / n, point, null)) {
                output[used++] = point[0]
                output[used++] = point[1]
            }
        }
    } while (measure.nextContour())
    return used
}

/** The leading dots drift into the line. Only finished points are exported. */
internal fun sparkles(c: Canvas, p: Paint, dots: FloatArray, end: Int, size: Int, radius: Float) {
    if (end < 2 || end >= size) return
    p.shader = null
    p.style = Paint.Style.FILL
    p.color = Color.WHITE
    for (i in 0 until min(14, (size - end) / 2)) {
        val a = i / 14f
        val j = end + i * 2
        val spread = a * a * 14 * radius
        p.alpha = ((1 - a) * 230).toInt()
        c.drawCircle(
            dots[j] + spread * sin(j * 3.1f),
            dots[j + 1] + spread * cos(j * 2.6f),
            radius * (1 - a * .64f),
            p,
        )
    }
    p.alpha = 64
    c.drawCircle(dots[end - 2], dots[end - 1], radius * 3.5f, p)
    p.alpha = 255
    c.drawCircle(dots[end - 2], dots[end - 1], radius * 1.33f, p)
}

/**
 * Full-page drawing surface. Keep the two cached plates independent of finger strokes and controls.
 */
class DotSketch(c: Context) : View(c) {
    private val hand = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shape: Path? = null
    private val rows = mutableListOf<BluInk.Stroke>()
    private val notes = mutableListOf<Path>()
    private var photo: SketchLayers? = null
    private val pen = InkPlayback(Palette.NIGHT)
    private val dots = FloatArray(8192)
    private var count = 0
    private val dotPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 1.47f
        }
    private val tint =
        LinearGradient(4f, 4f, 96f, 96f, SketchLayers.spectrum, null, Shader.TileMode.CLAMP)
    private var reveal: SketchReveal? = null
    private var streaming = false
    private var started = 0L
    private var colorAt = 0L
    private var toggleAt = -1L
    private var from = 0f
    private var lastFill = 0f
    private var complete = false
    private var drawing = false
    private var moves = 0
    private var x = 0f
    private var y = 0f
    private val gray = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

    var monochrome = false
        set(value) {
            if (field == value) return
            field = value
            from = lastFill
            toggleAt = SystemClock.uptimeMillis()
            invalidate()
        }

    init {
        contentDescription = "Drawing canvas. Draw with your finger to add strokes."
        isClickable = true
        isFocusable = true
        setBackgroundColor(Color.BLACK)
    }

    private fun discard() {
        reveal = null
        invalidate()
    }

    fun load(path: Path?) {
        shape = path?.let { Path(it) }
        count = path?.let { sampleDots(it, 2.05f, dots) } ?: 0
        pen.load(emptyList())
        streaming = false
        photo = null
        rows.clear()
        notes.clear()
        drawing = false
        discard()
        replay()
    }

    internal fun loadPhoto(layers: SketchLayers) {
        load(null)
        photo = layers
    }

    fun loadInk(strokes: List<BluInk.Stroke>, pending: Boolean = false) {
        load(null)
        streaming = pending
        rows.addAll(strokes.take(128))
        pen.load(rows)
    }

    fun updateInk(strokes: List<BluInk.Stroke>, finished: Boolean) {
        if (!streaming) return
        rows.clear()
        rows.addAll(strokes.take(128))
        pen.update(rows)
        if (finished) {
            streaming = false
            colorAt = SystemClock.uptimeMillis()
        }
        discard()
    }

    fun undo() {
        drawing = false
        when {
            notes.isNotEmpty() -> notes.removeAt(notes.lastIndex)
            streaming -> return
            rows.isNotEmpty() -> {
                rows.removeAt(rows.lastIndex)
                pen.undo()
            }
            else -> {
                shape = null
                count = 0
                photo = null
            }
        }
        complete = true
        discard()
    }

    fun replay() {
        started = SystemClock.uptimeMillis()
        toggleAt = -1L
        colorAt = 0L
        lastFill = 0f
        complete = false
        pen.replay(started)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width < 1 || height < 1) return false
        val nx = (event.x * 100 / width).coerceIn(0f, 100f)
        val ny = (event.y * 100 / height).coerceIn(0f, 100f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (rows.size + notes.size >= 128) return false
                complete = true
                toggleAt = -1L
                moves = 0
                parent?.requestDisallowInterceptTouchEvent(true)
                drawing = true
                notes.add(
                    Path().apply {
                        moveTo(nx, ny)
                        lineTo(nx + .001f, ny)
                    }
                )
            }
            MotionEvent.ACTION_MOVE -> {
                if (!drawing || hypot(x - nx, y - ny) < .13f || moves >= 4096) return true
                moves++
                notes.last().quadTo(x, y, (x + nx) / 2, (y + ny) / 2)
            }
            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (drawing) {
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL)
                        notes.removeAt(notes.lastIndex)
                    else {
                        notes.last().lineTo(nx, ny)
                        performClick()
                    }
                }
                drawing = false
            }
        }
        x = nx
        y = ny
        invalidate()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val animate = ValueAnimator.areAnimatorsEnabled()
        val layers = photo
        if (layers == null && (rows.isNotEmpty() || count > 0)) {
            canvas.save()
            val side = min(width, height) * .98f
            canvas.translate((width - side) / 2, (height - side) / 2)
            canvas.scale(side / 100, side / 100)
            if (rows.isNotEmpty()) {
                pen.monochrome = monochrome
                if (pen.draw(canvas, now, animate && !complete) && isShown)
                    postInvalidateOnAnimation()
            } else {
                val duration = (count * 4L).coerceIn(800L, 5200L)
                val progress =
                    if (complete || !animate) 1f
                    else ((now - started).toFloat() / duration).coerceIn(0f, 1f)
                val end = (count / 2 * progress).toInt() * 2
                dotPaint.color = Color.WHITE
                dotPaint.shader = if (monochrome) null else tint
                canvas.drawPoints(dots, 0, end, dotPaint)
                if (end < count) {
                    sparkles(canvas, dotPaint, dots, end, count, .76f)
                    if (isShown) postInvalidateOnAnimation()
                }
            }
            canvas.restore()
        }
        if (layers != null) {
            if (reveal == null) reveal = SketchReveal(layers)
            val age = (now - started).coerceAtLeast(0L)
            val duration =
                if (streaming) 6200f else (1150f + layers.complexity * 74f).coerceAtMost(7200f)
            val outline = if (!animate || complete) 1f else min(1f, age / duration)
            val seconds = age / 1000f
            val delay = max(duration * .976f, (colorAt - started).toFloat() + 80f)
            val wash =
                if (streaming) 0f
                else if (!animate || complete) 1f
                else ((age - delay) / (duration * .55f + 385f)).coerceIn(0f, 1f)
            val toggle = if (toggleAt < 0 || !animate) 1f else Arrival.ease((now - toggleAt) / 990f)
            val fill =
                when {
                    !animate -> if (monochrome) 0f else 1f
                    toggleAt < 0 -> if (monochrome) 0f else wash
                    monochrome -> from * (1f - toggle)
                    else -> from + (wash - from) * toggle
                }
            lastFill = fill
            canvas.save()
            place(canvas, width.toFloat(), height.toFloat(), layers)
            reveal!!.draw(
                canvas,
                outline,
                fill,
                seconds,
                if (monochrome) gray else null,
                painting = animate && !complete && toggleAt < 0,
            )
            canvas.restore()
            if (
                isShown &&
                    animate &&
                    (streaming || outline < 1f || !monochrome && wash < 1f || toggle < 1f)
            )
                postInvalidateOnAnimation()
        }
        drawNotes(canvas, notes, width.toFloat(), height.toFloat(), hand, monochrome)
    }

    fun export(): (() -> Boolean)? = snapshot()?.let { exportPage(context, 1536, 1536, it) }

    // Freeze geometry now. Only the final art is written, regardless of playback time.
    internal fun snapshot(): ((Canvas) -> Unit)? {
        if (shape == null && rows.isEmpty() && notes.isEmpty() && photo == null) return null
        val path = shape?.let { Path(it) }
        val copy = rows.map { BluInk.Stroke(Path(it.path), it.color, it.width) }
        val strokes = notes.map { Path(it) }
        val image = photo
        val mono = monochrome
        val ratio = if (width > 0 && height > 0) width.toFloat() / height else 1f
        return { canvas ->
            canvas.drawColor(Color.BLACK)
            val w = if (strokes.isEmpty()) 1536f else min(1536f, 1536f * ratio)
            val h = if (strokes.isEmpty()) 1536f else min(1536f, 1536f / ratio)
            canvas.save()
            canvas.translate((1536f - w) / 2f, (1536f - h) / 2f)
            if (image == null && (path != null || copy.isNotEmpty())) {
                canvas.save()
                val side = min(w, h) * .98f
                canvas.translate((w - side) / 2, (h - side) / 2)
                canvas.scale(side / 100, side / 100)
                if (copy.isNotEmpty())
                    InkPlayback(Palette.NIGHT).apply {
                        monochrome = mono
                        load(copy)
                        draw(canvas, 0, false)
                    }
                else if (path != null) {
                    val data = FloatArray(8192)
                    val length = sampleDots(path, 2.05f, data)
                    val pen =
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = Color.WHITE
                            strokeCap = Paint.Cap.ROUND
                            strokeWidth = 1.47f
                            if (!mono)
                                shader =
                                    LinearGradient(
                                        4f,
                                        4f,
                                        96f,
                                        96f,
                                        SketchLayers.spectrum,
                                        null,
                                        Shader.TileMode.CLAMP,
                                    )
                        }
                    canvas.drawPoints(data, 0, length, pen)
                }
                canvas.restore()
            }
            val layers = image
            if (layers != null) {
                canvas.save()
                place(canvas, w, h, layers)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                if (mono)
                    paint.colorFilter =
                        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                canvas.drawBitmap(if (mono) layers.ink else layers.color, 0f, 0f, paint)
                canvas.restore()
            }
            drawNotes(canvas, strokes, w, h, Paint(Paint.ANTI_ALIAS_FLAG), mono)
            canvas.restore()
        }
    }

    companion object {
        private fun place(canvas: Canvas, w: Float, h: Float, layers: SketchLayers) {
            val scale = min(w / layers.width, h / layers.height) * .98f
            canvas.translate((w - layers.width * scale) / 2, (h - layers.height * scale) / 2)
            canvas.scale(scale, scale)
        }

        private fun drawNotes(
            canvas: Canvas,
            notes: List<Path>,
            w: Float,
            h: Float,
            p: Paint,
            mono: Boolean,
        ) {
            if (notes.isEmpty()) return
            canvas.save()
            canvas.scale(w / 100, h / 100)
            p.color = if (mono) Color.WHITE else Palette.NIGHT.accent
            p.style = Paint.Style.STROKE
            p.strokeWidth = .93f * min(w, h) / sqrt(w * h)
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            for (line in notes) canvas.drawPath(line, p)
            canvas.restore()
        }
    }
}

/** Freeze the drawing before encoding. A failed write never leaves an empty Gallery entry. */
internal fun exportPage(
    context: Context,
    width: Int,
    height: Int,
    draw: (Canvas) -> Unit,
): () -> Boolean {
    val resolver = context.contentResolver
    return {
        val details =
            ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "Blu-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Freefall")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        runCatching {
                val uri =
                    requireNotNull(
                        resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details)
                    )
                try {
                    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    try {
                        draw(Canvas(image))
                        check(
                            resolver.openOutputStream(uri)?.use {
                                image.compress(Bitmap.CompressFormat.PNG, 100, it)
                            } == true
                        )
                    } finally {
                        image.recycle()
                    }
                    details.clear()
                    details.put(MediaStore.Images.Media.IS_PENDING, 0)
                    check(resolver.update(uri, details, null, null) == 1)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            }
            .isSuccess
    }
}
