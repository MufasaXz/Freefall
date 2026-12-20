package dev.mufasaxz.skydive

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.*
import android.widget.*
import kotlin.math.*

enum class Tool(val title: String) {
    PEN("Pen"),
    ARROW("Arrow"),
    OVAL("Circle"),
    RECT("Box"),
    LIGHT("Spotlight"),
}

fun shapeCommand(text: String): Pair<Tool, String>? {
    val value = text.trim().lowercase().removePrefix("draw ").removePrefix("an ").removePrefix("a ")
    for ((prefix, tool) in
        listOf(
            "circle around" to Tool.OVAL,
            "circle" to Tool.OVAL,
            "ring" to Tool.OVAL,
            "box around" to Tool.RECT,
            "box" to Tool.RECT,
            "rectangle around" to Tool.RECT,
            "arrow pointing to" to Tool.ARROW,
            "arrow to" to Tool.ARROW,
            "point to" to Tool.ARROW,
            "spotlight" to Tool.LIGHT,
            "focus on" to Tool.LIGHT,
        )) {
        if (value.startsWith("$prefix ")) {
            val target = value.drop(prefix.length).trim().removePrefix("the ")
            if (target.isNotEmpty()) return tool to target
        }
    }
    return null
}

private val palette =
    intArrayOf(
        0xff68edf5.toInt(),
        0xffc2a5ff.toInt(),
        0xffff839f.toInt(),
        0xffffd275.toInt(),
        0xff91f3b8.toInt(),
        Color.WHITE,
    )

private fun arrow(path: Path, x: Float, y: Float, endX: Float, endY: Float, head: Float) {
    val a = atan2(endY - y, endX - x)
    path.moveTo(x, y)
    path.lineTo(endX, endY)
    for (i in listOf(-1, 1)) {
        path.moveTo(endX, endY)
        path.lineTo(endX - head * cos(a + i * .54f), endY - head * sin(a + i * .54f))
    }
}

private class ToolIcon(c: Context, val glyph: String) : View(c) {
    private val p =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    var tone = palette.first()
        set(value) {
            field = value
            invalidate()
        }

    init {
        isFocusable = true
        contentDescription = glyph
    }

