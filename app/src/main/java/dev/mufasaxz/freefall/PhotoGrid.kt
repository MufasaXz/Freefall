package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.Size
import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.*

/** Three square photos to a row, each with a tick the person can change. */
internal class PhotoGrid(context: Context) : ViewGroup(context) {
    private val colors: Palette = context.palette()
    private val density = resources.displayMetrics.density
    private val gap = (6 * density).toInt()
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cells = linkedMapOf<Uri, Cell>()

    /** Null while searching, when nothing can be chosen yet. */
    var selected: MutableSet<Uri>? = null
    var changed: () -> Unit = {}

    fun show(uris: List<Uri>) {
        val keep = uris.toSet()
        (cells.keys - keep).forEach { cells.remove(it)?.let(::removeView) }
        for (uri in uris) cells.getOrPut(uri) { Cell(uri).also(::addView) }
        val order = uris.mapNotNull(cells::get)
        cells.clear()
        order.forEach { cells[it.uri] = it }
        order.forEach { it.invalidate() }
        requestLayout()
    }

    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val side = (width - gap * 2) / 3
        val exact = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY)
        cells.values.forEach { it.measure(exact, exact) }
        val rows = (cells.size + 2) / 3
        setMeasuredDimension(width, (rows * (side + gap) - gap).coerceAtLeast(0))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val side = (width - gap * 2) / 3
        cells.values.forEachIndexed { i, cell ->
            val x = (i % 3) * (side + gap)
            val y = (i / 3) * (side + gap)
            cell.layout(x, y, x + side, y + side)
        }
    }

    override fun onDetachedFromWindow() {
        scope.cancel()
        super.onDetachedFromWindow()
    }

    private inner class Cell(val uri: Uri) : androidx.appcompat.widget.AppCompatImageView(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            val fill = colors.card
            scaleType = ScaleType.CENTER_CROP
            background =
                GradientDrawable().apply {
                    cornerRadius = 16 * density
                    setColor(fill)
                }
            clipToOutline = true
            isFocusable = true
            setOnClickListener {
                val chosen = selected ?: return@setOnClickListener
                if (!chosen.remove(uri)) chosen.add(uri)
                describe()
                invalidate()
                changed()
            }
            describe()
            scope.launch {
                val image =
                    withContext(Dispatchers.IO) {
                        runCatching { context.contentResolver.loadThumbnail(uri, Size(360, 360), null) }
                            .getOrNull()
                    }
                if (image != null) {
                    setImageBitmap(image)
                    alpha = 0f
                    animate().alpha(1f).setDuration(220).start()
                }
            }
        }

        private fun describe() {
            contentDescription =
                "Photo ${dateLabel()}" + if (selected?.contains(uri) == true) ", chosen" else ""
        }

        private fun dateLabel() = uri.lastPathSegment.orEmpty()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val chosen = selected ?: return
            val on = uri in chosen
            val x = width - 18 * density
            val y = 18 * density
            if (on) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 5 * density
                p.color = colors.accent
                canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 16 * density, 16 * density, p)
            }
            p.style = Paint.Style.FILL
            p.color = if (on) colors.accent else 0x66000000
            canvas.drawCircle(x, y, 11 * density, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2 * density
            p.strokeCap = Paint.Cap.ROUND
            p.color = if (on && colors.dark) 0xff1b1230.toInt() else Color.WHITE
            if (on) {
                canvas.drawLine(x - 4.5f * density, y, x - 1.2f * density, y + 3.5f * density, p)
                canvas.drawLine(x - 1.2f * density, y + 3.5f * density, x + 5 * density, y - 3.5f * density, p)
            } else canvas.drawCircle(x, y, 10 * density, p)
        }
    }
}
