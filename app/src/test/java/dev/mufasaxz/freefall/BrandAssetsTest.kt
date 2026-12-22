package dev.mufasaxz.freefall

import android.content.Context
import android.graphics.*
import dev.mufasaxz.freefall.control.BluFigure
import dev.mufasaxz.freefall.control.BluPose
import java.io.File
import kotlin.math.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Render the GitHub artwork using the same face, pose and type as the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrandAssetsTest {
    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val font by lazy { context.resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans) }

    private fun Canvas.type(
        text: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        weight: Int = 610,
        width: Float = 1740f,
    ) {
        paint.apply {
            shader = null
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(font, weight, false)
            textSize = size
            letterSpacing = if (size > 100f) -.036f else -.024f
            this.color = color
        }
        check(paint.measureText(text) < width)
        drawText(text, x, y - (paint.ascent() + paint.descent()) * .5f, paint)
    }

    private fun Canvas.blu(x: Float, y: Float, size: Float) {
        val figure = BluFigure(context)
        figure.resize(size)
        figure.pose.play(BluPose.Move.WAVE, 1.064f)
        figure.draw(this, x, y, size)
    }

    private fun Canvas.glint(x: Float, y: Float, size: Float, color: Int) {
        save()
        translate(x, y)
        scale(size * .82f, size)
        paint.color = color
        drawPath(
            Path().apply {
                moveTo(0f, -1f)
                repeat(4) {
                    val a = it * PI / 2
                    fun rotatePoint(x: Double, y: Double) =
                        PointF(
                            (cos(a) * x - sin(a) * y).toFloat(),
                            (sin(a) * x + cos(a) * y).toFloat(),
                        )
                    val p = rotatePoint(.12, -.25)
                    val q = rotatePoint(.25, -.12)
                    val end = rotatePoint(1.0, 0.0)
                    cubicTo(p.x, p.y, q.x, q.y, end.x, end.y)
                }
                close()
            },
            paint,
        )
        restore()
    }

    private fun Canvas.glow(x: Float, y: Float, w: Float, h: Float, color: Int) {
        save()
        translate(x, y)
        scale(w, h)
        paint.shader = RadialGradient(0f, 0f, 1f, color, color and 0xffffff, Shader.TileMode.CLAMP)
        paint.alpha = 255
        drawCircle(0f, 0f, 1f, paint)
        paint.shader = null
        restore()
    }

    private fun Canvas.trail(curve: Path, n: Int, size: Float) {
        val m = PathMeasure(curve, false)
        val pt = FloatArray(2)
        for (i in 0..n) {
            val t = i.toFloat() / n
            m.getPosTan(m.length * t, pt, null)
            paint.color = Color.WHITE
            paint.alpha = (50f + 194 * t).toInt()
            drawCircle(pt[0], pt[1], size * (.34f + .66f * t), paint)
        }
        paint.alpha = 255
    }

    private fun Canvas.banner() {
        paint.shader =
            LinearGradient(
                128f,
                0f,
                1600f,
                622f,
                intArrayOf(0xfff3edff.toInt(), 0xffded8ff.toInt(), 0xffa497f4.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        drawPaint(paint)
        paint.shader = null
        glow(1550f, 48f, 716f, 394f, 0x9cffdcfb.toInt())
        glow(1200f, 596f, 650f, 295f, 0x5f896aff)
        glow(550f, 610f, 1030f, 306f, 0x7efdcde7)
        trail(
            Path().apply {
                moveTo(-22f, 480f)
                cubicTo(425f, 709f, 948f, 579f, 1136f, 254f)
                cubicTo(1209f, 131f, 1091f, 95f, 1068f, 222f)
                cubicTo(1030f, 454f, 1499f, 516f, 1827f, 191f)
            },
            90,
            7f,
        )
        glow(1370f, 508f, 279f, 49f, 0x725826ae)
        blu(1360f, 289f, 501f)
        type("Freefall", 550f, 290f, 233f, 0xff251949.toInt(), 715, 937f)
        glint(146f, 138f, 32f, 0xff907bdb.toInt())
        glint(107f, 165f, 13f, Color.WHITE)
        glint(1630f, 132f, 42f, Color.WHITE)
        glint(1676f, 180f, 16f, 0xff7962c6.toInt())
        glint(1031f, 405f, 25f, Color.WHITE)
    }

    private fun Canvas.flow() {
        drawColor(0xfff7f6fc.toInt())
        val stroke = 0xff9378db.toInt()
        fun arrow(curve: Path, x: Float, y: Float) {
            paint.apply {
                color = stroke
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            drawPath(curve, paint)
            drawPath(
                Path().apply {
                    moveTo(x - 14, y - 14)
                    lineTo(x, y)
                    lineTo(x - 14, y + 14)
                },
                paint,
            )
            paint.style = Paint.Style.FILL
        }
        val plain = 0xff281d46.toInt()
        val muted = 0xff64577f.toInt()
        fun card(x: Float, y: Float, w: Float, main: String, sub: String, icon: Int) {
            paint.color = 0xffe9e3fc.toInt()
            drawRoundRect(x - w / 2, y - 75, x + w / 2, y + 75, 38f, 38f, paint)
            val shift = if (icon == 0) 0f else 35f
            type(main, x + shift, y - 23, 38f, plain, 630, w - 28 - 2 * shift)
            type(sub, x + shift, y + 25, 30f, muted, 480, w - 28 - 2 * shift)
            if (icon != 0)
                context.getDrawable(icon)!!.mutate().apply {
                    val left = (x - w / 2 + 32).toInt()
                    setTint(0xff6745ac.toInt())
                    setBounds(left, y.toInt() - 30, left + 60, y.toInt() + 30)
                    draw(this@flow)
                }
        }
        card(230f, 230f, 374f, "Your request", "Voice, text or photo", 0)
        arrow(
            Path().apply {
                moveTo(418f, 230f)
                lineTo(489f, 230f)
            },
            489f,
            230f,
        )
        paint.color = 0xff38265f.toInt()
        drawRoundRect(511f, 97f, 747f, 363f, 82f, 82f, paint)
        blu(629f, 198f, 176f)
        type("Blu", 629f, 308f, 44f, Color.WHITE)
        for (i in listOf(-1, 1)) {
            val y = 230f + 105f * i
            arrow(
                Path().apply {
                    moveTo(749f, 230f)
                    cubicTo(827f, 230f, 792f, y, 865f, y)
                },
                865f,
                y,
            )
            arrow(
                Path().apply {
                    moveTo(1333f, y)
                    cubicTo(1403f, y, 1372f, 230f, 1446f, 230f)
                },
                1446f,
                230f,
            )
        }
        card(1106f, 125f, 450f, "On device", "Android controls", R.drawable.phones)
        card(1106f, 335f, 450f, "Connected AI", "Your provider", R.drawable.bubble)
        card(1612f, 230f, 292f, "Result", "Answer or action", 0)
    }

    @Test
    fun githubArtwork() {
        val output = System.getenv("SKY_RENDER_DIR") ?: return
        for ((name, height) in listOf("freefall-banner" to 600, "flow" to 460)) {
            val bitmap = Bitmap.createBitmap(1800, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            if (name == "flow") canvas.flow() else canvas.banner()
            File(output, "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
    }
}
