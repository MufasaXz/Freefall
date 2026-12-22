package dev.mufasaxz.freefall

import android.app.Dialog
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.*
import android.widget.*
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*

internal fun zoomButtons(ui: Main, zoom: (Int) -> Unit) =
    LinearLayout(ui).apply {
        gravity = Gravity.CENTER
        background =
            GradientDrawable().apply {
                cornerRadius = ui.dp(32).toFloat()
                setColor(0xdd20202d.toInt())
            }
        for (factor in listOf(1, 2, 5)) addView(
            TextView(context).apply {
                text = "$factor×"
                contentDescription = "Zoom to $factor times"
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setOnClickListener { zoom(factor) }
            },
            ui.dp(58),
            ui.dp(52),
        )
    }

/** Decode only a user-selected URI or Freefall's own recent shot. Never enumerate the gallery. */
internal class Picture(private val ui: Main) :
    Dialog(ui, android.R.style.Theme_Material_NoActionBar) {
    private val image = ImageView(context)
    private var job: Job? = null

    init {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val panel = FrameLayout(context)
        panel.setBackgroundColor(Color.BLACK)
        image.contentDescription = "Photo. Double tap or pinch to zoom."
        panel.addView(image, -1, -1)
        panel.addView(
            zoomButtons(ui, ::zoom),
            FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).apply {
                bottomMargin = ui.dp(32)
            },
        )
        panel.addView(
            TextView(context).apply {
                text = "Done"
                gravity = Gravity.CENTER
                textSize = 17f
                setTextColor(Color.WHITE)
                setBackgroundColor(0x88000000.toInt())
                setOnClickListener { dismiss() }
            },
            FrameLayout.LayoutParams(ui.dp(90), ui.dp(54), Gravity.END or Gravity.TOP).apply {
                topMargin = ui.dp(32)
            },
        )
        val pinch =
            ScaleGestureDetector(
                context,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(event: ScaleGestureDetector): Boolean {
                        val size = (image.scaleX * event.scaleFactor).coerceIn(1f, 10f)
                        image.scaleX = size
                        image.scaleY = size
                        move(0f, 0f)
                        return true
                    }
                },
            )
        val gesture =
            GestureDetector(
                context,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDown(e: MotionEvent) = true

                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        zoom(if (image.scaleX > 1f) 1 else 2)
                        return true
                    }

                    override fun onScroll(
                        e1: MotionEvent?,
                        e2: MotionEvent,
                        dx: Float,
                        dy: Float,
                    ): Boolean {
                        if (!pinch.isInProgress) move(dx, dy)
                        return true
                    }
                },
            )
        panel.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) image.animate().cancel()
            pinch.onTouchEvent(event)
            gesture.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) v.performClick()
            true
        }
        setContentView(panel)
    }

    private fun move(dx: Float, dy: Float) {
        val drawable = image.drawable ?: return
        val size = android.graphics.RectF(drawable.bounds)
        image.imageMatrix.mapRect(size)
        val x = ((size.width() * image.scaleX - image.width) * .5f).coerceAtLeast(0f)
        val y = ((size.height() * image.scaleY - image.height) * .5f).coerceAtLeast(0f)
        image.translationX = (image.translationX - dx).coerceIn(-x, x)
        image.translationY = (image.translationY - dy).coerceIn(-y, y)
    }

    fun load(uri: Uri, zoom: Int) {
        job =
            ui.lifecycleScope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        runCatching {
                                ImageDecoder.decodeBitmap(
                                    ImageDecoder.createSource(ui.contentResolver, uri)
                                ) { decoder, info, _ ->
                                    val scale = maxOf(info.size.height, info.size.width) / 3072f
                                    if (scale > 1f)
                                        decoder.setTargetSize(
                                            (info.size.width / scale).toInt().coerceAtLeast(1),
                                            (info.size.height / scale).toInt().coerceAtLeast(1),
                                        )
                                }
                            }
                            .getOrNull()
                    }
                val sky = ui.application as Sky
                if (!isShowing || !sky.unlocked) return@launch
                if (result == null) {
                    if (sky.lastPhoto == uri) sky.lastPhoto = null
                    sky.show("Couldn’t open this picture. Try choosing another one.")
                    dismiss()
                } else {
                    image.setImageBitmap(result)
                    zoom(zoom)
                }
            }
    }

    fun zoom(value: Int) {
        image
            .animate()
            .scaleX(value.toFloat())
            .scaleY(value.toFloat())
            .translationX(0f)
            .translationY(0f)
            .setDuration(320)
            .start()
    }

    override fun onStop() {
        job?.cancel()
        super.onStop()
    }
}
