package dev.mufasaxz.freefall

import android.graphics.*

/** Blu's mitten holding a tool, for anything Blu writes or draws. */
internal class BluHand {
    enum class Tool {
        CHALK,
        PENCIL,
        BRUSH,
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val skin =
        RadialGradient(
            -4f,
            -7f,
            22f,
            if (dev.mufasaxz.freefall.control.NeuralCore.chosen) intArrayOf(0xffffc0a4.toInt(), 0xffd8331f.toInt(), 0xff5c0d0c.toInt())
            else intArrayOf(0xfff3e6ff.toInt(), 0xffcbb0f1.toInt(), 0xff9b78d3.toInt()),
            floatArrayOf(0f, .55f, 1f),
            Shader.TileMode.CLAMP,
        )

    /** The tip of the tool touches ([x], [y]). [unit] is one density-independent pixel. */
    fun draw(c: Canvas, x: Float, y: Float, unit: Float, tool: Tool, color: Int, lift: Float = 0f) {
        c.save()
        c.translate(x, y - lift * 9 * unit)
        c.scale(unit, unit)
        c.save()
        c.rotate(38f)
        p.shader = null
        p.style = Paint.Style.FILL
        when (tool) {
            Tool.CHALK -> {
                p.color = color
                c.drawRoundRect(0f, -3.6f, 27f, 3.6f, 3f, 3f, p)
                p.color = 0x33000000
                c.drawRoundRect(0f, .8f, 27f, 3.6f, 2f, 2f, p)
            }
            Tool.PENCIL -> {
                p.color = 0xfff3d9b1.toInt()
                c.drawPath(point, p)
                p.color = 0xff2a2036.toInt()
                c.drawCircle(1.6f, 0f, 1.6f, p)
                p.color = 0xffffc45e.toInt()
                c.drawRect(11f, -4f, 36f, 4f, p)
                p.color = 0xffe59f35.toInt()
                c.drawRect(11f, 1.2f, 36f, 4f, p)
            }
            Tool.BRUSH -> {
                p.color = color
                c.drawOval(-1f, -4.4f, 14f, 4.4f, p)
                p.color = 0xffd8dce8.toInt()
                c.drawRect(11f, -3.4f, 18f, 3.4f, p)
                p.color = 0xff51357f.toInt()
                c.drawRoundRect(17f, -2.8f, 40f, 2.8f, 2.5f, 2.5f, p)
            }
        }
        c.restore()
        c.translate(24f, 22f)
        c.rotate(-24f)
        p.color = Color.BLACK
        p.shader = skin
        c.drawOval(-16f, -12f, 17f, 13f, p)
        p.shader = null
        p.color = 0x55ffffff
        c.drawOval(-9f, -9f, 1f, -4f, p)
        c.restore()
    }

    private companion object {
        val point =
            Path().apply {
                moveTo(0f, 0f)
                lineTo(11f, -4f)
                lineTo(11f, 4f)
                close()
            }
    }
}
