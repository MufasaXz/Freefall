package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.*
import kotlin.math.*

/** Coordinates are normalised to the photo, independent of the letterbox and display size. */
internal class CircleSelection(context: Context) : View(context) {
    private val pen =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
        }
    private val area = RectF()
    private val rect = RectF(.12f, .12f, .88f, .88f)
    private val mark = RectF()
    private val path = Path()
    private val points = Path()
    private val bounds = RectF()
    private var marking = false
    private var at = 0L
    private val d = resources.displayMetrics.density
    var photo: Bitmap? = null
        set(value) {
            field = value
            rect.set(.08f, .08f, .92f, .92f)
            fit()
            invalidate()
        }

    var busy = false
        set(value) {
            field = value
            invalidate()
        }

    var changed: () -> Unit = {}

    init {
        contentDescription = "Circle an item or tap it to select"
        isClickable = true
        isFocusable = true
    }

    private fun fit() {
        val source = photo ?: return
        val scale = min(width.toFloat() / source.width, height.toFloat() / source.height)
        val w = scale * source.width / 2
        val h = scale * source.height / 2
        area.set(width * .5f - w, height * .5f - h, width * .5f + w, height * .5f + h)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = fit()

    override fun onDraw(c: Canvas) {
        val src = photo ?: return
        if (area.isEmpty) return
        pen.style = Paint.Style.FILL
        pen.color = Color.WHITE
        c.drawBitmap(src, null, area, pen)
        c.save()
        c.clipRect(area)
        mark.set(
            area.left + rect.left * area.width(),
            area.top + rect.top * area.height(),
            area.left + rect.right * area.width(),
            area.top + rect.bottom * area.height(),
        )
        if (marking) {
            pen.style = Paint.Style.STROKE
            pen.color = 0xffd9c4ff.toInt()
            pen.strokeWidth = d * 3.6f
            c.drawPath(points, pen)
        } else {
            val now = SystemClock.uptimeMillis()
            val animate = ValueAnimator.areAnimatorsEnabled() && isShown
            val age = if (animate) ((now - at) / 365f).coerceIn(0f, 1f) else 1f
            path.rewind()
            path.addOval(mark, Path.Direction.CW)
            c.save()
            c.clipOutPath(path)
            c.drawColor(0x89100926.toInt())
            c.restore()
            pen.style = Paint.Style.STROKE
            pen.strokeWidth = d * (4.5f + 3 * (1 - age))
            pen.color = 0x8e8d54ff.toInt()
            c.drawOval(mark, pen)
            pen.strokeWidth = d * 2.5f
            pen.color = 0xfff2eaff.toInt()
            c.drawArc(mark, -90f, 360 * Arrival.ease(age), false, pen)
            if (busy) {
                c.save()
                c.clipPath(path)
                val y = mark.top + mark.height() * (if (animate) (now % 1550L) / 1550f else .5f)
                pen.color = 0xffbc94ff.toInt()
                c.drawLine(mark.left, y, mark.right, y, pen)
                pen.strokeWidth = 13 * d
                pen.alpha = 70
                c.drawLine(mark.left, y, mark.right, y, pen)
                c.restore()
            }
            if (animate && (busy || age < 1)) postInvalidateOnAnimation()
        }
        c.restore()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (photo == null || area.isEmpty || busy) return false
        val x = e.x.coerceIn(area.left, area.right)
        val y = e.y.coerceIn(area.top, area.bottom)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!area.contains(e.x, e.y)) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                marking = true
                bounds.set(x, y, x, y)
                points.rewind()
                points.moveTo(x, y)
            }
            MotionEvent.ACTION_MOVE -> {
                bounds.union(x, y)
                points.lineTo(x, y)
            }
            MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                marking = false
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    bounds.union(x, y)
                    val side = min(area.width(), area.height()) * .25f
                    if (bounds.width() < 24 * d || bounds.height() < 24 * d)
                        bounds.set(x - side, y - side, x + side, y + side)
                    if (bounds.intersect(area)) {
                        rect.set(
                            (bounds.left - area.left) / area.width(),
                            (bounds.top - area.top) / area.height(),
                            (bounds.right - area.left) / area.width(),
                            (bounds.bottom - area.top) / area.height(),
                        )
                        at = SystemClock.uptimeMillis()
                        changed()
                        performClick()
                    }
                }
            }
        }
        invalidate()
        return true
    }

    fun locate(box: List<Int>) {
        val x = rect.left
        val y = rect.top
        val dx = rect.width() / 1000
        val dy = rect.height() / 1000
        rect.set(x + box[1] * dx, y + box[0] * dy, x + box[3] * dx, y + box[2] * dy)
        at = SystemClock.uptimeMillis()
        invalidate()
    }

    /**
     * Only an explicit comparison of an attachment uses the whole photo. Circle selections are
     * masked.
     */
    fun crop(fullPhoto: Boolean = false): Bitmap? {
        val src = photo ?: return null
        if (fullPhoto) rect.set(0f, 0f, 1f, 1f)
        val w = rect.width() * src.width
        val h = rect.height() * src.height
        if (w < 4 || h < 4) return null
        val scale = min(1f, 960 / max(w, h))
        val result =
            Bitmap.createBitmap(
                (w * scale).roundToInt().coerceAtLeast(1),
                (h * scale).roundToInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
        val canvas = Canvas(result)
        canvas.drawColor(Color.WHITE)
        if (!fullPhoto)
            canvas.clipPath(
                Path().apply {
                    addOval(
                        0f,
                        0f,
                        result.width.toFloat(),
                        result.height.toFloat(),
                        Path.Direction.CW,
                    )
                }
            )
        canvas.scale(scale, scale)
        canvas.drawBitmap(
            src,
            -rect.left * src.width,
            -rect.top * src.height,
            Paint(Paint.FILTER_BITMAP_FLAG),
        )
        return result
    }
}
