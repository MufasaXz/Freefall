package dev.mufasaxz.freefall

import android.content.ContentValues
import android.graphics.Color
import android.net.Uri
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.lifecycle.*

/** Capture only while the requested preview is visible. Hide or touch to cancel the timer. */
class Photo(
    private val ui: Main,
    private val connected: () -> Boolean,
    private val selfie: Boolean,
    private var ratio: Int,
    private var previewOnly: Boolean,
    private val videoSeconds: Int = 0,
    private val done: (Uri?, String) -> Unit,
) {
    private val sky
        get() = ui.application as Sky

    private val preview = PreviewView(ui)
    private val frame = FrameLayout(ui)
    private var camera: ProcessCameraProvider? = null
    private var closed = false
    private var front = false
    private var lens: Camera? = null
    private var capture: ImageCapture? = null
    private var revision = 0
    private var taking = false
    private var recording: Recording? = null
    private var video: VideoCapture<Recorder>? = null
    private var stopping = false
    private val controls = zoomButtons(ui, ::zoom)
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
        recording?.close()
        recording = null
        camera?.unbindAll()
        (frame.parent as? FrameLayout)?.removeView(frame)
        done(uri, reason)
    }

    fun start() {
        preview.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        frame.setBackgroundColor(Color.BLACK)
        frame.addView(preview, -1, -1)
        frame.addView(timer, FrameLayout.LayoutParams(-1, ui.dp(120), Gravity.BOTTOM))
        frame.addView(
            controls,
            FrameLayout.LayoutParams(-2, ui.dp(54), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM)
                .apply { bottomMargin = ui.dp(132) },
        )
        frame.setOnClickListener { if (!stopVideo()) close() }
        ui.findViewById<FrameLayout>(android.R.id.content).addView(frame, -1, -1)
        frame.postDelayed(
            {
                if (!closed && recording == null)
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
                        val use: UseCase =
                            if (videoSeconds > 0)
                                VideoCapture.withOutput(Recorder.Builder().build()).also {
                                    video = it
                                }
                            else capture
                        val bound = provider.bindToLifecycle(ui, lens, display, use)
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
                                        this@Photo.lens = bound
                                        this@Photo.capture = capture
                                        if (videoSeconds > 0) {
                                            controls.visibility = android.view.View.GONE
                                            startVideo(3)
                                        } else zoom(ratio)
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

    fun stopVideo(): Boolean {
        val active = recording ?: return false
        if (!stopping) {
            stopping = true
            timer.text = "Saving video…"
            active.stop()
        }
        return true
    }

    private fun startVideo(n: Int) {
        if (closed) return
        if (
            !connected() ||
                !sky.unlocked ||
                !ui.hasWindowFocus() ||
                sky.ui !== ui ||
                preview.previewStreamState.value != PreviewView.StreamState.STREAMING
        )
            return close(reason = "Video cancelled.")
        val recorder = video?.output ?: return
        val sound =
            ui.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        if (n > 0) {
            timer.text =
                "Video ${if(sound) "with sound" else "without sound"} in $n  ·  Tap to cancel"
            frame.postDelayed({ startVideo(n - 1) }, 1000)
            return
        }
        val values =
            ContentValues().apply {
                put(
                    MediaStore.Video.Media.DISPLAY_NAME,
                    "Freefall-${System.currentTimeMillis()}.mp4",
                )
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Freefall")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            }
        val options =
            MediaStoreOutputOptions.Builder(
                    ui.contentResolver,
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                )
                .setContentValues(values)
                .setDurationLimitMillis(videoSeconds * 1000L)
                .build()
        runCatching {
                val pending = recorder.prepareRecording(ui, options)
                if (
                    ui.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED && sound
                )
                    pending.withAudioEnabled()
                timer.text = "●  Recording  ·  Tap to stop"
                timer.setBackgroundColor(0xcc931833.toInt())
                recording =
                    pending.start(ui.mainExecutor) { event ->
                        if (closed) return@start
                        if (event is VideoRecordEvent.Finalize) {
                            recording = null
                            if (
                                !event.hasError() ||
                                    event.error ==
                                        VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED
                            )
                                close(
                                    event.outputResults.outputUri,
                                    "Video saved to Movies / Freefall.",
                                )
                            else close(reason = "The camera couldn’t save this video.")
                        } else if (!stopping) {
                            if (!sky.unlocked || !connected() || sky.ui !== ui) stopVideo()
                            else
                                timer.text =
                                    "●  ${event.recordingStats.recordedDurationNanos/1000000000L}s  ·  Tap to stop"
                        }
                    }
            }
            .onFailure { close(reason = "Video unavailable. Check camera access and storage.") }
    }

    fun shutter(): Boolean {
        if (!previewOnly || closed || taking) return false
        previewOnly = false
        zoom(ratio)
        return true
    }

    fun zoom(value: Int) {
        if (closed || taking || videoSeconds > 0) return
        ratio = value
        val camera = lens ?: return
        val shot = capture ?: return
        val step = ++revision
        val state = camera.cameraInfo.zoomState.value
        if (state == null || ratio.toFloat() !in state.minZoomRatio..state.maxZoomRatio) {
            return close(reason = "This camera doesn’t support $value× zoom. Try a lower zoom.")
        }
        timer.isClickable = false
        timer.text = "Focusing at $value×…"
        val pending = camera.cameraControl.setZoomRatio(ratio.toFloat())
        pending.addListener(
            {
                if (!closed && revision == step) {
                    if (runCatching { pending.get() }.isFailure)
                        close(reason = "Camera couldn’t apply $value× zoom.")
                    else if (previewOnly) {
                        timer.text = "$value×  ·  Tap here to take a photo"
                        timer.setOnClickListener { shutter() }
                    } else count(3, shot, step)
                }
            },
            ui.mainExecutor,
        )
    }

    private fun count(n: Int, capture: ImageCapture, step: Int) {
        if (closed || taking || step != revision) return
        if (!connected() || !sky.unlocked) return close()
        if (
            !ui.hasWindowFocus() ||
                sky.ui !== ui ||
                preview.previewStreamState.value != PreviewView.StreamState.STREAMING
        ) {
            timer.text = "Waiting for camera…"
            frame.postDelayed({ count(3, capture, step) }, 200)
            return
        }
        if (n > 0) {
            timer.text =
                "$ratio×  ·  " + (if (front) "Selfie" else "Photo") + " in $n  ·  Tap to cancel"
            frame.postDelayed({ count(n - 1, capture, step) }, 1000)
            return
        }
        taking = true
        controls.visibility = android.view.View.INVISIBLE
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
