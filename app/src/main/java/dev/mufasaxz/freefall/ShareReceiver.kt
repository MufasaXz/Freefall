package dev.mufasaxz.freefall

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.*

/**
 * The share sheet supplies only one temporary URI. The destination comes from the local request.
 */
class ShareReceiver : Activity() {
    private var label: TextView? = null
    private val finishTransfer = Runnable { if (!isDestroyed) finish() }
    private val progress =
        object : Runnable {
            override fun run() {
                val sky = application as Sky
                if (isFinishing || isDestroyed) return
                if (!sky.unlocked) return finish()
                label?.text = sky.status
                label?.postDelayed(this, 250)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val sky = application as Sky
        val ok =
            savedInstanceState == null &&
                sky.unlocked &&
                runCatching {
                        val uri = read(intent) ?: return@runCatching false
                        val owner =
                            packageManager
                                .resolveContentProvider(
                                    uri.authority ?: return@runCatching false,
                                    0,
                                )
                                ?.packageName ?: return@runCatching false
                        if (
                            owner == packageName ||
                                checkUriPermission(
                                    uri,
                                    android.os.Process.myPid(),
                                    android.os.Process.myUid(),
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                ) != PackageManager.PERMISSION_GRANTED
                        )
                            return@runCatching false
                        sky.engine.receiveFile(owner, uri) {
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed)
                                    window.decorView.postDelayed(finishTransfer, 550)
                            }
                        }
                    }
                    .getOrDefault(false)
        if (!ok) {
            if (sky.unlocked)
                Toast.makeText(this, "Ask Blu to share a specific file first.", Toast.LENGTH_SHORT)
                    .show()
            finish()
            return
        }
        val dark = palette().dark
        val width = (148 * resources.displayMetrics.density).toInt()
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(if (dark) Color.rgb(14, 20, 32) else Color.rgb(245, 248, 255))
                addView(ImageBloom(this@ShareReceiver).apply { working = true }, width, width)
                label =
                    TextView(this@ShareReceiver).apply {
                        gravity = Gravity.CENTER
                        textSize = 18f
                        setTextColor(if (dark) Color.WHITE else Color.rgb(20, 35, 65))
                        setPadding(width / 6, width / 6, width / 6, width / 6)
                    }
                addView(label)
            }
        )
        progress.run()
    }

    override fun onDestroy() {
        label?.removeCallbacks(progress)
        window.decorView.removeCallbacks(finishTransfer)
        super.onDestroy()
    }

    companion object {
        @Suppress("DEPRECATION")
        internal fun read(intent: Intent): Uri? {
            if (
                intent.action != Intent.ACTION_SEND ||
                    intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0 ||
                    intent.selector != null ||
                    intent.data != null
            )
                return null
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return null
            if (
                uri.scheme != "content" ||
                    uri.authority.isNullOrBlank() ||
                    '@' in uri.authority.orEmpty()
            )
                return null
            intent.clipData?.let { clip ->
                if (clip.itemCount != 1 || clip.getItemAt(0).uri != uri) return null
            }
            return uri
        }
    }
}

internal object VisibleFile {
    private val doc =
        Regex(
            """(?i)^.{1,128}\.(?:pdf|docx?|pptx?|xlsx?|csv|zip|rar|7z|epub|txt|rtf|apk|tar|json|png|jpe?g|webp|mp4|mov|mp3|ogg|wav)(?:[,\n ].*)?$"""
        )
    private val image = Regex("""^(?:photo|picture|image)(?:[ ,\n].*)?$""")
    private val video = Regex("""^(?:video|movie|clip)(?:[ ,\n].*)?$""")
    private val sound = Regex("""^(?:audio|voice note|voice message)(?:[ ,\n].*)?$""")

    fun matches(type: String, c: Control): Boolean {
        if (
            c.editable ||
                c.checked == true ||
                c.selected ||
                c.id in
                    setOf(
                        "message_text",
                        "message",
                        "title",
                        "avatar",
                        "profile_photo",
                        "caption",
                        "last_message",
                    )
        )
            return false
        val id = c.id
        val label = c.name
        if (id.isBlank() && !c.clickable) return false
        val actual =
            when {
                id in setOf("photo", "photo_view", "media_image", "image_view", "picture") ||
                    image.matches(label) -> "image/*"
                id in setOf("video", "video_view", "media_video", "video_thumbnail") ||
                    video.matches(label) -> "video/*"
                id in setOf("audio", "audio_row", "voice_message") || sound.matches(label) ->
                    "audio/*"
                label.contains(".pdf") && doc.matches(label) -> "application/pdf"
                doc.matches(label) ||
                    id in
                        setOf(
                            "document",
                            "document_name",
                            "file_name",
                            "filename",
                            "media_file",
                            "document_title",
                        ) -> "*/*"
                else -> return false
            }
        return type == "*/*" || type == actual
    }

    fun share(page: Page, selected: Boolean): Int? {
        if (page.controls.count { it.checked == true || it.selected } > 1) return null
        if (page.controls.any { it.composer } && !selected) return null
        return page.uniqueRow {
            it.clickable &&
                !it.editable &&
                it.name.trimEnd('.', '…') in
                    setOf(
                        "share",
                        "share via",
                        "share file",
                        "share video",
                        "share photo",
                        "share image",
                        "share document",
                        "share externally",
                    ) &&
                (it.id in
                    setOf(
                        "share",
                        "share_button",
                        "action_share",
                        "menu_share",
                        "menuitem_share",
                        "share_file",
                    ) ||
                    (it.top || selected) &&
                        it.id in setOf("", "title", "menu_title", "text1", "button"))
        }
    }
}
