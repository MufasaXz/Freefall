package dev.mufasaxz.freefall

import android.graphics.*
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.facedetector.FaceDetector
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import java.util.concurrent.Executors
import kotlin.math.*

internal enum class CallArtMode {
    GAME,
    CLOWN;

    companion object {
        fun parse(words: String): CallArtMode? {
            val raw = Commands.clean(words).trimEnd('.', '!')
            return when {
                Regex(
                        """(?:(?:let.s |start |play |start playing |let us play )+)?rock[, ]+paper[, ]+scissors?(?: game)?(?: (?:on|in|during) (?:the |this |my )?(?:video )?call)?"""
                    )
                    .matches(raw) -> GAME
                Regex(
                        """(?:draw|paint|put|add) (?:a |the )?(?:joker|clown)(?: face| makeup| mask)? (?:on|over|to) (?:their|his|her|my|the|both|this|that)(?: video)? faces?(?: on (?:the )?screen)?"""
                    )
                    .matches(raw) -> CLOWN
                else -> null
            }
        }
    }
}

/** Each throw has to be seen twice. Clear the hands to arm another round. */
internal class CallScore {
    var one = 0
        private set

    var two = 0
        private set

    var info = "Show both hands"
        private set

    private var last = -1
    private var waiting = false
    private var cleared = 0

    fun update(a: Int?, b: Int?) {
        if (a == null || b == null) {
            last = -1
            if (a == null && b == null && ++cleared >= 2) {
                waiting = false
                info = "Ready · Rock, paper, scissors"
            }
            return
        }
        cleared = 0
        if (waiting || a !in 0..2 || b !in 0..2) return
        val pair = a * 3 + b
        if (last != pair) {
            last = pair
            info = "Hold the pose"
            return
        }
        info =
            when ((a - b + 3) % 3) {
                0 -> "Draw"
                1 -> {
                    two++
                    "Player 1 wins"
                }
                else -> {
                    one++
                    "Player 2 wins"
                }
            } + " · Lower both hands"
        waiting = true
    }
}

