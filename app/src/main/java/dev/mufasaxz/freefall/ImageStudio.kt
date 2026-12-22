package dev.mufasaxz.freefall

import android.content.*
import android.graphics.*
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.text.InputFilter
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import dev.mufasaxz.freefall.control.CloudVoice
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.*

/** All inputs, output and the selected photo stay in RAM until the user explicitly saves. */
internal class StudioState : ViewModel() {
    var prompt = ""
    var generate = true
    var photo: Bitmap? = null
    var answer = ""
    var result: CreatedImage? = null

    enum class Save {
        READY,
        SAVING,
        SAVED,
        FAILED,
    }

    val save = MutableLiveData(Save.READY)

    fun saveImage(sky: Sky) {
        val image = result ?: return
        if (save.value == Save.SAVING || save.value == Save.SAVED || !sky.unlocked) return
        save.value = Save.SAVING
        viewModelScope.launch {
            val ok =
                withContext(Dispatchers.IO) {
                    val bytes = image.bytes.copyOf()
                    try {
                        runCatching { write(sky, image.mime, bytes) }.isSuccess
                    } finally {
                        bytes.fill(0)
                    }
                }
            save.value = if (ok) Save.SAVED else Save.FAILED
        }
    }

    private suspend fun write(sky: Sky, mime: String, bytes: ByteArray) {
        val contentResolver = sky.contentResolver
        val values =
            ContentValues().apply {
                put(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    "Freefall-${System.currentTimeMillis()}.${mime.substringAfter('/')}",
                )
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Freefall")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri =
            contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Storage unavailable")
        try {
            requireNotNull(contentResolver.openOutputStream(uri)).use { it.write(bytes) }
            currentCoroutineContext().ensureActive()
            check(sky.unlocked)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(contentResolver.update(uri, values, null, null) == 1)
        } catch (error: Exception) {
            contentResolver.delete(uri, null, null)
            throw error
        }
    }

    override fun onCleared() {
        result?.bytes?.fill(0)
        result = null
        photo = null
        prompt = ""
        answer = ""
    }
}

internal data class CreatedImage(val bytes: ByteArray, val mime: String, val preview: Bitmap)

class ImageStudio : PanelActivity() {
    companion object {
        private const val LIMIT = 1500

        private class Draft(val prompt: String, val uri: Uri?, val generate: Boolean)

        // Android records launch intents. Carry only an opaque, short-lived handle.
        private val drafts = mutableMapOf<String, Draft>()

        fun open(context: Context, prompt: String, uri: Uri? = null, generate: Boolean = true) {
            val id = UUID.randomUUID().toString()
            drafts[id] = Draft(prompt, uri, generate)
            val intent = Intent(context, ImageStudio::class.java).putExtra("draft", id)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            Handler(Looper.getMainLooper()).postDelayed({ drafts.remove(id) }, 30000L)
            runCatching { context.startActivity(intent) }
                .onFailure {
                    drafts.remove(id)
                    Toast.makeText(
                            context,
                            "Open Freefall to work with an image.",
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                }
        }

        private fun decode(source: ImageDecoder.Source, maxEdge: Int): Bitmap =
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val edge = maxOf(info.size.width, info.size.height)
                require(edge in 1..64000)
                if (edge > maxEdge) {
                    val scale = maxEdge.toFloat() / edge
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
                // ImageDecoder applies EXIF rotation before returning the pixels.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }

        internal fun preview(bytes: ByteArray): CreatedImage {
            require(bytes.size in 1..8 * 1024 * 1024)
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
            require(info.outWidth in 1..4096 && info.outHeight in 1..4096)
            val mime = requireNotNull(info.outMimeType)
            require(mime in setOf("image/jpeg", "image/png", "image/webp"))
            return CreatedImage(
                bytes,
                mime,
                decode(ImageDecoder.createSource(ByteBuffer.wrap(bytes)), 1800),
            )
        }

        internal fun attachment(photo: Bitmap): ByteArray {
            return ByteArrayOutputStream().use { out ->
                for (quality in intArrayOf(92, 78, 62)) {
                    out.reset()
                    check(photo.compress(Bitmap.CompressFormat.JPEG, quality, out))
                    if (out.size() in 1..4000000) return@use out.toByteArray()
                }
                error("Attachment too large")
            }
        }
    }

    private val studio by viewModels<StudioState>()
    private lateinit var bloom: ImageBloom
    private lateinit var image: ImageView
    private lateinit var answer: TextView
    private lateinit var note: TextView
    private lateinit var input: EditText
    private lateinit var attach: TextView
    private lateinit var submit: TextView
    private lateinit var save: TextView
    private var job: Job? = null
    private var cloud: CloudVoice? = null
    private val saving
        get() = studio.save.value == StudioState.Save.SAVING

    private var initial: Draft? = null
    private val connected
        get() = Build.VERSION.SDK_INT >= 31 && CloudVoice.connected

    private val picker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && sky.unlocked) load(uri, false)
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!sky.unlocked) return finish()
        initial = intent.getStringExtra("draft")?.let { drafts.remove(it) }
        val entry = initial
        if (entry != null) {
            studio.prompt = entry.prompt.take(LIMIT)
            studio.generate = entry.generate
        }
        column.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 30)
            column.importantForContentCapture =
                View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        add(
            label(
                if (studio.generate) "Image studio" else "Ask about a photo",
                28,
                colors.fg,
                true,
            ),
            4,
        )
        val frame =
            FrameLayout(this).apply {
                background = rounded()
                clipToOutline = true
            }
        image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        bloom = ImageBloom(this)
        frame.addView(image, -1, -1)
        frame.addView(bloom, -1, -1)
        add(frame, 16)
        frame.layoutParams.height =
            (resources.displayMetrics.heightPixels * .35f).toInt().coerceIn(dp(158), dp(335))
        answer =
            add(
                label("", 17).apply {
                    isSaveEnabled = false
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                    setTextIsSelectable(true)
                }
            )
        note =
            add(
                label("", 14, colors.muted).apply {
                    accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                }
            )
        input =
            add(
                EditText(this).apply {
                    typeface = font
                    textSize = 16f
                    setTextColor(colors.fg)
                    setHintTextColor(colors.muted)
                    isSaveEnabled = false
                    filters = arrayOf(InputFilter.LengthFilter(LIMIT))
                    inputType =
                        android.text.InputType.TYPE_CLASS_TEXT or
                            android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                            android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                    minLines = 2
                    maxLines = 4
                    gravity = Gravity.START or Gravity.TOP
                    setPadding(dp(16), dp(14), dp(16), dp(14))
                    background = rounded()
                    setText(studio.prompt)
                    setSelection(length())
                    doAfterTextChanged { studio.prompt = it.toString() }
                }
            )
        submit = add(button("", true) { if (job != null) cancel() else runPrompt() })
        save = add(button("Save to Pictures") { if (job == null) studio.saveImage(sky) })
        attach =
            add(
                button("") {
                    if (studio.photo == null) pick()
                    else {
                        studio.photo = null
                        studio.answer = ""
                        refresh()
                    }
                }
            )
        studio.save.observe(this) { phase ->
            when (phase) {
                StudioState.Save.SAVED -> refresh("Saved in Pictures / Freefall.")
                StudioState.Save.FAILED -> refresh("Couldn't save. Check available space.")
                StudioState.Save.SAVING -> refresh("Saving…")
                else -> Unit
            }
        }
        refresh()
    }

    private fun pick() {
        runCatching { picker.launch("image/*") }
            .onFailure { note.text = "No photo picker available." }
    }

    private fun refresh(message: String? = null, retry: Boolean = false) {
        val busy = job != null
        val photo = studio.photo
        val created = studio.result
        image.setImageBitmap(created?.preview ?: photo)
        image.contentDescription =
            if (created != null) "Generated image"
            else if (photo != null) "Selected photo" else null
        image.visibility = if (busy) View.INVISIBLE else View.VISIBLE
        bloom.visibility = if (busy || photo == null && created == null) View.VISIBLE else View.GONE
        bloom.working = busy && !saving
        answer.text = studio.answer
        answer.visibility = if (studio.answer.isBlank()) View.GONE else View.VISIBLE
        note.text =
            message
                ?: when {
                    Build.VERSION.SDK_INT < 31 -> "Image tools require Android 12 or later."
                    !connected -> "Connect Gemini or OpenAI in Freefall Settings."
                    else ->
                        "${CloudVoice.provider?.label} receives your prompt and any attached photo. API fees may apply."
                }
        input.hint =
            when {
                !studio.generate -> "Ask a question"
                photo != null -> "Describe the change"
                else -> "Describe an image"
            }
        input.isEnabled = !busy && !saving && connected
        submit.text =
            when {
                busy -> "Cancel"
                retry -> "Try again"
                !studio.generate && photo == null -> "Choose a photo"
                !studio.generate -> "Ask Blu"
                photo != null -> "Edit photo"
                created != null -> "Generate again"
                else -> "Generate image"
            }
        submit.isEnabled = !saving && (busy || connected)
        submit.alpha = if (submit.isEnabled) 1f else .48f
        save.visibility = if (created != null && (!busy || saving)) View.VISIBLE else View.GONE
        save.isEnabled = !busy && studio.save.value != StudioState.Save.SAVED
        save.text =
            when {
                saving -> "Saving…"
                studio.save.value == StudioState.Save.SAVED -> "Saved to Pictures"
                else -> "Save to Pictures"
            }
        attach.visibility =
            if (!busy && !saving && (studio.generate || photo != null) && connected) View.VISIBLE
            else View.GONE
        attach.text = if (photo == null) "Add photo" else "Remove photo"
    }

    override fun onResume() {
        super.onResume()
        if (!sky.unlocked) return finish()
        val start = initial ?: return
        initial = null
        if (!connected) return
        if (start.prompt.length > LIMIT) {
            note.text = "Keep the prompt under $LIMIT characters."
            return
        }
        if (start.uri != null) load(start.uri, start.prompt.isNotBlank())
        else if (start.prompt.isNotBlank() && studio.generate) runPrompt()
    }

    private fun launchWork(message: String, task: suspend () -> Unit) {
        val work = lifecycleScope.launch(start = CoroutineStart.LAZY) { task() }
        job = work
        refresh(message)
        work.start()
    }

    private fun load(uri: Uri, submitAfter: Boolean) {
        launchWork("Opening photo…") {
            val selected =
                withContext(Dispatchers.IO) {
                    runCatching {
                            require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                            decode(ImageDecoder.createSource(contentResolver, uri), 1600)
                        }
                        .getOrNull()
                }
            job = null
            if (!sky.unlocked) return@launchWork finish()
            if (selected == null)
                return@launchWork refresh("Couldn’t read the photo. Choose another image.")
            studio.photo = selected
            studio.answer = ""
            studio.result?.bytes?.fill(0)
            studio.result = null
            studio.save.value = StudioState.Save.READY
            refresh()
            if (submitAfter) runPrompt()
        }
    }

    private fun runPrompt() {
        if (!connected || !sky.unlocked || saving || job != null) return
        val photo = studio.photo
        if (!studio.generate && photo == null) return pick()
        val prompt = studio.prompt.trim()
        if (prompt.isBlank()) {
            input.error = "Enter a prompt"
            return
        }
        getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
        val api = CloudVoice()
        cloud = api
        studio.answer = ""
        sky.recent.forget()
        val generate = studio.generate
        launchWork(if (generate) "Creating your image…" else "Looking at the photo…") {
            val response =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val jpeg = photo?.let(::attachment)
                        try {
                            ensureActive()
                            check(api.stillConnected() && sky.unlocked)
                            if (generate) preview(api.generateImage(prompt, jpeg)) to ""
                            else
                                null to
                                    api.askImage(prompt, requireNotNull(jpeg))
                                        .trim()
                                        .take(6000)
                                        .also { check(it.isNotEmpty()) }
                        } finally {
                            jpeg?.fill(0)
                        }
                    }
                }
            job = null
            cloud = null
            if (!sky.unlocked) return@launchWork finish()
            if (!api.stillConnected())
                return@launchWork refresh("Reconnect AI before trying again.")
            response
                .onSuccess { (picture, description) ->
                    studio.result?.bytes?.fill(0)
                    studio.result = picture
                    studio.save.value = StudioState.Save.READY
                    // Render plain text directly. Image contents and model replies are never
                    // commands.
                    studio.answer = description
                    if (picture != null) sky.recent.image(packageName, picture.mime, picture.bytes)
                    else sky.recent.text(description)
                    refresh(
                        if (generate) "AI image · Save to keep a copy."
                        else "Answered by ${CloudVoice.provider?.label}"
                    )
                    reveal(if (generate) image else answer, 0)
                }
                .onFailure {
                    refresh(
                        (it as? CloudVoice.Failure)?.detail
                            ?: "Couldn’t finish. Check your connection.",
                        true,
                    )
                }
        }
    }

    private fun cancel() {
        cloud?.cancel()
        cloud = null
        job?.cancel()
        job = null
        refresh("Cancelled.", true)
    }

    override fun onStop() {
        if (job != null) cancel()
        if (!sky.unlocked) finish()
        super.onStop()
    }
}
