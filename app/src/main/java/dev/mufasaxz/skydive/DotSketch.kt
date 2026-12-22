package dev.mufasaxz.skydive

import android.animation.ValueAnimator
import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.provider.MediaStore
import android.view.MotionEvent
import android.view.View
import dev.freedive.BluInk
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

class DotSketch(c: Context) : View(c) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val paths = mutableListOf<Path>()
    private val palette = c.palette()
    private var pen: InkPlayback? = null
    private var moves = 0
    private val dots = FloatArray(8192)
    private val grid =
        FloatArray(21 * 21 * 2) { i -> (if (i % 2 == 0) i / 2 % 21 else i / 42) * 5f }
    private var size = 0
    private var started = 0L
    private var drawing = false
    private var x = 0f
    private var y = 0f
    private var dirty = true
    private val colors =
        if (palette.dark) intArrayOf(0xffe6d2ff.toInt(), 0xffa79bff.toInt(), 0xffebaaff.toInt())
        else intArrayOf(0xff4c3679.toInt(), 0xff7451c3.toInt(), 0xff863686.toInt())
    private val tint = LinearGradient(4f, 4f, 96f, 96f, colors, null, Shader.TileMode.CLAMP)
    private val paper = palette.base
    private val plain =
        LinearGradient(0f, 0f, 1f, 1f, palette.fg, palette.fg, Shader.TileMode.CLAMP)
    var monochrome = false
        set(value) {
            field = value
            pen?.monochrome = value
            invalidate()
        }

    init {
        contentDescription = "Draw with your finger to add dots"
        isClickable = true
        isFocusable = true
    }

    fun load(path: Path?) {
        contentDescription = "Draw with your finger to add dots"
        pen = null
        drawing = false
        paths.clear()
        size = 0
        if (path != null) paths.add(Path(path))
        dirty = true
        replay()
    }

    fun loadInk(strokes: List<BluInk.Stroke>) {
        load(null)
        contentDescription = "Draw with your finger to add strokes"
        pen =
            InkPlayback(palette).apply {
                monochrome = this@DotSketch.monochrome
                load(strokes)
            }
    }

    fun appendInk(strokes: List<BluInk.Stroke>) {
        val current = pen ?: return loadInk(strokes)
        current.append(strokes)
        invalidate()
    }

    fun updateInk(strokes: List<BluInk.Stroke>) {
        val current = pen ?: return loadInk(strokes)
        current.update(strokes)
        invalidate()
    }

    fun undo() {
        drawing = false
        if (paths.isNotEmpty()) paths.removeAt(paths.lastIndex) else pen?.undo()
        dirty = true
        invalidate()
    }

    fun replay() {
        started = SystemClock.uptimeMillis()
        pen?.replay(started)
        invalidate()
    }

    private val scale
        get() = min(width, height) / 116f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (scale <= 0f) return false
        val nx = (50f + (event.x - width / 2f) / scale).coerceIn(0f, 100f)
        val ny = (50f + (event.y - height / 2f) / scale).coerceIn(0f, 100f)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if ((pen?.count ?: paths.size) >= 128 || size >= dots.size) return false
                pen?.finish()
                moves = 0
                parent?.requestDisallowInterceptTouchEvent(true)
                started = 0L
                drawing = true
                paths.add(
                    Path().apply {
                        moveTo(nx, ny)
                        lineTo(nx + .001f, ny)
                    }
                )
            }
            MotionEvent.ACTION_MOVE -> {
                if (!drawing || hypot(x - nx, y - ny) < .38f || size >= dots.size || moves >= 4096)
                    return true
                moves++
                paths.last().quadTo(x, y, (x + nx) / 2, (y + ny) / 2)
            }
            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (drawing) {
                    if (event.actionMasked == MotionEvent.ACTION_CANCEL)
                        paths.removeAt(paths.lastIndex)
                    else {
                        paths.last().lineTo(nx, ny)
                        pen?.addPen(paths.removeAt(paths.lastIndex))
                        performClick()
                    }
                }
                drawing = false
            }
        }
        x = nx
        y = ny
        dirty = true
        invalidate()
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun prepare() {
        if (!dirty) return
        if (pen != null) {
            size = 0
            dirty = false
            return
        }
        val path = Path()
        paths.forEach { path.addPath(it) }
        size = sampleDots(path, 2.05f, dots)
        dirty = false
    }

    override fun onDraw(canvas: Canvas) {
        prepare()
        val corner = context.dp(26).toFloat()
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = paper
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), corner, corner, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = resources.displayMetrics.density
        paint.color = 0x6d9382d9
        canvas.drawRoundRect(.8f, .8f, width - .8f, height - .8f, corner, corner, paint)
        paint.style = Paint.Style.FILL
        canvas.save()
        canvas.translate(width / 2f - 50 * scale, height / 2f - 50 * scale)
        canvas.scale(scale, scale)
        paint.shader = null
        paint.color = 0x429d8be7
        paint.strokeWidth = .54f
        canvas.drawPoints(grid, paint)
        pen?.let { playback ->
            if (
                playback.draw(
                    canvas,
                    SystemClock.uptimeMillis(),
                    ValueAnimator.areAnimatorsEnabled(),
                ) && isShown
            )
                postInvalidateOnAnimation()
            if (drawing) {
                paint.color = if (monochrome) palette.fg else palette.accent
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = InkPlayback.PEN_WIDTH
                paint.strokeJoin = Paint.Join.ROUND
                canvas.drawPath(paths.last(), paint)
            }
            canvas.restore()
            return
        }
        val duration = (450 + size * 3).coerceAtMost(4200)
        val f =
            if (started > 0 && ValueAnimator.areAnimatorsEnabled())
                ((SystemClock.uptimeMillis() - started) / duration.toFloat()).coerceIn(0f, 1f)
            else 1f
        val end = (size * (f * (2 - f)) / 2).toInt() * 2
        drawInk(canvas, paint, dots, end, if (monochrome) plain else tint)
        if (f < 1f && isShown) {
            sparkles(canvas, paint, dots, end, size, .76f)
            postInvalidateOnAnimation()
        }
        canvas.restore()
    }

    // Copy geometry on the main thread. Encode on a worker without reading the view or screen.
    fun export(): (() -> Boolean)? = snapshot()?.let { exportPage(context, 1536, 1536, it) }

    internal fun snapshot(): ((Canvas) -> Unit)? {
        prepare()
        val strokes = pen?.snapshot()
        if (strokes.isNullOrEmpty() && size == 0) return null
        val theme = palette
        val mono = monochrome
        val gradientColors = if (mono) intArrayOf(theme.fg, theme.fg) else colors.copyOf()
        val data = dots.copyOf(size)
        return { canvas ->
            canvas.drawColor(theme.base)
            canvas.scale(1536f / 116f, 1536f / 116f)
            canvas.translate(8f, 8f)
            if (strokes != null) {
                InkPlayback(theme).apply {
                    monochrome = mono
                    load(strokes)
                    draw(canvas, 0L, false)
                }
            } else
                drawInk(
                    canvas,
                    Paint(Paint.ANTI_ALIAS_FLAG),
                    data,
                    data.size,
                    LinearGradient(4f, 4f, 96f, 96f, gradientColors, null, Shader.TileMode.CLAMP),
                )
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

private fun drawInk(c: Canvas, p: Paint, data: FloatArray, count: Int, gradient: Shader) {
    p.color = Color.WHITE
    p.shader = gradient
    p.strokeCap = Paint.Cap.ROUND
    p.strokeWidth = 1.41f
    c.drawPoints(data, 0, count, p)
    p.shader = null
}