/** Ephemeral, local frames. The window id and package must stay the same for the whole session. */
internal class CallArt(
    private val screen: Screen,
    private val mode: CallArtMode,
    private val owner: String,
    private val windowId: Int,
) : View(screen) {
    private val wm = screen.getSystemService(WindowManager::class.java)
    private val worker = Executors.newSingleThreadExecutor()
    private val score = CallScore()
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    private val offset = IntArray(2)
    private var faces = emptyList<Rect>()
    private val start = SystemClock.elapsedRealtime()
    private var badFrames = 0
    private var closed = false
    private var detector: FaceDetector? = null
    private var hands: GestureRecognizer? = null
    private val density = resources.displayMetrics.density

    private fun valid() =
        !closed &&
            screen.root()?.let { it.windowId == windowId && it.packageName?.toString() == owner } ==
                true

    fun start() {
        wm.addView(
            this,
            WindowManager.LayoutParams(
                -1,
                -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ),
        )
        postDelayed(::next, 300)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { wm.removeView(this) }
        worker.execute {
            runCatching { detector?.close() }
            runCatching { hands?.close() }
        }
        worker.shutdown()
    }

    private fun next() {
        if (!valid() || SystemClock.elapsedRealtime() - start > 300000L) return close()
        screen.capture { frame, bitmap ->
            if (
                !valid() ||
                    frame == null ||
                    frame.pkg != owner ||
                    frame.window != windowId ||
                    bitmap == null
            ) {
                bitmap?.recycle()
                if (valid() && ++badFrames < 3) postDelayed(::next, 600)
                else {
                    if (valid())
                        (screen.application as Sky).show(
                            "This app doesn’t allow a readable call view."
                        )
                    close()
                }
                return@capture
            }
            badFrames = 0
            worker.execute {
                val result = runCatching { analyse(bitmap, frame) }
                bitmap.recycle()
                screen.mainExecutor.execute {
                    if (!valid()) return@execute close()
                    result
                        .onSuccess { (boxes, plays) ->
                            faces = boxes
                            if (mode == CallArtMode.GAME && boxes.size == 2)
                                score.update(plays[0], plays[1])
                            else score.update(null, null)
                            invalidate()
                            postDelayed(::next, if (Build.VERSION.SDK_INT >= 34) 130 else 360)
                        }
                        .onFailure {
                            close()
                            (screen.application as Sky).show("Call effects aren’t available here.")
                        }
                }
            }
        }
    }

    private fun analyse(bitmap: Bitmap, frame: ScreenFrame): Pair<List<Rect>, List<Int?>> {
        val scale = min(1f, 800f / max(bitmap.width, bitmap.height))
        val source =
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).roundToInt(),
                (bitmap.height * scale).roundToInt(),
                true,
            )
        val w = source.width
        val h = source.height
        val image = BitmapImageBuilder(source).build()
        try {
            val detect =
                detector
                    ?: FaceDetector.createFromOptions(
                            screen,
                            FaceDetector.FaceDetectorOptions.builder()
                                .setBaseOptions(
                                    BaseOptions.builder()
                                        .setModelAssetPath("call/blaze_face_short_range.tflite")
                                        .build()
                                )
                                .setMinDetectionConfidence(.54f)
                                .build(),
                        )
                        .also { detector = it }
            val boxes =
                detect
                    .detect(image)
                    .detections()
                    .mapNotNull {
                        val r = Rect()
                        it.boundingBox().roundOut(r)
                        if (r.intersect(0, 0, w, h)) r else null
                    }
                    .sortedBy { it.centerY() / max(1, h / 4) * w + it.centerX() }
            val plays = mutableListOf<Int?>(null, null)
            if (mode == CallArtMode.GAME && boxes.size == 2) {
                val recognizer =
                    hands
                        ?: GestureRecognizer.createFromOptions(
                                screen,
                                GestureRecognizer.GestureRecognizerOptions.builder()
                                    .setBaseOptions(
                                        BaseOptions.builder()
                                            .setModelAssetPath("call/gesture_recognizer.task")
                                            .build()
                                    )
                                    .setNumHands(2)
                                    .build(),
                            )
                            .also { hands = it }
                val result = recognizer.recognize(image)
                if (result.gestures().size == 2) {
                    for ((index, g) in result.gestures().withIndex()) {
                        val best =
                            g.maxByOrNull { it.score() }?.takeIf { it.score() > .65f } ?: continue
                        val move =
                            when (best.categoryName()) {
                                "Closed_Fist" -> 0
                                "Open_Palm" -> 1
                                "Victory" -> 2
                                else -> continue
                            }
                        val palm = result.landmarks()[index].getOrNull(9) ?: continue
                        val distances =
                            boxes.map {
                                hypot(palm.x() * w - it.centerX(), palm.y() * h - it.centerY())
                            }
                        if (abs(distances[0] - distances[1]) < .07f * min(w, h)) continue
                        val who = if (distances[0] < distances[1]) 0 else 1
                        plays[who] = move
                    }
                }
            }
            return boxes.mapNotNull { frame.map(it, w, h) } to plays
        } finally {
            image.close()
            if (source !== bitmap && !source.isRecycled) source.recycle()
        }
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(offset)
        c.translate(-offset[0].toFloat(), -offset[1].toFloat())
        val game = mode == CallArtMode.GAME
        faces.take(if (game) 2 else 6).forEachIndexed { index, box ->
            val x = box.exactCenterX()
            val y = box.exactCenterY()
            val r = min(box.width(), box.height()) * .48f
            if (game) {
                paint.color = if (index == 0) 0xff7153db.toInt() else 0xff0a776f.toInt()
                val by = max(y - r, 75 * density)
                c.drawCircle(x, by, 17 * density, paint)
                paint.color = Color.WHITE
                paint.textSize = 16 * density
                c.drawText((index + 1).toString(), x, by + 5 * density, paint)
            } else {
                paint.color = 0xff6f50ce.toInt()
                for (sign in listOf(-1, 1)) {
                    val ex = x + r * .42f * sign
                    c.drawOval(ex - r * .16f, y - r * .62f, ex + r * .16f, y - r * .29f, paint)
                    c.drawOval(ex - r * .1f, y - r * .1f, ex + r * .1f, y + r * .13f, paint)
                }
                paint.color = 0xffee3259.toInt()
                c.drawCircle(x, y + .12f * r, r * .19f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = r * .11f
                c.drawArc(
                    x - .64f * r,
                    y - .17f * r,
                    x + .64f * r,
                    y + .65f * r,
                    24f,
                    132f,
                    false,
                    paint,
                )
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                c.drawCircle(x - .05f * r, y + .06f * r, .044f * r, paint)
            }
        }
        val text =
            if (!game) "Face paint · Say clear to stop"
            else "Losses   1 · ${score.one}    2 · ${score.two}"
        paint.textSize = 13 * density
        paint.color = 0xdf19172c.toInt()
        val x = width / 2f
        val y = density * 35
        c.drawRoundRect(
            x - 139 * density,
            y,
            x + 139 * density,
            y + (if (game) 55 else 34) * density,
            19 * density,
            19 * density,
            paint,
        )
        paint.color = Color.WHITE
        c.drawText(text, x, y + 21 * density, paint)
        if (game)
            c.drawText(
                if (faces.size == 2) score.info else "Keep two faces visible · Say clear to stop",
                x,
                y + 42 * density,
                paint,
            )
    }
}
