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
    private val selfie: Boolean,
    private val done: (Uri?, String) -> Unit,
) {
    private val sky
        get() = ui.application as Sky

    private val preview = PreviewView(ui)
    private val frame = FrameLayout(ui)
    private var camera: ProcessCameraProvider? = null
    private var closed = false
    private var front = false
    private val timer =
        TextView(ui).apply {
            text = "Preparing camera…"
            gravity = Gravity.CENTER
            textSize = 22f
            setTextColor(Color.WHITE)
            setBackgroundColor(0xaa101916.toInt())
        }

    fun close(uri: Uri? = null, reason: String = "Capture cancelled.") {
        if (closed) return
        closed = true
        camera?.unbindAll()
        (frame.parent as? FrameLayout)?.removeView(frame)
        done(uri, reason)
    }

    fun start() {
        preview.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        frame.setBackgroundColor(Color.BLACK)
        frame.addView(preview, -1, -1)
        frame.addView(timer, FrameLayout.LayoutParams(-1, ui.dp(120), Gravity.BOTTOM))
        frame.setOnClickListener { close() }
        ui.findViewById<FrameLayout>(android.R.id.content).addView(frame, -1, -1)
        frame.postDelayed(
            {
                if (!closed)
                    close(reason = "Camera timed out. Close other camera apps and try again.")
            },
            45000,
        )
        val future = ProcessCameraProvider.getInstance(ui)
        future.addListener(
            {
                if (closed) return@addListener
                runCatching {
                        val provider = future.get()
                        camera = provider
                        val display = Preview.Builder().build()
                        display.setSurfaceProvider(preview.surfaceProvider)
                        val capture =
                            ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                        val lens =
                            when {
                                selfie && provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                selfie -> {
                                    close(reason = "No front camera is available.")
                                    return@runCatching
                                }
                                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                                    CameraSelector.DEFAULT_BACK_CAMERA
                                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                                    CameraSelector.DEFAULT_FRONT_CAMERA
                                else -> {
                                    close(reason = "No camera is available on this device.")
                                    return@addListener
                                }
                            }
                        front = lens == CameraSelector.DEFAULT_FRONT_CAMERA
                        val bound = provider.bindToLifecycle(ui, lens, display, capture)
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
                                        runCatching {
                                            val point =
                                                preview.meteringPointFactory.createPoint(
                                                    preview.width / 2f,
                                                    preview.height / 2f,
                                                )
                                            bound.cameraControl.startFocusAndMetering(
                                                FocusMeteringAction.Builder(point).build()
                                            )
                                        }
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
                    .onFailure {
                        close(
                            reason =
                                "Camera unavailable. Check camera access and close other camera apps."
                        )
                    }
            },
            ui.mainExecutor,
        )
    }

    private fun count(n: Int, capture: ImageCapture) {
        if (closed) return
        if (!connected() || !sky.unlocked) return close()
        if (
            !ui.hasWindowFocus() ||
                sky.ui !== ui ||
                preview.previewStreamState.value != PreviewView.StreamState.STREAMING
        ) {
            timer.text = "Waiting for camera…"
            frame.postDelayed({ count(3, capture) }, 200)
            return
        }
        if (n > 0) {
            timer.text = (if (front) "Front camera" else "Photo") + " in $n  ·  Tap to cancel"
            frame.postDelayed({ count(n - 1, capture) }, 1000)
            return
        }
        timer.text = "Taking photo…"
        val values =
            ContentValues().apply {
                put(
                    MediaStore.Images.Media.DISPLAY_NAME,
                    "Freefall-${System.currentTimeMillis()}.jpg",
                )
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Freefall")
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
                    close(
                        reason =
                            if (exception.imageCaptureError == ImageCapture.ERROR_FILE_IO)
                                "Couldn’t save the picture. Check storage."
                            else "Camera couldn’t capture the picture. Please retry."
                    )
                }

                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    close(result.savedUri)
                }
            },
        )
    }
}
