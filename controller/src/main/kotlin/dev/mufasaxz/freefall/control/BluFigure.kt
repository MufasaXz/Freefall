package dev.mufasaxz.freefall.control

import android.content.Context
import android.graphics.*
import kotlin.math.*

/** Shared native artwork for the large character and the floating control. */
class BluFigure(private val context: Context) {
    val pose = BluPose()

    /** Shows one character whatever is chosen, for the page where the person picks. */
    var core: Boolean? = null
    /** The machine character is drawn instead of Blu. */
    val machine get() = core ?: NeuralCore.chosen
    private val neural by lazy { NeuralCore() }

    private fun part(id: Int) =
        requireNotNull(context.getDrawable(id)).mutate().apply { setBounds(0, 0, 160, 160) }

    private val body = part(R.drawable.blu_body)
    private val eyes = part(R.drawable.blu_eyes)
    private val lids = part(R.drawable.blu_wink)
    private val smile = part(R.drawable.blu_smile)
    private var resolution = 1

    // A rotated Android vector can be rasterized at its untransformed bounds.
    // Size the backing layers when the view changes, never on a breathing frame.
    fun resize(pixels: Float) {
        val next = ceil(pixels / 160f).toInt().coerceIn(1, 6)
        if (resolution == next) return
        resolution = next
        for (part in arrayOf(body, eyes, lids, smile)) part.setBounds(0, 0, 160 * next, 160 * next)
    }

    private fun part(c: Canvas, layer: android.graphics.drawable.Drawable) {
        c.save()
        c.scale(1f / resolution, 1f / resolution)
        layer.draw(c)
        c.restore()
    }

    private val shape = Path()
    private val matrix = Matrix()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lavender =
        RadialGradient(
            0f,
            0f,
            1f,
            intArrayOf(
                0xffedd7ff.toInt(),
                0xffd8b6f6.toInt(),
                0xffb18bdd.toInt(),
                0xff7948aa.toInt(),
            ),
            floatArrayOf(0f, .35f, .78f, 1f),
            Shader.TileMode.CLAMP,
        )
    private val shadow = RadialGradient(0f, 0f, 24f, 0x59310d52, 0x00310d52, Shader.TileMode.CLAMP)
    private val blush = RadialGradient(0f, 0f, 12f, 0x68ff88bc, 0x00ff8ac4, Shader.TileMode.CLAMP)

    /** [held] draws over the body and under the hands, in the caller's coordinates. */
    fun draw(
        canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float = 1f,
        held: ((Canvas) -> Unit)? = null
    ) {
        if (size <= 0f || alpha <= 0f) return
        if (machine) {
            val layer = canvas.save()
            if (alpha < 1f) canvas.saveLayerAlpha(x - size, y - size, x + size, y + size, (alpha * 255).roundToInt())
            canvas.translate(x + pose.lean * size / 160, y - pose.lift * size / 160)
            canvas.rotate(pose.roll)
            canvas.scale(1 - pose.stretch * .65f, 1 + pose.stretch)
            neural.draw(canvas, 0f, 0f, size * .45f * (1 + pose.core.loom), pose.effort, pose.voice, pose.gazeX * .05f, pose.core)
            canvas.restoreToCount(layer)
            held?.invoke(canvas)
            return
        }
        val saved = canvas.save()
        place(canvas, x, y, size)
        if (alpha < 1f) canvas.saveLayerAlpha(-40f, -16f, 200f, 176f, (alpha * 255).roundToInt())
        part(canvas, body)
        canvas.save()
        canvas.translate(pose.gazeX, pose.gazeY)
        canvas.scale(1f - abs(pose.gazeX) * .004f, 1f, 80f, 61f)
        spot(canvas, blush, 46f, 77f, 12f)
        spot(canvas, blush, 114f, 77f, 12f)
        if (pose.openLeft == pose.openRight) drawEyes(canvas, pose.openLeft)
        else {
            canvas.save()
            canvas.clipRect(0f, 0f, 80f, 160f)
            drawEyes(canvas, pose.openLeft)
            canvas.restore()
            canvas.save()
            canvas.clipRect(80f, 0f, 160f, 160f)
            drawEyes(canvas, pose.openRight)
            canvas.restore()
        }
        if (pose.pout > 0.02f) {
            if (pose.pout < .45f) part(canvas, smile)
            paint.color = 0xff352047.toInt()
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = 2.8f
            val h = pose.pout
            paint.alpha = (h * 246).toInt()
            canvas.drawLine(47f, 46f - h * 4, 64f, 48f + h * 3, paint)
            canvas.drawLine(96f, 48f + h * 3, 113f, 46f - h * 4, paint)
            if (h >= .45f) {
                shape.rewind()
                shape.moveTo(74f, 70f)
                shape.quadTo(80f, 70f - 7 * h, 86f, 70f)
                paint.strokeWidth = 2.2f
                canvas.drawPath(shape, paint)
            }
            paint.style = Paint.Style.FILL
            paint.alpha = 255
        } else part(canvas, smile)
        if (pose.grin > .02f) {
            val height = 4 + 10 * pose.grin
            shape.rewind()
            shape.moveTo(73f, 66f)
            shape.quadTo(80f, 69.5f, 87f, 66f)
            shape.cubicTo(86f, 66 + height, 74f, 66 + height, 73f, 66f)
            paint.color = 0xff2c103f.toInt()
            canvas.drawPath(shape, paint)
            canvas.save()
            canvas.clipPath(shape)
            paint.color = 0xffff9cc5.toInt()
            canvas.drawOval(75f, 69 + .3f * height, 85f, 85f, paint)
            canvas.restore()
        }
        canvas.restore()
        if (held != null) {
            canvas.restoreToCount(saved)
            held(canvas)
            canvas.save()
            place(canvas, x, y, size)
        }
        hand(canvas, pose.leftX, pose.leftY, 20f, 29f)
        hand(canvas, pose.rightX, pose.rightY, 140f, 131f)
        canvas.restoreToCount(saved)
    }