    override fun onDraw(c: Canvas) {
        c.translate(width / 2f, height / 2f)
        val scale = min(width, height) / 44f
        c.scale(scale, scale)
        if (isSelected) {
            p.style = Paint.Style.FILL
            p.color = tone
            c.drawRoundRect(-19f, -19f, 19f, 19f, 13f, 13f, p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = if (isSelected) Color.rgb(10, 14, 25) else Color.WHITE
        val path = Path()
        when (glyph) {
            "Arrow" -> arrow(path, -8f, 8f, 8f, -8f, 10f)
            "Circle" -> c.drawCircle(0f, 0f, 9f, p)
            "Box" -> c.drawRoundRect(-9f, -8f, 9f, 8f, 3f, 3f, p)
            "Pen" -> {
                path.moveTo(-9f, 9f)
                path.lineTo(-8f, 4f)
                path.lineTo(5f, -9f)
                path.lineTo(9f, -5f)
                path.lineTo(-4f, 8f)
                path.close()
                path.moveTo(2f, -6f)
                path.lineTo(6f, -2f)
            }
            "Spotlight" -> {
                c.drawCircle(0f, 0f, 6f, p)
                repeat(4) {
                    c.drawLine(9f, 0f, 11f, 0f, p)
                    c.rotate(90f)
                }
            }
            "Change color" -> {
                c.drawCircle(0f, 0f, 10f, p)
                p.color = tone
                p.style = Paint.Style.FILL
                c.drawCircle(0f, 0f, 7f, p)
            }
            "Undo" -> {
                path.moveTo(-9f, -3f)
                path.lineTo(3f, -3f)
                path.cubicTo(11f, -3f, 11f, 9f, 3f, 9f)
                path.lineTo(-3f, 9f)
                path.moveTo(-4f, -8f)
                path.lineTo(-9f, -3f)
                path.lineTo(-4f, 2f)
            }
            "Move toolbar" -> {
                c.drawLine(0f, -9f, 0f, 9f, p)
                for (i in listOf(-1, 1)) {
                    path.moveTo(-5f, i * 4f)
                    path.lineTo(0f, i * 9f)
                    path.lineTo(5f, i * 4f)
                }
            }
            "Close" -> {
                c.drawLine(-7f, -7f, 7f, 7f, p)
                c.drawLine(7f, -7f, -7f, 7f, p)
            }
        }
        c.drawPath(path, p)
    }
}

internal class Studio(
    c: Context,
    private val practice: Boolean = false,
    private val close: () -> Unit,
) : FrameLayout(c) {
    private class Mark(val tool: Tool, val shade: Int, val x: Float, val y: Float) {
        val path = Path().apply { moveTo(x, y) }
        var lastX = x
        var lastY = y
        var ended = 0L

        fun next(px: Float, py: Float, scale: Float) {
            if (tool == Tool.PEN) path.quadTo(lastX, lastY, (lastX + px) / 2, (lastY + py) / 2)
            else {
                path.rewind()
                val rect = RectF(min(x, px), min(y, py), max(x, px), max(y, py))
                when (tool) {
                    Tool.OVAL -> path.addOval(rect, Path.Direction.CW)
                    Tool.RECT,
                    Tool.LIGHT -> path.addRoundRect(rect, 12 * scale, 12 * scale, Path.Direction.CW)
                    Tool.ARROW ->
                        arrow(path, x, y, px, py, min(hypot(px - x, py - y) * .45f, 21 * scale))
                    else -> Unit
                }
            }
            lastX = px
            lastY = py
        }
    }

    private val marks = mutableListOf<Mark>()
    private val scale = resources.displayMetrics.density
    private var tool = Tool.PEN
    private var colorIndex = 0
    private val icons = mutableListOf<ToolIcon>()
    private val bar = LinearLayout(c)
    private val hint = TextView(c)
    private val ink =
        object : View(c) {
            val pen =
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
            var current: Mark? = null
            var samples = 0

            init {
                contentDescription = "Sketch area"
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                val x = event.x
                val y = event.y
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        current = Mark(tool, palette[colorIndex], x, y)
                        samples = 0
                        hint.animate().alpha(0f).setDuration(160).start()
                    }
                    MotionEvent.ACTION_MOVE -> if (samples++ < 3000) current?.next(x, y, scale)
                    MotionEvent.ACTION_UP -> {
                        current?.let {
                            it.next(x, y, scale)
                            if (it.tool == Tool.PEN) it.path.lineTo(x + .1f, y + .1f)
                            it.ended = SystemClock.uptimeMillis()
                            if (marks.size >= 64) marks.removeAt(0)
                            marks.add(it)
                        }
                        current = null
                        performClick()
                    }
                    MotionEvent.ACTION_CANCEL -> current = null
                }
                invalidate()
                return true
            }

            override fun performClick(): Boolean {
                super.performClick()
                return true
            }

            override fun onDraw(canvas: Canvas) {
                val list = marks + listOfNotNull(current)
                val spotlight = list.lastOrNull { it.tool == Tool.LIGHT }
                if (spotlight != null) {
                    canvas.save()
                    canvas.clipOutPath(spotlight.path)
                    canvas.drawColor(0xa4070712.toInt())
                    canvas.restore()
                }
                val now = SystemClock.uptimeMillis()
                for (mark in list) {
                    if (mark.tool == Tool.LIGHT && mark != spotlight) continue
                    val age = now - mark.ended
                    val pulse = if (age in 0..400) (400 - age) / 400f else 0f
                    if (pulse > 0) postInvalidateOnAnimation()
                    pen.style = Paint.Style.STROKE
                    pen.color = Color.BLACK
                    pen.alpha = 90
                    pen.strokeWidth = 6.8f * scale
                    canvas.drawPath(mark.path, pen)
                    pen.color = mark.shade
                    pen.alpha = 52
                    pen.strokeWidth = scale * (8f + 14f * pulse)
                    canvas.drawPath(mark.path, pen)
                    pen.alpha = 255
                    pen.strokeWidth = scale * (3.1f + pulse * 1.2f)
                    canvas.drawPath(mark.path, pen)
                }
            }
        }

