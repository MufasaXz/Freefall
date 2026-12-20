package dev.mufasaxz.skydive

import android.content.ContentValues
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.lifecycle.*

/** Capture only while the requested preview is visible. Hide or touch to cancel the timer. */
class Photo(
    private val ui: Main,
    private val connected: () -> Boolean,
    private val done: (Uri?) -> Unit,
) {
    private val sky
        get() = ui.application as Sky

    private val preview = PreviewView(ui)
    private val frame = FrameLayout(ui)
    private var camera: ProcessCameraProvider? = null
    private var closed = false
    private val timer =
        TextView(ui).apply {
            text = "Preparing camera…"
            gravity = Gravity.CENTER
            textSize = 22f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xaa101916.toInt())
        }

    fun close(uri: Uri? = null) {
        if (closed) return
        closed = true
        camera?.unbindAll()
        (frame.parent as? FrameLayout)?.removeView(frame)
        done(uri)
    }

    fun start() {
        frame.setBackgroundColor(Color.BLACK)
        frame.addView(preview, -1, -1)
        frame.addView(timer, FrameLayout.LayoutParams(-1, ui.dp(120), Gravity.BOTTOM))
        frame.setOnClickListener { close() }
        ui.findViewById<FrameLayout>(android.R.id.content).addView(frame, -1, -1)
        frame.postDelayed({ if (!closed) close() }, 18000)
        val future = ProcessCameraProvider.getInstance(ui)
        future.addListener(
            {
                if (closed) return@addListener
                runCatching {
                    val provider = future.get()
                    camera = provider
                    val display = Preview.Builder().build()
                    display.setSurfaceProvider(preview.surfaceProvider)
                    val capture = ImageCapture.Builder().build()
                    provider.bindToLifecycle(
                        ui,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        display,
                        capture,
                    )
                    var started = false
                    val observer =
                        object : Observer<PreviewView.StreamState> {
                            override fun onChanged(value: PreviewView.StreamState) {
                                if (
                                    value == PreviewView.StreamState.STREAMING &&
                                        !started &&
                                        !closed
                                ) {
                                    started = true
                                    preview.previewStreamState.removeObserver(this)
                                    count(3, capture)
                                }
                            }
                        }
                    preview.previewStreamState.observe(ui, observer)
                    frame.addOnAttachStateChangeListener(
                        object : android.view.View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: android.view.View) {}

                            override fun onViewDetachedFromWindow(v: android.view.View) {
                                preview.previewStreamState.removeObserver(observer)
                            }
                        }
                    )
                }
                    .onFailure { close() }
            },
            ui.mainExecutor,
        )
    }

    private fun count(n: Int, capture: ImageCapture) {
        if (closed) return
        if (!connected() || !sky.unlocked || !ui.hasWindowFocus() || sky.ui !== ui) return close()
        if (n > 0) {
            timer.text = "Photo in $n  ·  Tap to cancel"
            frame.postDelayed({ count(n - 1, capture) }, 1000)
            return
        }
        timer.text = "Taking photo…"
        val values =
            ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "Skydive-${System.currentTimeMillis()}.jpg",
                )
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Skydive")
            }
        val output =
            ImageCapture.OutputFileOptions.Builder(
                    ui.contentResolver,
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    values,
                )
                .build()
        capture.takePicture(
            output,
            ui.mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onError(exception: ImageCaptureException) {
                    close()
                }

                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    close(result.savedUri)
                }
            },
        )
    }
}