    private fun place(canvas: Canvas, x: Float, y: Float, size: Float) {
        canvas.translate(x, y)
        canvas.scale(size / 160, size / 160)
        canvas.translate(pose.lean, -pose.lift)
        canvas.rotate(pose.roll)
        canvas.scale(1 - pose.stretch * .65f, 1 + pose.stretch)
        canvas.translate(-80f, -80f)
    }

    private fun drawEyes(c: Canvas, amount: Float) {
        if (amount < .24f) return part(c, lids)
        c.save()
        c.scale(1f, amount, 80f, 61f)
        part(c, eyes)
        c.restore()
    }

    private fun spot(c: Canvas, color: Shader, x: Float, y: Float, radius: Float) {
        c.save()
        c.translate(x, y)
        paint.shader = color
        c.drawCircle(0f, 0f, radius, paint)
        paint.shader = null
        c.restore()
    }

    // The shoulder follows only part of the hand's travel. Keep highlights fixed to the
    // light source as the tapered arm turns, and shorten the arm when it faces the viewer.
    private fun hand(c: Canvas, x: Float, y: Float, rest: Float, shoulder: Float) {
        val dx = shoulder + (x - rest) * .29f - x
        val dy = 100 + (y - 118) * .38f - y
        val length = hypot(dx, dy).coerceAtLeast(1f)
        val midX = x + dx * .5f
        val midY = y + dy * .5f
        spot(c, shadow, midX + 1.5f, midY + 8f, 24f)
        shape.rewind()
        // Two half-ellipses share a tangent at the widest point. The palm keeps
        // one continuous rounded silhouette as the arm stretches or turns.
        val reach = (length * .82f).coerceAtLeast(4.4f)
        val widest = -(reach - 4.4f) * .26f
        val radiusX = 13.8f
        val top = -reach - 9.4f
        val tip = 13.8f
        val k = .5522848f
        val upper = widest - k * (widest - top)
        val lower = widest + k * (tip - widest)
        shape.moveTo(0f, top)
        shape.cubicTo(k * radiusX, top, radiusX, upper, radiusX, widest)
        shape.cubicTo(radiusX, lower, k * radiusX, tip, 0f, tip)
        shape.cubicTo(-k * radiusX, tip, -radiusX, lower, -radiusX, widest)
        shape.cubicTo(-radiusX, upper, -k * radiusX, top, 0f, top)
        shape.close()
        matrix.setRotate(atan2(dx, -dy) * 180f / PI.toFloat())
        matrix.postTranslate(x, y)
        shape.transform(matrix)
        val radius = 22 + reach * .6f
        matrix.setScale(radius, radius)
        matrix.postTranslate(x - 4f + dx * .23f, y - 6f + dy * .23f)
        lavender.setLocalMatrix(matrix)
        paint.shader = lavender
        c.drawPath(shape, paint)
        paint.shader = null
    }
}