    private fun dock(top: Boolean): LayoutParams =
        LayoutParams(
                -1,
                context.dp(62),
                Gravity.CENTER_HORIZONTAL or if (top) Gravity.TOP else Gravity.BOTTOM,
            )
            .apply {
                setMargins(context.dp(8), context.dp(18), context.dp(8), context.dp(18))
                if (resources.displayMetrics.widthPixels > context.dp(550)) width = context.dp(510)
            }

    private var atTop = false

    init {
        if (practice)
            background =
                GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(0xff17152f.toInt(), 0xff132342.toInt(), 0xff090c18.toInt()),
                )
        if (practice) {
            val sample =
                TextView(c).apply {
                    text = "Sketch studio\n\nTry circling this star\n\n✦"
                    textSize = 23f
                    setTextColor(0xffdfddff.toInt())
                    gravity = Gravity.CENTER
                    setPadding(0, 0, 0, context.dp(80))
                }
            addView(sample, LayoutParams(-1, -1))
        }
        addView(ink, LayoutParams(-1, -1))
        hint.apply {
            text = "Draw here  ·  Hold Undo to clear"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background =
                GradientDrawable().apply {
                    setColor(0xe6191c2c.toInt())
                    cornerRadius = context.dp(22).toFloat()
                }
            setPadding(context.dp(17), context.dp(8), context.dp(17), context.dp(8))
        }
        addView(
            hint,
            LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                topMargin = context.dp(36)
            },
        )
        bar.apply {
            background =
                GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(0xfa28283e.toInt(), 0xfa0f1021.toInt()),
                    )
                    .apply {
                        cornerRadius = context.dp(26).toFloat()
                        setStroke(context.dp(1), 0x664f577c)
                    }
            elevation = context.dp(8).toFloat()
            setPadding(context.dp(5), context.dp(4), context.dp(5), context.dp(4))
        }
        fun icon(name: String, click: () -> Unit): View {
            val v = ToolIcon(c, name)
            icons.add(v)
            v.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                click()
                it.animate()
                    .scaleX(1.13f)
                    .scaleY(1.13f)
                    .setDuration(90)
                    .withEndAction {
                        it.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
                    }
                    .start()
            }
            bar.addView(v, LinearLayout.LayoutParams(0, -1, 1f))
            return v
        }
        Tool.entries.forEach { t -> icon(t.title) { choose(t) } }
        icon("Change color") {
            colorIndex = (colorIndex + 1) % palette.size
            choose(tool)
        }
        icon("Undo") { undo() }
            .setOnLongClickListener {
                marks.clear()
                ink.invalidate()
                true
            }
        icon("Move toolbar") {
            atTop = !atTop
            bar.layoutParams = dock(atTop)
            hint.alpha = 0f
        }
        icon("Close") { close() }
        choose(tool)
        addView(bar, dock(false))
        bar.translationY = context.dp(80).toFloat()
        bar.animate()
            .translationY(0f)
            .setDuration(350)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    fun choose(t: Tool) {
        tool = t
        icons.forEach {
            it.tone = palette[colorIndex]
            it.isSelected = it.glyph == tool.title
            it.invalidate()
        }
    }

    fun undo() {
        marks.removeLastOrNull()
        ink.invalidate()
    }

    fun voice(s: String): Boolean {
        when (s) {
            "undo" -> undo()
            "change color" -> {
                colorIndex = (colorIndex + 1) % palette.size
                choose(tool)
            }
            "clear drawing" -> {
                marks.clear()
                ink.invalidate()
            }
            "close drawing",
            "close studio",
            "clear" -> close()
            else -> {
                val t =
                    Tool.entries.firstOrNull { it.title.equals(s.removeSuffix(" tool"), true) }
                        ?: return false
                choose(t)
            }
        }
        return true
    }
}
