package dev.mufasaxz.freefall

import android.Manifest.permission.*
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.*
import android.os.*
import android.provider.Settings
import android.text.InputFilter
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import dev.mufasaxz.freefall.control.BluControl
import dev.mufasaxz.freefall.control.BluInk
import dev.mufasaxz.freefall.control.CloudVoice
import dev.mufasaxz.freefall.muse.pairing.BlePairingPeripheral
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Title, explanation, note and button, in seconds after the opening starts. */
private val REVEALS = floatArrayOf(1.68f, 1.78f, 1.96f, 2.02f)

private val SHOPPING = Regex("""(?i)\b(?:pric|shop|store|product|compar|match|buy|deal)""")

class Main : ComponentActivity() {
    private val sky
        get() = application as Sky

    private val prefs
        get() = sky.prefs

    private lateinit var backdrop: Backdrop
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var reveal = emptyList<View>()
    private var page = ""
    private var aiFromSettings = false
    private var status: TextView? = null
    private var art: BluIntro? = null
    private var connectShortcut: TextView? = null
    private var modeLabel: TextView? = null
    private var example: String? = null
    private var floatLabel: TextView? = null
    private var floatRequested = false
    private var transcript: TextView? = null
    private var direct: dev.mufasaxz.freefall.control.LocalVoice? = null
    private var oneShot: Replies? = null
    private var spokenTurn = false

    private fun prepareSpeech() {
        if (sky.session?.listening != true && oneShot == null)
            oneShot = Replies(sky).also { it.start() }
        oneShot?.stop()
    }

    internal fun endSpeech() {
        spokenTurn = false
        narration?.let(main::removeCallbacks)
        narration = null
        oneShot?.stop()
    }

    internal fun answerVoice(text: String, allowCloud: Boolean = false, phrase: String? = null) {
        if (spokenTurn && sky.ui === this && sky.unlocked) {
            spokenTurn = false
            oneShot?.say(text, allowCloud, phrase)
        }
    }

    private var modelRequest: dev.mufasaxz.freefall.control.HomeRequest? = null
    private var chat: ChatPane? = null
    internal var chatTurn = 0
        private set

    internal val canChat
        get() = page == "home" && attachment == null && sky.ui === this && sky.unlocked

    internal val canDraw
        get() = canChat || (page == "sketch" && sky.ui === this && sky.unlocked)

    internal val chatting
        get() = chat != null

    /** The connected model is still working on the latest request. */
    internal val answering
        get() = replying || modelRequest?.busy == true

    internal var confirming = false
        private set

    internal val replying
        get() = chat?.session?.busy == true || lookupClient != null

    private fun playAnswer(words: String, cloud: Boolean) {
        if (!sky.unlocked || sky.ui !== this) return
        if (sky.session?.listening == true) sky.session?.talk(words, cloud)
        else {
            prepareSpeech()
            oneShot?.say(words, cloud)
        }
    }

    private var lookupClient: HomeLookup? = null
    private var lookupJob: kotlinx.coroutines.Job? = null
    private var stageTitle: String? = null
    private var stageDetail: String? = null

    private fun hideThread(working: Boolean) {
        val pane = chat ?: return
        pane.visibility = if (working) View.GONE else View.VISIBLE
        for (i in 1 until content.indexOfChild(composer)) {
            val child = content.getChildAt(i)
            child.visibility =
                if (!working || child === transcript || child === connectShortcut || child === caption)
                    View.GONE
                else View.VISIBLE
        }
        arrange()
        backdrop.show(if (working) Backdrop.Stage.HOME else Backdrop.Stage.CHAT)
    }

    private fun endLookup() {
        if (lookupClient == null) return
        lookupClient?.cancel()
        lookupClient = null
        lookupJob?.cancel()
        lookupJob = null
        stageTitle = null
        stageDetail = null
        hideThread(false)
        if (page == "home" && attachment == null && requestPage == null)
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        refresh()
    }

    internal fun lookup(question: String, topic: Research, photo: Bitmap? = null) {
        if (!canChat) return
        endLookup()
        val task = HomeLookup(Market(Regions.selected(sky)))
        lookupClient = task
        chatTurn++
        val turn = chatTurn
        sky.recent.forget()
        hideThread(true)
        if (photo != null) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lookupJob =
            lifecycleScope.launch {
                val result =
                    try {
                        task.search(topic, photo) { title, detail ->
                            if (lookupClient === task) {
                                stageTitle = title
                                stageDetail = detail
                                refresh()
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        return@launch
                    } catch (_: Exception) {
                        SearchResult(
                            "I couldn’t finish that search. Try the product name or a closer crop."
                        )
                    }
                if (lookupClient !== task) return@launch
                if (turn != chatTurn || !canChat) {
                    endLookup()
                    return@launch
                }
                lookupJob = null
                endLookup()
                val pane = beginChat(question) ?: return@launch
                pane.finish(result.summary)
                pane.sources(result)
                sky.recent.text(result.shareText(), prices = result.prices)
                refresh()
            }
    }

    private fun beginChat(question: String): ChatPane? {
        if (!canChat) return null
        val hero = art ?: return null
        val row = composer ?: return null
        hero.endPlay()
        heard("")
        sky.status = ""
        spokenTurn = false
        chatTurn++
        val pane =
            chat
                ?: ChatPane(
                        this,
                        hero.top + hero.height * .504f,
                        minOf(hero.width * .51f, hero.height * .81f),
                        {
                            endSpeech()
                            sky.session?.silence()
                            closeChat()
                        },
                        { playAnswer(it, ChatIntent.safe(it)) },
                    )
                    .also { pane ->
                        chat = pane
                        for (i in 0 until content.indexOfChild(row)) content.getChildAt(i).apply {
                            animate().cancel()
                            alpha = 1f
                            translationY = 0f
                            visibility = View.GONE
                        }
                        content.addView(pane, 0, LinearLayout.LayoutParams(-1, 0, 1f))
                        scroll.scrollTo(0, 0)
                        backdrop.show(Backdrop.Stage.CHAT)
                        editor?.hint = sky.named("Message Blu")
                        arrange()
                    }
        sky.recent.forget()
        pane.append(question)
        return pane
    }

    internal fun chatWithBlu(question: String, spoken: Boolean = false) {
        val pane = beginChat(question) ?: return
        val turn = chatTurn
        pane.session.ask(lifecycleScope, question, spoken) { reply ->
            if (turn == chatTurn && pane === chat && canChat) {
                if (pane.session.shareableReply) sky.recent.text(reply)
                pane.finish(reply)
                if (spoken) playAnswer(reply, ChatIntent.safe(question) && ChatIntent.safe(reply))
                refresh()
            }
        }
        refresh()
    }

    internal fun closeChat() {
        val pane = chat ?: return
        pane.interrupt()
        pane.dispose()
        chat = null
        content.removeView(pane)
        backdrop.show(Backdrop.Stage.HOME)
        for (i in 0 until content.indexOfChild(composer)) {
            val child = content.getChildAt(i)
            child.visibility =
                if (child === transcript || child === caption) View.GONE else View.VISIBLE
        }
        arrange()
        if (attachment == null) editor?.hint = sky.named("Ask Blu anything")
        refresh()
    }

    private val font by lazy { resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans) }
    private val strong by lazy { Typeface.create(font, 590, false) }
    private var mic: ImageButton? = null
    private var setupVoice = false
    private var permissionLabel: TextView? = null
    private var voiceLabel: TextView? = null
    private var meter: MicMeter? = null
    private var headline: HomePrompt? = null
    private var caption: TextView? = null
    private var brandRow: View? = null
    private var stopPill: View? = null
    private var editor: EditText? = null
    private var composer: Composer? = null
    private val colors by lazy { palette() }
    private val fg
        get() = colors.fg

    private val muted
        get() = colors.muted

    private val accent
        get() = colors.accent

    private val night
        get() = colors.onAccent

    private val main = Handler(Looper.getMainLooper())
    private var afterPermission: (() -> Unit)? = null
    private val permissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            val action = afterPermission
            afterPermission = null
            action?.invoke()
            refresh()
        }
    private val scanner =
        registerForActivityResult(ScanContract()) { result ->
            result.contents?.let { raw ->
                if (page == "devices" && !nearbyTab && sky.unlocked)
                    withSession { if (page == "devices" && !nearbyTab) it.join(raw) }
            }
        }
    private var fileTarget: String? = null
    private var fileLease: String? = null
    private var shareId: String? = null
    private var fileApp: String? = null
    private var fileType = "*/*"
    private var fileRecipient: String? = null
    private var picking = false

    private var photo: Photo? = null
    private var picture: Picture? = null
    private var pickerZoom = 1
    private val pickPicture =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null && sky.unlocked) showPicture(uri, pickerZoom)
        }

    internal fun closePicture() {
        picture?.dismiss()
        picture = null
    }

    private fun showPicture(uri: android.net.Uri, zoom: Int) {
        closePicture()
        picture =
            Picture(this).apply {
                setOnDismissListener { if (picture === this) picture = null }
                show()
                load(uri, zoom)
            }
    }

    internal fun stopVideo() = photo?.stopVideo() == true

    internal fun shutter() = photo?.shutter() == true

    internal fun zoomPicture(zoom: Int): Boolean {
        photo?.let {
            it.zoom(zoom)
            return true
        }
        picture
            ?.takeIf { it.isShowing }
            ?.let {
                it.zoom(zoom)
                return true
            }
        return false
    }

    private var quick = false
    private var capturePending = false
    private var shareDialog: AlertDialog? = null
    private var reviewId = 0L

    fun stopCapture() {
        reviewId++
        capturePending = false
        photo?.close()
        shareDialog?.dismiss()
        shareDialog = null
    }

    val takingPhoto
        get() = photo != null || capturePending

    internal fun chooseText(peer: String, send: (String) -> Unit) {
        val field =
            EditText(this).apply {
                hint = "Paste or type a short note"
                isSaveEnabled = false
                filters = arrayOf(InputFilter.LengthFilter(512))
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                if (Build.VERSION.SDK_INT >= 30)
                    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
                imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
        val popup =
            AlertDialog.Builder(this)
                .setTitle("Share text with $peer?")
                .setMessage(
                    "Choose ordinary text only. Keep passwords and verification codes private."
                )
                .setView(field)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Review") { _, _ ->
                    val value = field.text.toString().trim()
                    if (sky.ui !== this || !sky.unlocked) return@setPositiveButton
                    if (value.isBlank() || !shareable(value))
                        return@setPositiveButton sky.show("Choose a short, non-sensitive note.")
                    confirm("Send to $peer?", value) { send(value) }
                }
                .create()
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.show()
        popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
    }

    internal fun clipboardText(): String? {
        if (sky.ui !== this || !hasWindowFocus() || !sky.unlocked) return null
        val clip = getSystemService(ClipboardManager::class.java).primaryClip ?: return null
        if (
            clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true ||
                clip.itemCount != 1
        )
            return null
        return clip.getItemAt(0).text?.toString()?.takeIf { it.length in 1..3500 && shareable(it) }
    }

    internal fun phoneAccess(list: List<String>, callback: (Boolean) -> Unit) {
        request(list) {
            lifecycleScope.launch {
                lifecycle.withResumed {
                    if (!isFinishing && sky.unlocked && sky.ui === this@Main)
                        callback(list.all(::granted))
                }
            }
        }
    }

    internal fun lookupMessageContact(name: String, complete: (String?) -> Unit) {
        request(listOf(READ_CONTACTS)) {
            if (!granted(READ_CONTACTS)) return@request complete(null)
            lifecycleScope.launch {
                val number =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching { contactNumber(contentResolver, name, sms = true) }.getOrNull()
                    }
                if (!isFinishing && !isDestroyed && sky.unlocked) complete(number)
            }
        }
    }

    internal fun resolveContact(name: String) {
        val task = sky.engine.task
        request(listOf(READ_CONTACTS)) {
            if (!granted(READ_CONTACTS))
                return@request sky.show(
                    "Contacts access is off. You can still search inside WhatsApp."
                )
            kotlin.concurrent.thread(name = "Freefall contact lookup") {
                val number = runCatching { contactNumber(contentResolver, name) }.getOrNull()
                runOnUiThread {
                    if (sky.engine.task !== task || sky.ui !== this || !sky.unlocked)
                        return@runOnUiThread
                    if (number == null)
                        return@runOnUiThread sky.show(
                            "I need one exact contact with a number including its country code."
                        )
                    confirm("Open $name in WhatsApp?", "Number ending in ${number.takeLast(4)}") {
                        if (sky.engine.task !== task || !sky.unlocked) return@confirm
                        val view =
                            Intent(
                                    Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://wa.me/$number"),
                                )
                                .setPackage(Apps.WA)
                        runCatching { startActivity(view) }
                            .onFailure { sky.show("WhatsApp couldn’t open the contact.") }
                    }
                }
            }
        }
    }

    private var afterBrightness: (() -> Unit)? = null
    private val brightnessResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val apply = afterBrightness
            afterBrightness = null
            apply?.invoke()
        }

    internal fun allowBrightness(next: () -> Unit) {
        afterBrightness = next
        sky.show("Allow Modify system settings, then go back to apply brightness.")
        runCatching { brightnessResult.launch(DeviceControls.brightnessPermission(sky)) }
            .onFailure {
                afterBrightness = null
                sky.show("Allow Modify system settings for Freefall in Android Settings.")
            }
    }

    private val wifiResult =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (!sky.unlocked || Build.VERSION.SDK_INT < 30) return@registerForActivityResult
            val code =
                result.data
                    ?.getIntegerArrayListExtra(Settings.EXTRA_WIFI_NETWORK_RESULT_LIST)
                    ?.singleOrNull()
            sky.show(
                when {
                    result.resultCode != RESULT_OK -> "Wi-Fi setup cancelled."
                    code == Settings.ADD_WIFI_RESULT_SUCCESS ->
                        "Network saved. Android will connect when available."
                    code == Settings.ADD_WIFI_RESULT_ALREADY_EXISTS -> "Network already saved."
                    else -> "Check the network details in Wi-Fi settings."
                }
            )
        }

    internal fun addNetwork(intent: Intent) {
        sky.show("Approve the network in Android.")
        runCatching { wifiResult.launch(intent) }
            .onFailure { sky.show("Use Android Wi-Fi settings to add this network.") }
    }

    internal fun bluetoothAccess(action: () -> Unit) {
        val permissions =
            if (Build.VERSION.SDK_INT >= 31) listOf(BLUETOOTH_CONNECT, BLUETOOTH_SCAN)
            else listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION)
        request(permissions) {
            if (permissions.all(::granted)) action()
            else sky.show("Nearby access is off. Choose a device in Android settings.")
        }
    }

    fun checkPicker() {
        sky.engine.resumeBluetooth(this)
        sky.engine.resumeRecipient(this)
        sky.gallery?.let { pending ->
            if (capturePending || !sky.unlocked || pending.started) return
            val mesh = sky.session?.mesh ?: return
            val name = mesh.peers.entries.singleOrNull { it.value === pending.link }?.key ?: return
            fun valid() =
                sky.gallery === pending &&
                    sky.unlocked &&
                    !sky.guide &&
                    mesh.peers[name] === pending.link &&
                    SystemClock.elapsedRealtime() - pending.requestTime in 0..180000L
            pending.started = true
            capturePending = true
            request(GalleryBatch.missingAccess(::granted)) {
                capturePending = false
                if (!valid()) return@request
                if (GalleryBatch.missingAccess(::granted).isNotEmpty()) {
                    sky.gallery = null
                    return@request sky.show("Allow photo access to share recent images.")
                }
                lifecycleScope.launch {
                    val count = pending.batch.count
                    sky.show("Finding $count recent photos…")
                    val images =
                        withContext(Dispatchers.IO) {
                            runCatching { GalleryBatch.latest(contentResolver, count) }
                                .getOrDefault(emptyList())
                        }
                    if (!valid()) return@launch
                    if (images.size != count) {
                        sky.gallery = null
                        return@launch sky.show(
                            "I can see ${images.size} of $count requested photos. Nothing sent."
                        )
                    }
                    fun next(i: Int) {
                        if (!valid()) return
                        if (i == count) {
                            sky.gallery = null
                            return sky.show("Saved $count photos on $name.")
                        }
                        mesh.files.send(
                            images[i],
                            mapOf(name to pending.link),
                            captureId = pending.id,
                            finished = { ok ->
                                if (ok) next(i + 1)
                                else if (valid()) {
                                    sky.gallery = null
                                    sky.show("$i of $count photos saved on $name.")
                                }
                            },
                        )
                    }
                    if (pending.id == null && sky.reviews)
                        confirmPhone(
                            pending.link,
                            "Send $count photos to $name?",
                            "Only the newest accessible photos will be sent.",
                            { sky.gallery = null },
                        ) {
                            next(0)
                        }
                    else next(0)
                }
            }
            return
        }
        sky.pendingView?.let { zoom ->
            sky.pendingView = null
            if (!sky.unlocked) return
            val uri = sky.lastPhoto
            if (uri != null) showPicture(uri, zoom)
            else {
                pickerZoom = zoom
                pickPicture.launch("image/*")
            }
            return
        }
        sky.pendingTorch?.let { on ->
            if (capturePending) return
            capturePending = true
            request(listOf(CAMERA)) {
                capturePending = false
                if (sky.pendingTorch != on) return@request
                sky.pendingTorch = null
                if (granted(CAMERA)) DeviceControls.torch(sky, on)
                else sky.show("Camera access is required for the flashlight.")
            }
            return
        }
        val pending = sky.picker ?: return
        val (target, type, app, capture, nearby) = pending
        sky.picker = null
        if (picking || !sky.unlocked) return
        quick = nearby
        if (capture) {
            closePicture()
            capturePending = true
            request(listOf(CAMERA)) {
                if (!capturePending) return@request
                capturePending = false
                if (!granted(CAMERA) || !sky.unlocked)
                    return@request sky.show("Camera access required.")
                val link = pending.source
                fun connected() =
                    link == null || sky.session?.mesh?.peers?.values?.any { it === link } == true
                if (!connected()) return@request sky.show("The requesting phone disconnected.")
                val task =
                    Photo(
                        this,
                        ::connected,
                        pending.selfie,
                        pending.zoom,
                        pending.previewOnly,
                        pending.videoSeconds,
                    ) { uri, reason ->
                        photo = null
                        if (pending.videoSeconds > 0) {
                            if (sky.unlocked && sky.ui === this) sky.show(reason)
                        } else if (uri != null && sky.unlocked && sky.ui === this) {
                            if (link == null) sky.lastPhoto = uri
                            else if (
                                connected() &&
                                    pending.captureId != null &&
                                    target == null &&
                                    app == null
                            )
                                sky.session?.mesh?.history?.captured(link, pending.captureId, uri)
                            sky.engine.task?.apply {
                                lastCapturedPhoto = uri
                                remember("CameraX", "Saved to MediaStore", true)
                            }
                            when {
                                !connected() ->
                                    sky.show("Photo saved. The requesting phone disconnected.")
                                app != null || target != null -> reviewCapture(uri, pending)
                                pending.openAfter -> {
                                    sky.show("Photo saved to Pictures.")
                                    showPicture(uri, pending.viewZoom)
                                }
                                nearby -> quickShare(uri)
                                else -> sky.speak("Photo saved to Pictures.")
                            }
                        } else sky.show(reason)
                    }
                photo = task
                task.start()
            }
            return
        }
        fileApp = app
        fileType = type
        fileRecipient = pending.recipient
        fileTarget = target
        fileLease = target?.let { sky.session?.mesh?.peers?.get(it)?.lease }
        shareId = pending.shareId
        picking = true
        runCatching {
                files.launch(arrayOf(type))
            }
            .onFailure {
                picking = false
                sky.show("No file picker available.")
            }
    }

    private fun shareTo(uri: android.net.Uri, pkg: String, name: String?, type: String) {
        if (!sky.unlocked || sky.ui !== this) return
        runCatching { startActivity(attachment(this, uri, type).setPackage(pkg)) }
            .onSuccess {
                if (name != null && (pkg in SocialApps.chats || pkg in SocialApps.profiles))
                    sky.engine.selectShareTarget(pkg, name, type == "image/*")
            }
            .onFailure { sky.show("This app couldn’t open the selected attachment.") }
    }

    internal fun reviewCapture(uri: android.net.Uri, request: Sky.Picker) {
        val id = ++reviewId
        val app = request.app
        val peer = request.target
        val label =
            if (app == null) peer
            else
                runCatching {
                        packageManager
                            .getApplicationLabel(packageManager.getApplicationInfo(app, 0))
                            .toString()
                    }
                    .getOrNull()
        if (label == null) return sky.show("Sharing destination unavailable.")
        if (
            !sky.reviews &&
                peer != null &&
                request.source != null &&
                sky.session?.mesh?.peers?.get(peer) === request.source
        ) {
            sky.session
                ?.mesh
                ?.files
                ?.send(uri, mapOf(peer to request.source), captureId = request.captureId)
            return
        }
        if (
            !sky.reviews &&
                app != null &&
                !request.recipient.isNullOrBlank() &&
                request.source == null &&
                FollowUp.validName(request.recipient)
        ) {
            shareTo(uri, app, request.recipient, "image/*")
            return
        }
        sky.show("Preparing photo for review…")
        kotlin.concurrent.thread(name = "Preview captured photo") {
            val bitmap =
                runCatching {
                        ImageDecoder.decodeBitmap(
                            ImageDecoder.createSource(contentResolver, uri)
                        ) { decoder, info, _ ->
                            decoder.setTargetSampleSize(
                                maxOf(1, maxOf(info.size.width, info.size.height) / 600)
                            )
                        }
                    }
                    .getOrNull()
            runOnUiThread {
                if (
                    isFinishing || isDestroyed || !sky.unlocked || sky.ui !== this || id != reviewId
                )
                    return@runOnUiThread
                if (bitmap == null)
                    return@runOnUiThread sky.show("Preview unavailable, so sharing stopped.")
                val preview =
                    ImageView(this).apply {
                        setImageBitmap(bitmap)
                        adjustViewBounds = true
                        maxHeight = dp(300)
                    }
                val detail =
                    if (peer != null) "Send this photo over your paired local connection?"
                    else
                        "Choose ${request.recipient?:"the recipient"} in $label and check the chat before sending."
                val popup =
                    AlertDialog.Builder(this)
                        .setTitle(
                            if (peer != null) "Send photo to $label?" else "Share photo via $label?"
                        )
                        .setMessage(detail)
                        .setView(preview)
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton(if (peer != null) "Send" else "Continue") { _, _ ->
                            if (id != reviewId || !sky.unlocked || sky.ui !== this)
                                return@setPositiveButton
                            val mesh = sky.session?.mesh
                            if (
                                request.source != null &&
                                    mesh?.peers?.values?.any { it === request.source } != true
                            )
                                return@setPositiveButton sky.show("The paired phone disconnected.")
                            if (
                                peer != null && mesh != null && mesh.peers[peer] === request.source
                            ) {
                                mesh.sendFile(peer, uri)
                            } else if (app != null) {
                                shareTo(uri, app, request.recipient, "image/*")
                            }
                        }
                        .create()
                shareDialog = popup
                popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                popup.show()
                popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
                sky.show(
                    if (request.capture) "Photo saved to Pictures."
                    else "Review the selected image."
                )
            }
        }
    }

    private fun quickShare(uri: android.net.Uri) {
        val send = attachment(this, uri, "*/*")
        val name =
            runCatching {
                    val key = android.provider.OpenableColumns.DISPLAY_NAME
                    contentResolver.query(uri, arrayOf(key), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }
                .getOrNull() ?: "Selected file"
        val activity =
            packageManager
                .queryIntentActivities(send, 0)
                .map { it.activityInfo }
                .singleOrNull {
                    it.packageName == "com.google.android.gms" &&
                        it.exported &&
                        it.name.contains("nearby.sharing") &&
                        it.loadLabel(packageManager).toString().equals("Quick Share", true)
                }
        val destination =
            if (activity == null) Intent.createChooser(send, "Choose Quick Share")
            else send.setClassName(activity.packageName, activity.name)
        val popup =
            AlertDialog.Builder(this)
                .setTitle("Share with Quick Share?")
                .setMessage("$name\n\nChoose the receiving device on the next screen.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Continue") { _, _ ->
                    if (sky.unlocked && sky.ui === this)
                        runCatching { startActivity(destination) }
                            .onFailure { sky.show("Sharing unavailable.") }
                }
                .create()
        shareDialog = popup
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.show()
        popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
    }

    private val filePicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && sky.unlocked) sky.engine.desk.picked(uri)
        }

    private val files =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            picking = false
            val id = shareId
            shareId = null
            if (id != null) return@registerForActivityResult sky.engine.picked(id, uri)
            if (sky.unlocked && uri != null) {
                if (quick) return@registerForActivityResult quickShare(uri)
                val target = fileTarget
                if (target == null) {
                    val pkg = fileApp
                    if (pkg != null && fileType == "image/*")
                        reviewCapture(
                            uri,
                            Sky.Picker(null, fileType, pkg, recipient = fileRecipient),
                        )
                    else if (pkg != null) {
                        val appLabel =
                            runCatching {
                                    packageManager.getApplicationLabel(
                                        packageManager.getApplicationInfo(pkg, 0)
                                    )
                                }
                                .getOrNull()
                                ?: return@registerForActivityResult sky.show(
                                    "The destination app isn’t available."
                                )
                        val name = fileRecipient
                        confirm(
                            "Share via $appLabel?",
                            "Check the file and ${name ?: "the recipient"} before sending.",
                        ) {
                            shareTo(uri, pkg, name, fileType)
                        }
                    } else
                        startActivity(
                            Intent.createChooser(attachment(this, uri, fileType), "Share using")
                        )
                } else
                    confirm(
                        "Send file?",
                        "Transfer the selected file to $target over the local link.",
                    ) {
                        val mesh = sky.session?.mesh
                        if (fileLease != null && mesh?.peers?.get(target)?.lease == fileLease)
                            mesh?.sendFile(target, uri)
                        else sky.show("Phone connection changed. Choose the file again.")
                    }
            }
        }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun request(list: List<String>, next: () -> Unit) {
        val missing = list.filterNot { granted(it) }
        if (missing.isEmpty()) next()
        else {
            afterPermission = next
            permissions.launch(missing.toTypedArray())
        }
    }

    private fun nearbyPermissions() = buildList {
        if (Build.VERSION.SDK_INT >= 31)
            addAll(listOf(BLUETOOTH_ADVERTISE, BLUETOOTH_CONNECT, BLUETOOTH_SCAN))
        if (Build.VERSION.SDK_INT >= 33) add(NEARBY_WIFI_DEVICES)
        else addAll(listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
    }

    private fun canNearby() = nearbyPermissions().all(::granted)

    private fun notifications() =
        if (Build.VERSION.SDK_INT >= 33) listOf(POST_NOTIFICATIONS) else emptyList()

    private fun voice(invoke: Boolean = false) {
        if (sky.session?.ready == true) {
            if (invoke) sky.session?.invokeVoice()
            return
        }
        request(listOf(RECORD_AUDIO) + notifications()) {
            if (granted(RECORD_AUDIO)) {
                prefs.edit().putBoolean("handsFree", true).apply()
                startForegroundService(
                    Intent(this, Session::class.java).setAction(if (invoke) "invoke" else "voice")
                )
            } else sky.show("Allow microphone access in Settings to use voice.")
        }
    }

    private fun withSession(next: (Mesh) -> Unit) {
        if (sky.session != null) {
            next(sky.session!!.mesh)
            return
        }
        fun retryLink() {
            if (page != "devices" || isDestroyed) return
            pairingError = "Couldn’t start pairing. Keep Freefall open and try again."
            devicesChanged()
        }
        runCatching { startForegroundService(Intent(this, Session::class.java).setAction("local")) }
            .onFailure {
                return retryLink()
            }
        fun waitForStart(retry: Int) {
            if (page != "devices" || isDestroyed || !sky.unlocked) return
            val service = sky.session
            if (service != null) next(service.mesh)
            else if (retry > 0) main.postDelayed({ waitForStart(retry - 1) }, 100) else retryLink()
        }
        waitForStart(50)
    }

    private fun glass(radius: Int = 26, bright: Boolean = false): Drawable {
        val fill = if (bright) accent else colors.card
        val surface =
            GradientDrawable().apply {
                cornerRadius = dp(radius).toFloat()
                setColor(fill)
                if (!bright) setStroke(dp(1), (fg and 0xffffff) or 0x14000000)
            }
        return RippleDrawable(
            android.content.res.ColorStateList.valueOf((accent and 0xffffff) or 0x28000000),
            surface,
            null,
        )
    }

    private fun add(v: View, height: Int = -2, gap: Int = 12) {
        content.addView(
            v,
            LinearLayout.LayoutParams(-1, if (height >= 0) dp(height) else height).apply {
                topMargin = dp(gap)
            },
        )
    }

    private fun label(s: String, size: Int = 16, color: Int = fg, bold: Boolean = false) =
        TextView(this).apply {
            text = sky.named(s)
            textSize = size.toFloat()
            setTextColor(color)
            typeface = if (bold) strong else font
            includeFontPadding = false
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    private fun text(
        s: String,
        size: Int = 15,
        color: Int = muted,
        gap: Int = 10,
        bold: Boolean = false,
    ) = label(s, size, color, bold).also { add(it, gap = gap) }

    private fun tag(s: String) = text(s, 11, accent, 23, true).apply { letterSpacing = .15f }

    private fun title(s: String) = text(s, 34, fg, 12, true).apply { letterSpacing = -.035f }

    private fun button(s: String, primary: Boolean = false, click: () -> Unit): TextView {
        val v =
            label(s, 16, if (primary) night else fg, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(13), dp(14), dp(13))
                minHeight = dp(54)
                background = glass(28, primary)
                isFocusable = true
                setOnClickListener { click() }
            }
        add(v)
        return v
    }

    private fun field(hintText: String, initial: String = "", limit: Int = 80) =
        EditText(this).apply {
            setSingleLine()
            setTextColor(fg)
            textSize = 16f
            typeface = font
            hint = hintText
            setHintTextColor(muted)
            filters = arrayOf(InputFilter.LengthFilter(limit))
            setText(initial)
            background = glass(17)
            setPadding(dp(18), dp(12), dp(18), dp(12))
            minHeight = dp(56)
            add(this)
        }

    private fun nav(title: String, back: () -> Unit) {
        text("‹    $title", 16, accent, 2, true).apply {
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setOnClickListener { back() }
        }
    }

    private class RequestPage(
        val link: Mesh.Link?,
        val mode: Boolean,
        val overlay: View,
        val reject: () -> Unit,
    )

    private var requestPage: RequestPage? = null

    private fun hideRequest(notify: Boolean = false) {
        val entry = requestPage ?: return
        requestPage = null
        (entry.overlay.parent as? ViewGroup)?.removeView(entry.overlay)
        scroll.visibility = View.VISIBLE
        if (
            attachment == null &&
                page !in setOf("devices", "ai", "backup", "lesson", "muse", "router", "files", "similar")
        )
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (notify) entry.reject()
    }

    internal fun dismissPhone(link: Mesh.Link?) {
        val active = requestPage ?: return
        if (!active.mode && active.link === link) hideRequest()
    }

    internal fun confirmPhone(
        link: Mesh.Link?,
        title: String,
        body: String,
        reject: () -> Unit,
        accept: () -> Unit,
    ) = decision(link, title, body, reject, accept, false)

    private fun chooseMode() {
        decision(
            null,
            "How can I help?",
            "Choose who taps the screen.",
            {},
            { sky.engine.run("guide mode") },
            true,
        )
    }

    private fun decision(
        link: Mesh.Link?,
        title: String,
        body: String,
        reject: () -> Unit,
        accept: () -> Unit,
        mode: Boolean,
    ) {
        if (isFinishing || isDestroyed || !sky.unlocked || requestPage != null) return reject()
        val host = scroll.parent as? FrameLayout ?: return reject()
        currentFocus?.let {
            getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(it.windowToken, 0)
            it.clearFocus()
        }
        val sheet =
            ScrollView(this).apply {
                isFillViewport = true
                filterTouchesWhenObscured = true
            }
        val panel =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                val pad = maxOf(dp(23), (resources.displayMetrics.widthPixels - dp(490)) / 2)
                setPadding(pad, dp(30), pad, dp(30))
            }
        sheet.addView(panel)
        val entry = RequestPage(link, mode, sheet, reject)
        requestPage = entry
        fun finish(allow: Boolean) {
            if (requestPage !== entry) return
            val valid =
                sky.ui === this &&
                    sky.unlocked &&
                    (link == null || sky.session?.mesh?.peers?.containsValue(link) == true)
            hideRequest()
            if (allow && valid) accept()
            else if (mode && valid) sky.engine.run("drive mode") else reject()
        }
        panel.addView(
            BluIntro(this, false).apply {
                if (mode) lesson = 1
                else
                    work(
                        if (title.startsWith("Receive") || title.startsWith("Copy"))
                            ActivityArt.RECEIVE
                        else ActivityArt.PAIR
                    )
                isClickable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },
            -1,
            dp(if (resources.configuration.screenHeightDp > 600) 194 else 130),
        )
        panel.addView(
            label(title, 26, fg, true).apply {
                gravity = Gravity.CENTER
                accessibilityHeading()
            },
            -1,
            -2,
        )
        panel.addView(
            label(body, 16, muted).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(14), dp(10), dp(20))
                setLineSpacing(dp(3).toFloat(), 1f)
            },
            -1,
            -2,
        )
        for (allow in listOf(true, false)) {
            val text =
                if (mode) if (allow) "Guide me   ·   I’ll tap" else "Do it for me   ·   Blu taps"
                else if (allow) "Allow" else "Decline"
            val primary = if (mode) sky.guide == allow else allow
            panel.addView(
                label(text, 16, if (primary) night else fg, true).apply {
                    background = glass(26, primary)
                    gravity = Gravity.CENTER
                    minHeight = dp(55)
                    isFocusable = true
                    filterTouchesWhenObscured = true
                    setOnClickListener { finish(allow) }
                    if (!mode) tag = if (allow) "phone.allow" else "phone.decline"
                },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) },
            )
        }
        if (!mode) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        scroll.visibility = View.GONE
        host.addView(sheet, -1, -1)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            panel.alpha = if (mode) 0f else .85f
            panel.translationY = dp(if (mode) 16 else 5).toFloat()
            panel.animate().translationY(0f).alpha(1f).setDuration(if (mode) 285L else 150L).start()
        }
        if (!mode) main.postDelayed({ if (requestPage === entry) hideRequest(true) }, 40000L)
    }

    fun confirm(title: String, body: String, reject: () -> Unit = {}, accept: () -> Unit) {
        reviewDialog(title, body, reject, accept)
    }

    private fun reviewDialog(
        title: String,
        body: String,
        reject: () -> Unit,
        accept: () -> Unit,
    ): AlertDialog? {
        if (isFinishing || isDestroyed || !sky.unlocked) return null
        val popup =
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(body)
                .setNegativeButton("Cancel") { _, _ -> reject() }
                .setOnCancelListener { reject() }
                .setPositiveButton("Confirm") { _, _ -> if (sky.unlocked) accept() }
                .create()
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.setOnDismissListener { confirming = false }
        popup.show()
        confirming = true
        popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
        return popup
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(
            when (colors) {
                Palette.NIGHT, Palette.ULTRON -> R.style.SkyDark
                Palette.DAY -> R.style.SkyTheme
            }
        )
        super.onCreate(savedInstanceState)
        if (introduce) {
            introduce = false
            main.postDelayed(
                {
                    if (sky.ui === this && sky.unlocked) {
                        prepareSpeech()
                        spokenTurn = true
                        sky.generatedReply(Persona.of(sky.voice).hello)
                    }
                },
                500L,
            )
        }
        if (Build.VERSION.SDK_INT >= 31) {
            // Remember the chosen appearance for the next launch, before any app code runs.
            splashScreen.setSplashScreenTheme(
                if (colors.dark) R.style.SkyDark else R.style.SkyTheme
            )
            splashScreen.setOnExitAnimationListener { splash ->
                if (page == "welcome" && backdrop.seconds() < 1f) backdrop.restart()
                if (!android.animation.ValueAnimator.areAnimatorsEnabled()) splash.remove()
                else {
                    splash.iconView?.animate()?.scaleX(1.18f)?.scaleY(1.18f)?.setDuration(260)
                    splash.animate().alpha(0f).setDuration(260).withEndAction(splash::remove)
                }
            }
        }
        window.navigationBarColor = colors.base
        window.statusBarColor = colors.base
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.dark
            isAppearanceLightNavigationBars = !colors.dark
        }
        selectedCard =
            ProviderChoice.entries.getOrNull(savedInstanceState?.getInt("chosen", 0) ?: 0)
                ?: ProviderChoice.GEMINI
        awaitingChatGpt = savedInstanceState?.getBoolean("chatLogin") == true
        aiFromSettings = savedInstanceState?.getBoolean("aiFromSettings") == true
        selectedAI =
            if (savedInstanceState?.getBoolean("openAI") == true) CloudVoice.Provider.OPENAI
            else CloudVoice.Provider.GEMINI
        nearbyTab = savedInstanceState?.getBoolean("nearbyTab") == true
        setupVoice = savedInstanceState?.getBoolean("setupVoice") == true
        quick = savedInstanceState?.getBoolean("quick") == true
        fileType = savedInstanceState?.getString("mime") ?: "*/*"
        fileRecipient = savedInstanceState?.getString("recipient")
        fileApp = savedInstanceState?.getString("app")
        fileTarget = savedInstanceState?.getString("target")
        fileLease = savedInstanceState?.getString("fileLease")
        shareId = savedInstanceState?.getString("shareId")
        picking = savedInstanceState?.getBoolean("picking") == true
        scroll =
            ScrollView(this).apply {
                clipToPadding = false
                clipChildren = false
                setOnScrollChangeListener { view, _, y, _, _ ->
                    // Scrolled content stops below the status bar instead of passing under it.
                    view.clipBounds =
                        if (y > 0) android.graphics.Rect(0, view.paddingTop, view.width, view.height)
                        else null
                }
                isFillViewport = true
                isVerticalScrollBarEnabled = false
            }
        if (Build.VERSION.SDK_INT >= 30) {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            scroll.setOnApplyWindowInsetsListener { v, ins ->
                val p =
                    ins.getInsets(
                        WindowInsets.Type.systemBars() or
                            WindowInsets.Type.ime() or
                            WindowInsets.Type.displayCutout()
                    )
                v.setPadding(p.left, p.top, p.right, p.bottom)
                val keyboard = ins.isVisible(WindowInsets.Type.ime())
                if (keyboard != keyboardOpen) {
                    keyboardOpen = keyboard
                    v.post {
                        arrange()
                        refresh()
                    }
                }
                if (keyboard && editor?.hasFocus() == true) {
                    v.post { if (editor?.hasFocus() == true) scroll.fullScroll(View.FOCUS_DOWN) }
                }
                ins
            }
        }
        content =
            object : LinearLayout(this@Main) {
                    override fun dispatchDraw(canvas: Canvas) {
                        if (reveal.isNotEmpty()) {
                            val seconds = backdrop.seconds()
                            reveal.forEachIndexed { index, view ->
                                val u = Arrival.ease((seconds - REVEALS[index]) / .42f)
                                // The button brightens in place. Text sharpens.
                                if (index == REVEALS.lastIndex) view.alpha = u else view.focus(u)
                            }
                            if (seconds < REVEALS.last() + .5f) postInvalidateOnAnimation()
                            else reveal = emptyList()
                        }
                        super.dispatchDraw(canvas)
                    }
                }
                .apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        setContentView(
            FrameLayout(this).apply {
                backdrop = Backdrop(this@Main)
                addView(backdrop)
                addView(scroll)
            }
        )
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (requestPage != null) return hideRequest(true)
                    when (page) {
                        "home" ->
                            if (chatting) {
                                endSpeech()
                                sky.session?.silence()
                                closeChat()
                            } else moveTaskToBack(true)
                        "welcome" -> moveTaskToBack(true)
                        "tour" ->
                            if (tourStep > 0) {
                                tourStep--
                                showPage("tour")
                            } else endTour()
                        "backup" -> showPage("ai")
                        "ai",
                        "muse",
                        "router" -> showPage("providers")
                        "providers" -> showPage(if (onboarding) "controls" else aiParent())
                        "setup" -> showPage("welcome")
                        "controls" -> showPage("access")
                        "access" ->
                            showPage(if (prefs.getBoolean("setup", false)) "settings" else "setup")
                        "listening",
                        "android",
                        "names",
                        "help" -> showPage("settings")
                        else -> showPage("home")
                    }
                }
            },
        )
        tourStep = savedInstanceState?.getInt("tourStep") ?: 0
        val setup = prefs.getBoolean("setup", false)
        val requestedPage = startPage(intent)
        val initial =
            when {
                !setup -> "welcome"
                !prefs.getBoolean("metBlu9", false) && requestedPage == null -> "welcome"
                !prefs.contains("handsFree") -> "access"
                else -> requestedPage ?: "home"
            }
        showPage(savedInstanceState?.getString("page")?.takeUnless { it == "lesson" } ?: initial)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("chosen", selectedCard.ordinal)
        outState.putBoolean("chatLogin", awaitingChatGpt)
        outState.putBoolean("aiFromSettings", aiFromSettings)
        outState.putBoolean("openAI", selectedAI == CloudVoice.Provider.OPENAI)
        outState.putBoolean("nearbyTab", nearbyTab)
        outState.putBoolean("setupVoice", setupVoice)
        outState.putBoolean("quick", quick)
        outState.putString("app", fileApp)
        outState.putString("mime", fileType)
        outState.putString("recipient", fileRecipient)
        outState.putString("target", fileTarget)
        outState.putString("fileLease", fileLease)
        outState.putString("shareId", shareId)
        outState.putBoolean("picking", picking)
        outState.putString("page", page)
        outState.putInt("tourStep", tourStep)
    }

    private fun startPage(intent: Intent) =
        intent.getStringExtra("page")?.takeIf { it in setOf("home", "access", "devices", "help", "files", "tour") }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (startPage(intent) == "tour") tourStep = 0
        if (prefs.getBoolean("setup", false)) showPage(startPage(intent) ?: "home")
        if (sky.ui === this && hasWindowFocus()) checkPicker()
    }

    override fun onResume() {
        super.onResume()
        sky.ui = this
        sky.muse.sync()
        if (awaitingChatGpt) {
            awaitingChatGpt = false
            if (BluControl.accountName == "ChatGPT") connectedProvider()
        }
        if (Build.VERSION.SDK_INT >= 31 && floatRequested && page in setOf("home", "settings")) {
            floatRequested = false
            if (BluControl.connected && !BluControl.floating && sky.unlocked)
                BluControl.toggle(this)
        }
        sky.syncStatus()
        restoreVoice()
        if (page == "providers" && !onboarding) showPage("providers") else devicesChanged()
        sky.engine.resumeDrawing()
        sky.engine.desk.resumed()
        if (prefs.getBoolean("setup", false)) sky.engine.prepareModel(true)
        sky.prepareHearing()
        checkPicker()
    }

    private var startingVoice = false

    internal fun restoreVoice() {
        if (
            sky.ui !== this ||
                !prefs.getBoolean("handsFree", false) ||
                prefs.getBoolean("voiceStopped", false) ||
                !granted(RECORD_AUDIO) ||
                !sky.unlocked
        )
            return
        sky.session
            ?.takeIf { it.listening }
            ?.let {
                it.resumeListening()
                return
            }
        // Blu’s own explanation should not reach the microphone.
        if (startingVoice || page == "tour") return
        startingVoice = true
        runCatching { startForegroundService(Intent(this, Session::class.java).setAction("voice")) }
            .onFailure {
                startingVoice = false
                sky.show("Tap the mic to restart voice.")
            }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && sky.ui === this) restoreVoice()
    }

    override fun onPause() {
        hideRequest(true)
        startingVoice = false
        if (sky.ui === this) sky.engine.cancelInk()
        art?.endPlay()
        sky.drawing.leaveActivity()
        endSpeech()
        stopInput()
        example = null
        transcript?.text = ""
        transcript?.visibility = View.GONE
        photo?.close()
        if (sky.ui === this) sky.ui = null
        sky.syncStatus()
        super.onPause()
    }

    override fun onStop() {
        if (pairing != null) {
            stopPairing()
            if (page == "muse") showPage("muse")
        }
        sky.muse.stopWhenIdle()
        closeChat()
        if (attachment != null || loadingImage != null) clearAttachment()
        super.onStop()
    }

    override fun onDestroy() {
        stopPairing()
        closePicture()
        oneShot?.shutdown()
        oneShot = null
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    fun devicesChanged() {
        if (page == "devices") showPage("devices") else refresh()
    }

    internal fun signal(event: PhoneSignal?) {
        if (page == "home") art?.signal(event)
    }

    fun refresh() {
        val session = sky.session
        if (session != null) startingVoice = false
        connectShortcut?.visibility =
            if (chatting || sky.muse.preferred || BluControl.modelName != null) View.GONE
            else View.VISIBLE
        val download = sky.downloads.current
        val painting = sky.engine.sketching || sky.status == "Drawing…"
        val scene =
            when {
                stageTitle != null ->
                    if (SHOPPING.containsMatchIn("$stageTitle $stageDetail")) ActivityArt.SHOP
                    else ActivityArt.LOOK
                sky.fileArt != null -> sky.fileArt
                painting -> ActivityArt.PAINT
                download != null -> ActivityArt.DOWNLOAD
                else -> null
            }
        val preparing = scene == ActivityArt.DOWNLOAD
        if (page == "home") {
            art?.work(scene, sky.fileCopies, download?.percent ?: -1)
            if (preparing) art?.contentDescription = download?.description
        }
        if (page == "listening") {
            art?.visibility = if (download == null) View.GONE else View.VISIBLE
            art?.work(
                if (download == null) null else ActivityArt.DOWNLOAD,
                progress = download?.percent ?: -1,
            )
            art?.contentDescription = download?.description
        }
        transferArt?.apply {
            visibility = if (sky.fileArt != null) View.VISIBLE else View.GONE
            work(sky.fileArt, sky.fileCopies)
        }
        val ready = session?.ready == true
        val live = session?.listening == true
        val talking = direct?.isListening == true || voiceTap != null || sky.live?.working == false
        val active =
            sky.active || talking || modelRequest?.busy == true || sky.engine.sketching || replying
        val thinking =
            sky.engine.sketching ||
                modelRequest?.busy == true ||
                voiceTap?.transcribing == true ||
                sky.status == "Understanding…" ||
                sky.status == "Thinking on this phone…" ||
                sky.status == "Drawing…" ||
                sky.status == "Looking up a public answer…"
        val waiting = !thinking && (talking || sky.active && sky.status == "Listening…")
        chat?.listening(if (talking || sky.active && sky.status.isNotBlank()) sky.status else null)
        val acting = sky.engine.navigating && !thinking && !waiting
        art?.performing = acting
        art?.live = !acting && sky.phoneSignal == null && !thinking && (talking || sky.active)
        art?.thinking = thinking
        if (Build.VERSION.SDK_INT >= 31)
            floatLabel?.text =
                if (BluControl.floating) "On  ·  Tap to hide Blu" else "Show Blu over other apps"
        val prompt =
            when {
                stageTitle != null -> stageTitle!!
                preparing -> if (download?.ready == true) "Ready!" else "Getting ready…"
                painting -> "Painting…"
                sky.fileArt == ActivityArt.RECEIVE -> "Receiving"
                sky.fileArt == ActivityArt.SEND -> "Sharing"
                thinking -> "Thinking…"
                sky.transfer != null -> "On ${sky.transfer?.name}"
                acting -> "Working…"
                example != null && !waiting -> if (sky.guide) "Guide mode" else "Do it for me"
                waiting -> "Listening…"
                ready -> "Say “Hey ${sky.wake}”"
                live -> "Getting ready…"
                else -> "What can I\nhelp with?"
            }
        val hears =
            page == "home" && !chatting && !acting && (waiting || talking && !thinking)
        arrange(hears)
        val heardSoFar = sky.status.takeIf { hears && it != "Listening…" && it.isNotBlank() }
        headline?.say(
            if (hears) heardSoFar ?: "What would you like to do?" else prompt,
            live = hears,
        )
        headline?.alpha = if (hears && heardSoFar == null) .55f else 1f
        status?.text =
            when {
                page != "home" -> sky.status
                stageDetail != null -> stageDetail
                preparing -> download?.label
                sky.engine.sketching || voiceTap?.transcribing == true -> ""
                hears -> ""
                sky.transfer != null -> sky.transfer?.detail
                sky.status.isNotEmpty() -> sky.status
                ready && sky.screen == null && !Settings.canDrawOverlays(this) ->
                    "Tap here to enable the listening wave over other apps."
                ready && Commands.isDefaultWake(sky.wake) -> "You can also say “Hey Blu”."
                ready -> "I’m here, even in other apps."
                else -> ""
            }
        if (page == "home" && !chatting)
            status?.visibility =
                if (status?.text.isNullOrBlank() || keyboardOpen && sky.status.isBlank()) View.GONE
                else View.VISIBLE
        permissionLabel?.text =
            if (sky.screen != null) "Screen assistance is on" else "Open Accessibility settings"
        meter?.refresh()
        voiceLabel?.text = if (live) "End session" else "Enable hands-free voice"
        modeLabel?.apply {
            // The tour stays one tap away until it has been watched to the end.
            text = if (sky.guide) "Guiding" else "Guide"
            contentDescription = if (sky.guide) "Guide mode is on" else "Watch Blu’s guide"
            visibility =
                if (sky.guide || !prefs.getBoolean("tourDone", false)) View.VISIBLE else View.GONE
        }
        val send = !editor?.text.isNullOrBlank()
        composer?.active = send
        mic?.setImageResource(
            if (send) R.drawable.send else if (active) R.drawable.pause else R.drawable.mic
        )
        mic?.contentDescription =
            if (send) "Send request" else if (active) "Pause" else "Microphone"
    }

    internal fun keepSketch() {
        if (page == "sketch" && sky.unlocked && !streamingInk) sky.recent.drawing(sheet?.snapshot())
    }

    private var keyboardOpen = false

    /** Fits the request box and headings to the current state of Home. */
    private fun arrange(listening: Boolean = composer?.mode == Composer.Mode.LISTEN) {
        val box = composer ?: return
        val hears = listening && !chatting
        val roomy = resources.configuration.screenHeightDp >= 620
        phonesPill?.visibility =
            when {
                chatting || attachment != null || keyboardOpen -> View.GONE
                hears -> View.INVISIBLE
                else -> View.VISIBLE
            }
        box.change(if (hears) Composer.Mode.LISTEN else Composer.Mode.ROW)
        if (chatting) return
        connectShortcut?.let { if (it.visibility == View.VISIBLE) it.dissolve(!hears) }
        backdrop.show(if (hears) Backdrop.Stage.LISTEN else Backdrop.Stage.HOME)
        // One leaves before the other arrives, since they share the same place.
        brandRow?.dissolve(!hears, if (hears) 0L else 170L)
        stopPill?.dissolve(hears, if (hears) 170L else 0L)
        caption?.visibility = if (hears) View.VISIBLE else View.GONE
        headline?.apply {
            val center = hears || resources.configuration.screenWidthDp >= 600
            gravity = if (center) Gravity.CENTER_HORIZONTAL else Gravity.START
            val size =
                when {
                    !roomy -> 29f
                    hears -> 28f
                    else -> 38f
                }
            if (textSize != size * resources.displayMetrics.scaledDensity) textSize = size
        }
        status?.gravity = headline?.gravity ?: Gravity.START
    }

    private fun showPage(next: String) {
        endLookup()
        if (next == "home") keepSketch()
        if (next == "sketch") sky.recent.forget()
        if (next != "lesson") lesson = null
        board = null
        teacher = null
        if (next != "sketch") {
            sky.engine.cancelInk()
            customInk = null
            customPath = null
            streamingInk = false
            tracedPicture = null
            sketchModes = null
        }
        closeChat()
        if (page == "muse") stopPairing()
        if (
            next == "providers" && page !in setOf("", "ai", "backup", "router", "muse", "providers")
        ) {
            aiFromSettings = page == "settings"
            selectedCard =
                ProviderChoice.entries.firstOrNull(::connectedTo) ?: ProviderChoice.GEMINI
        }
        val deviceUpdate = page == "devices" && next == "devices"
        if (page == "devices" && next != "devices") {
            sky.session?.mesh?.cancelPairing(notify = false)
            pairingError = ""
        }
        sky.drawing.leaveActivity()
        endSpeech()
        stopInput()
        clearAttachment()
        phonesPill = null
        val chosen = page == next && next == "setup"
        val before = art.takeIf { chosen }
        settled = chosen
        page = next
        val intro = next == "welcome"
        reveal = emptyList()
        content.clipChildren = !intro && next != "home"
        content.clipToPadding = next != "home"
        backdrop.intro = intro
        backdrop.home = next == "home"
        val drawingPage = next == "sketch"
        val surface = if (intro || drawingPage) Color.BLACK else colors.base
        scroll.setBackgroundColor(if (drawingPage) Color.BLACK else Color.TRANSPARENT)
        val span = resources.configuration.screenWidthDp
        val margin =
            if (drawingPage) dp(8)
            else maxOf(dp(18), (dp(span) - dp(if (span >= 700) 690 else 558)) / 2)
        content.setPadding(margin, dp(12), margin, dp(18))
        window.statusBarColor = surface
        window.navigationBarColor = surface
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !intro && !drawingPage && !colors.dark
            isAppearanceLightNavigationBars = !intro && !drawingPage && !colors.dark
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (
            requestPage != null ||
                (drawingPage && tracedPicture != null) ||
                next in setOf("devices", "ai", "backup", "lesson", "muse", "router", "files", "similar")
        )
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        content.removeAllViews()
        art = null
        transferArt = null
        connectShortcut = null
        modeLabel = null
        example = null
        floatLabel = null
        transcript = null
        sheet = null
        saveDrawing = null
        status = null
        permissionLabel = null
        voiceLabel = null
        meter = null
        mic = null
        editor = null
        composer = null
        headline = null
        caption = null
        brandRow = null
        stopPill = null
        if (next == "home" && prefs.getBoolean("setup", false)) sky.engine.prepareModel(true)
        when (next) {
            "welcome" -> welcome()
            "setup" -> languageStep()
            "access" -> voiceStep()
            "controls" -> controlsStep()
            "names" -> {
                nav("Settings") { showPage("settings") }
                title("Names")
                tag("WAKE NAME")
                val wake = field("Try Nova", sky.wake, 28)
                text("Try “Blu” or keep “Freefall” to use both “Hey Blu” and “Hey Freefall”.")
                tag("THIS PHONE")
                val name = field("Name this phone", sky.savedName, 24)
                text("Give each phone a different name, like Main Phone or Second Phone.")
                button("Save changes", true) {
                    val n = Commands.device(name.text.toString())
                    val w = wake.text.toString().trim()
                    if (
                        w.length < 2 ||
                            !w.matches(Regex("[a-zA-Z]+( [a-zA-Z]+)?")) ||
                            Commands.clean(w) in Commands.stop
                    )
                        wake.error = "Choose a different name"
                    else if (n.length < 2) name.error = "Use a short device name"
                    else {
                        if (n != sky.savedName && sky.session != null)
                            sky.session?.mesh?.peers?.keys?.toList()?.forEach {
                                sky.session?.mesh?.disconnect(it)
                            }
                        prefs.edit().putString("name", n).putString("wake", w).apply()
                        getSystemService(InputMethodManager::class.java)
                            .hideSoftInputFromWindow(wake.windowToken, 0)
                        sky.session?.reloadName()
                        sky.session?.notification()
                        showPage("settings")
                    }
                }
            }
            "providers" -> chooseProvider()
            "muse" -> museSetup()
            "router" -> routerSetup()
            "ai",
            "backup" -> aiSetup()
            "devices" -> devices()
            "help" -> help()
            "tour" -> tour()
            "sketch" -> sketchPage()
            "files" -> filesPage()
            "similar" -> similarPage()
            "lesson" -> lessonPage()
            "listening",
            "android",
            "settings" -> settings()
            else -> home()
        }
        refresh()
        scroll.scrollTo(0, 0)
        content.animate().cancel()
        if (before != null) art?.carryOn(before)
        if (deviceUpdate || chosen || intro || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            content.alpha = 1f
            content.translationY = 0f
            return
        }
        if (next == "home" || next in setOf("setup", "access", "controls", "providers")) {
            content.alpha = 1f
            content.translationY = 0f
            var order = 0
            for (i in 0 until content.childCount) {
                val item = content.getChildAt(i)
                if (
                    item is Space ||
                        item is BluIntro ||
                        item is HomePrompt ||
                        item is Composer ||
                        item.visibility == View.GONE
                )
                    continue
                val delay = if (next == "home" && i > 0) 450L + order * 85L else 48L * order
                order++
                item.alpha = 0f
                item.translationY = dp(if (i == 0) -6 else 15).toFloat()
                item
                    .animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(delay)
                    .setDuration(460)
                    .setInterpolator(android.view.animation.PathInterpolator(.16f, 1f, .3f, 1f))
                    .start()
            }
            return
        }
        content.translationY = dp(12).toFloat()
        content.alpha = .18f
        content
            .animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(330)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    private var narration: Runnable? = null
    private var guidance = ""
    private var lastNarrated = ""

    private fun narrate(words: String, delay: Long) {
        guidance = words
        if (
            !prefs.getBoolean("setupSpeech", true) ||
                lastNarrated == page ||
                getSystemService(android.view.accessibility.AccessibilityManager::class.java)
                    ?.isTouchExplorationEnabled == true
        )
            return
        val stage = page
        val next = Runnable {
            if (
                page == stage &&
                    sky.ui === this &&
                    sky.unlocked &&
                    prefs.getBoolean("setupSpeech", true)
            ) {
                lastNarrated = page
                prepareSpeech()
                oneShot?.say(words, allowCloud = true)
            }
        }
        narration = next
        main.postDelayed(next, delay)
    }

    private fun narrationControl(color: Int) =
        label("", 13, color, true).apply {
            gravity = Gravity.CENTER
            minHeight = dp(48)
            isFocusable = true
            setPadding(dp(10), 0, dp(10), 0)
            fun state() {
                val enabled = prefs.getBoolean("setupSpeech", true)
                text = if (enabled) "Mute" else sky.named("Hear Blu")
                contentDescription = if (enabled) "Mute setup narration" else "Hear setup narration"
            }
            state()
            setOnClickListener {
                val enabled = !prefs.getBoolean("setupSpeech", true)
                prefs.edit().putBoolean("setupSpeech", enabled).apply()
                state()
                endSpeech()
                if (enabled) {
                    lastNarrated = ""
                    narrate(guidance, 0L)
                }
            }
        }

    private fun tickleLine(words: String) {
        if (
            sky.ui !== this ||
                !sky.unlocked ||
                sky.active ||
                sky.engine.working ||
                voiceTap != null ||
                direct?.isListening == true ||
                modelRequest?.busy == true ||
                !prefs.getBoolean("setupSpeech", true) ||
                getSystemService(android.view.accessibility.AccessibilityManager::class.java)
                    ?.isTouchExplorationEnabled == true
        )
            return
        narration?.let(main::removeCallbacks)
        narration = null
        val session = sky.session
        if (session?.listening == true) session.talk(words)
        else {
            prepareSpeech()
            oneShot?.say(words)
        }
    }

    private fun welcome() {
        val known = prefs.getBoolean("setup", false)
        val white = Color.WHITE
        val soft = 0xffc4bfd3.toInt()
        val bot = BluIntro(this).apply { onReaction = ::tickleLine; activityTalks = { oneShot?.speaking == true } }
        art = bot
        content.addView(
            narrationControl(white),
            LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END },
        )
        content.addView(bot, LinearLayout.LayoutParams(-1, dp(245), 1f))
        narrate("Welcome to FreeFall. I’m Blu.", 2030L)
        val title = center("Meet Blu", 27, white, true)
        val subtitle = center("Open a chat, share a photo or draw something. Just ask.", 16, soft)
        space()
        val note = center("You choose when to enable the microphone and screen access.", 13, soft)
        val next =
            button("Continue", true) {
                prefs.edit().putBoolean("metBlu9", true).apply()
                showPage(
                    when {
                        !known -> "setup"
                        !prefs.contains("handsFree") -> "access"
                        else -> "home"
                    }
                )
            }
        next.setTextColor(0xff100e17.toInt())
        next.background =
            RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x443879cf),
                GradientDrawable().apply {
                    setColor(white)
                    cornerRadius = dp(30).toFloat()
                },
                null,
            )
        // Use the same frame clock for the background, launch and text reveals.
        bot.timeline = backdrop::seconds
        reveal = listOf(title, subtitle, note, next)
    }

    /** Only ask for access after the matching feature has been chosen. */
    private var settled = false

    private fun step(index: Int, heading: String, body: String, back: String) {
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(
            label("‹   Back", 16, accent, true).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                isFocusable = true
                setOnClickListener { showPage(back) }
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        bar.addView(narrationControl(accent))
        bar.addView(label("Step ${index + 1} of 4", 14, muted, true))
        add(bar, gap = 0)
        val progress = LinearLayout(this)
        repeat(4) { i ->
            progress.addView(
                View(this).apply {
                    background =
                        GradientDrawable().apply {
                            cornerRadius = dp(3).toFloat()
                            setColor(if (i <= index) accent else this@Main.colors.halo)
                        }
                    if (i == index && !settled && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                        pivotX = 0f
                        scaleX = .04f
                        animate()
                            .scaleX(1f)
                            .setDuration(640L)
                            .setStartDelay(120L)
                            .setInterpolator(
                                android.view.animation.PathInterpolator(.2f, .8f, .24f, 1f)
                            )
                            .start()
                    }
                },
                LinearLayout.LayoutParams(0, dp(4), 1f).apply { if (i > 0) marginStart = dp(6) },
            )
        }
        add(progress, gap = 6)
        if (index == 3) {
            narrate(
                "Choose one service for me to use. You can connect another later in Settings.",
                460L,
            )
            space()
            center(heading, 30, fg, true).accessibilityHeading()
            center(body, 16, muted)
            return
        }
        val hint =
            when (index) {
                0 -> "Where do you live?"
                1 -> "Talk or type. You decide."
                else -> "Want help in other apps?"
            }
        narrate(
            when (index) {
                0 ->
                    "Tell me where you live, so I can understand your accent and show local prices."
                1 -> "Talk or type. To wake me by voice, turn on hands-free."
                else ->
                    "Screen assistance lets me read and tap controls when you ask. You can skip it or watch the setup guide."
            },
            610L,
        )
        content.addView(
            BluIntro(this, false).apply {
                onReaction = ::tickleLine
                activityTalks = { oneShot?.speaking == true }
                this@Main.art = this
                lesson = index + 1
                tip = hint
                contentDescription = hint
            },
            LinearLayout.LayoutParams(-1, dp(178), .5f).apply { topMargin = dp(12) },
        )
        center(heading, 28, fg, true).accessibilityHeading()
        center(body, 16, muted)
    }

    private fun View.accessibilityHeading() {
        isAccessibilityHeading = true
    }

    private fun choice(
        symbol: Int,
        heading: String,
        body: String,
        selected: Boolean? = null,
        click: () -> Unit,
    ) {
        val row =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(14), dp(16))
                background = glass(22)
                isFocusable = true
                isSelected = selected == true
                if (isSelected)
                    foreground =
                        GradientDrawable().apply {
                            cornerRadius = dp(22).toFloat()
                            setStroke(dp(2), accent)
                        }
                setOnClickListener { click() }
            }
        row.addView(
            ImageView(this).apply {
                setImageResource(symbol)
                setColorFilter(accent)
            },
            dp(26),
            dp(26),
        )
        row.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13), 0, dp(10), 0)
                addView(label(heading, 16, fg, true))
                addView(label(body, 14, muted).apply { setPadding(0, dp(4), 0, 0) })
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        row.addView(
            label(if (selected == null) "›" else if (selected) "✓" else "○", 22, accent, true)
                .apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        )
        add(row)
    }

    private fun setAccent(india: Boolean) {
        val change = sky.indianEnglish != india
        prefs.edit().putBoolean("enIN", india).apply()
        if (Build.VERSION.SDK_INT >= 31) BluControl.setEnglish(india)
        if (change) sky.session?.changeAccent()
    }

    /** Changes the figure, colours and voice together. */
    internal fun wear(who: Persona) {
        if (who.id == sky.voice) return sky.generatedReply(who.hello)
        endSpeech()
        sky.become(who)
        lastNarrated = ""
        introduce = true
        recreate()
    }

    private fun languageStep() {
        step(0, "Where are you?", "This sets your accent, stores and currency.", "welcome")
        var code = Regions.selected(sky)
        add(
            CountryList(this, code) {
                code = it
                prefs.edit().putString("country", it).apply()
                setAccent(it == "IN")
                getSystemService(InputMethodManager::class.java)
                    .hideSoftInputFromWindow(content.windowToken, 0)
            },
            280,
            16,
        )
        button("Continue", true) {
            prefs.edit().putString("country", code).apply()
            setAccent(code == "IN")
            showPage("access")
        }
    }

    private fun voiceStep() {
        val first = !prefs.getBoolean("setup", false)
        if (first) {
            step(1, "Talk to Blu", "Type, tap the mic or use a wake name.", "setup")
        } else {
            nav("Settings") { showPage("settings") }
            title("Permissions")
        }
        val wake = if (Commands.isDefaultWake(sky.wake)) "Blu" else sky.wake
        tag("HANDS-FREE VOICE")
        text("Say “Hey $wake” in any app. Listening pauses on lock.", 16, fg)
        text("Needs mic access and up to 168 MB once.", 14)
        if (first) space()
        val feedback = text("", 14, accent, 0).apply { visibility = View.GONE }
        if (!first && sky.session?.listening == true) {
            button("Stop listening", true) {
                sky.stopListening()
                showPage("home")
            }
        } else
            button("Enable hands-free voice", true) {
                if (!first) {
                    showPage("home")
                    voice()
                    return@button
                }
                request(listOf(RECORD_AUDIO) + notifications()) {
                    if (page != "access") return@request
                    setupVoice = granted(RECORD_AUDIO)
                    if (setupVoice) showPage("controls")
                    else {
                        feedback.visibility = View.VISIBLE
                        feedback.text =
                            "The microphone is off. You can use the keyboard and turn on voice later."
                    }
                }
            }
        if (first) {
            button("Continue without hands-free") {
                setupVoice = false
                showPage("controls")
            }
        } else {
            tag("OTHER APPS")
            screenOptions()
        }
    }

    private fun screenOptions() {
        text("Blu can read private screen text, tap and type. Watch the guide first.", 15)
        permissionLabel = button("Open Accessibility settings") { AccessGuide.open(this) }
        if (sky.screen == null && !Settings.canDrawOverlays(this)) {
            choice(
                R.drawable.paint,
                "Draw over apps only",
                "Show drawings without reading screen text.",
            ) {
                borderPermission()
            }
        }
    }

    private fun controlsStep() {
        step(2, "Help in other apps", "Let Blu work on screen. This is optional.", "access")
        space()
        screenOptions()
        space()
        center("You can change access later in Settings.", 14, muted)
        button("Continue", true) { showPage("providers") }
    }

    private fun accentLabel() =
        if (sky.hindi) "Hindi" else if (sky.indianEnglish) "English (India)" else "English (US)"

    private fun spokenLabel() =
        sky.spoken.joinToString { SpeechPacks.title(it).substringAfter("  ·  ") } +
            if (sky.hearing.ready) "  ·  On this phone" else ""

    private fun chooseSpoken() {
        val chosen = sky.spoken.toMutableList()
        val list = LanguageList(this, chosen)
        val frame = FrameLayout(this).apply {
            setPadding(dp(16), dp(12), dp(16), 0)
            addView(list, FrameLayout.LayoutParams(-1, dp(380)))
        }
        AlertDialog.Builder(this)
            .setTitle("Languages you speak")
            .setMessage("Choose up to ${SpeechPacks.MOST}. Your phone downloads them once and then understands you without internet.")
            .setView(frame)
            .setPositiveButton("Done") { _, _ ->
                if (chosen.isNotEmpty() && chosen != sky.spoken) {
                    sky.spoken = chosen
                    sky.prepareHearing(asked = true)
                    showPage(page)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun chooseAccent() {
        AlertDialog.Builder(this)
            .setTitle("Language")
            .setSingleChoiceItems(
                arrayOf("English (India)", "English (US)", "हिन्दी  ·  Blu replies in Hindi"),
                if (sky.hindi) 2 else if (sky.indianEnglish) 0 else 1,
            ) { dialog, choice ->
                dialog.dismiss()
                prefs.edit().putBoolean("hindi", choice == 2).apply()
                setAccent(choice != 1)
                showPage(page)
                prepareSpeech()
                spokenTurn = true
                sky.generatedReply(Persona.of(sky.voice).hello)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun center(s: String, size: Int, color: Int, bold: Boolean = false) =
        text(s, size, color, 8, bold).apply {
            gravity = Gravity.CENTER
            if (bold) letterSpacing = -.035f
        }

    private fun icon(drawable: Int, desc: String, bright: Boolean = false, action: () -> Unit) =
        ImageButton(this).apply {
            background = glass(40, bright)
            setImageResource(drawable)
            setColorFilter(if (bright) night else fg)
            contentDescription = desc
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                action()
            }
        }

    private fun brand() {
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val brand =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val name =
            label("Freefall", 26, fg).apply {
                typeface = font
                fontVariationSettings = "'opsz' 28, 'wght' 720"
                letterSpacing = -.038f
                maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(
                    16,
                    26,
                    1,
                    android.util.TypedValue.COMPLEX_UNIT_SP,
                )
            }
        brand.addView(name, -1, dp(32))
        row.addView(brand, LinearLayout.LayoutParams(0, -1, 1f))
        if (page == "home") {
            val mode =
                label("", 14, accent, true).apply {
                    gravity = Gravity.CENTER
                    background = glass(24)
                    isFocusable = true
                    setOnClickListener {
                        if (sky.guide) chooseMode()
                        else {
                            tourStep = 0
                            showPage("tour")
                        }
                    }
                }
            modeLabel = mode
            row.addView(mode, LinearLayout.LayoutParams(dp(74), dp(48)).apply { marginEnd = dp(8) })
        }
        if (page == "home")
            row.addView(
                icon(R.drawable.tune, "Settings") { showPage("settings") },
                dp(48),
                dp(48),
            )
        if (page != "home") return add(row, 52, 0)
        val stop =
            label("×   Stop listening", 14, fg, true).apply {
                contentDescription = "Stop listening"
                gravity = Gravity.CENTER
                setPadding(dp(18), 0, dp(18), 0)
                background = glass(25)
                isFocusable = true
                setOnClickListener { endListening() }
                visibility = View.INVISIBLE
                setTag(R.id.dissolve, false)
            }
        brandRow = row
        stopPill = stop
        val top =
            FrameLayout(this).apply {
                addView(row, -1, -1)
                addView(stop, FrameLayout.LayoutParams(-2, dp(46), Gravity.CENTER))
            }
        add(top, 52, 0)
    }

    private fun endListening() {
        stopInput()
        if (sky.active) sky.session?.pause()
        sky.show("")
        refresh()
    }

    private fun space() {
        content.addView(Space(this), LinearLayout.LayoutParams(-1, dp(16), .36f))
    }

    private var lesson: Lesson? = null
    private var board: ChalkBoard? = null
    private var asked = ""
    private var doubting = false
    private var teacher: BluIntro? = null
    private var studying: CloudVoice? = null
    private var studyJob: kotlinx.coroutines.Job? = null
    private var studyStatus: TextView? = null
    private var waitingForDrawing = false
    private var studyBloom: View? = null

    private fun cancelStudy() {
        studying?.cancel()
        studyJob?.cancel()
        if (studying != null && page == "lesson") {
            studyStatus?.text = if (doubting) "Stopped." else "Stopped. Return Home to try again."
            studyBloom?.visibility = View.GONE
            teacher?.work(null)
        }
        doubting = false
        studying = null
        studyJob = null
    }

    internal fun study(question: String, photo: Bitmap? = null, drawing: Boolean = false) {
        if (!sky.unlocked || sky.ui !== this || !ChatIntent.safe(question)) {
            sky.show("Leave out private codes and try again.")
            return
        }
        DrawingRequest.plainInk(question)?.let { prefs.edit().putBoolean("plainInk", it).apply() }
        val reference = if (drawing && photo == null) DrawingArt.reference(question) else null
        if (reference != null || drawing && photo != null && PhotoSketch.direct(question)) {
            sky.recent.forget()
            lesson = null
            waitingForDrawing = true
            showPage("lesson")
            studyJob =
                lifecycleScope.launch {
                    val layers =
                        runCatching {
                                withContext(Dispatchers.Default) {
                                    if (reference != null) DrawingArt.trace(resources, reference)
                                    else PhotoSketch.create(
                                        requireNotNull(photo),
                                        Regex("""(?i)original colou?rs?""")
                                            .containsMatchIn(question),
                                    )
                                }
                            }
                            .getOrNull()
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (sky.ui !== this@Main || !sky.unlocked || page != "lesson") return@launch
                    studyJob = null
                    if (layers == null) {
                        studyBloom?.visibility = View.GONE
                        studyStatus?.text = "I couldn’t trace this picture."
                        return@launch
                    }
                    sky.show("")
                    openSketch(if (reference != null) question else "Photo sketch", null, null, false, layers)
                }
            return
        }
        val local = if (photo == null) Study.local(question) else null
        fun display(result: Lesson) {
            lesson = result
            sky.recent.text(result.description)
            sky.show("")
            if (page != "lesson") showPage("lesson")
            board?.grow(result)
            teach(result.spoken)
        }
        asked = if (photo == null || question.length > 40) question else ""
        if (!aiAvailable || !CloudVoice.connected) {
            if (local != null) return display(local)
            sky.show("Connect Gemini or OpenAI in Settings for this page.")
            return
        }
        sky.recent.forget()
        lesson = null
        waitingForDrawing = drawing
        showPage("lesson")
        val client = CloudVoice()
        studying = client
        studyJob =
            lifecycleScope.launch {
                if (drawing) {
                    val painted =
                        runCatching {
                                withContext(Dispatchers.IO) {
                                    val jpg = photo?.let(ImageStudio::attachment)
                                    try {
                                        check(client.stillConnected() && sky.unlocked)
                                        val prompt =
                                            "Create one richly detailed, finished illustration of the subject. Composition: the whole subject clearly visible, centred, filling most of the frame, with a simple setting that suits it. Drawing: confident, clean contour lines of varied weight, correct anatomy, proportions and perspective, and the features that make this subject recognisable. Detail: real texture such as fur, feathers, hair, fabric folds, leaves, stone or metal, drawn where the light catches it. Colour: rich, layered and natural, with one clear light source, soft shadow and highlights. Preserve the likeness and pose of any photo supplied. Follow any style named in the request. No text, captions, signature, border or frame. Subject: " +
                                                question.take(1200)
                                        val bytes = client.generateImage(prompt, jpg, patience = 45)
                                        val bitmap =
                                            try {
                                                ImageStudio.preview(bytes).preview
                                            } finally {
                                                bytes.fill(0)
                                            }
                                        try {
                                            PhotoSketch.create(bitmap, original = true, fullScene = true)
                                        } finally {
                                            bitmap.recycle()
                                        }
                                    } finally {
                                        jpg?.fill(0)
                                    }
                                }
                            }
                            .getOrNull()
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    if (
                        studying !== client ||
                            sky.ui !== this@Main ||
                            !sky.unlocked ||
                            page != "lesson" ||
                            !client.stillConnected()
                    )
                        return@launch
                    if (painted != null) {
                        studying = null
                        studyJob = null
                        sky.show("")
                        openSketch("Illustration", null, null, false, painted)
                        return@launch
                    }
                    if (photo == null) {
                        // No image model was free. The connected chat models draw it line by line.
                        studying = null
                        studyJob = null
                        studyStatus?.text = "Sketching it by hand…"
                        sky.engine.sketchByHand(question)
                        return@launch
                    }
                }
                // The first lines go up while the rest is still being worked out.
                val notes = Study.Notes(question)
                fun written(line: String) {
                    if (!notes.add(line)) return
                    val part = notes.lesson
                    if (part.lines.isEmpty()) return
                    runOnUiThread {
                        if (studying !== client || page != "lesson") return@runOnUiThread
                        if (studyBloom?.visibility == View.VISIBLE) studyBloom?.visibility = View.GONE
                        studyStatus?.visibility = View.GONE
                        teacher?.work(ActivityArt.TEACH)
                        board?.grow(part)
                    }
                }
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val jpg = photo?.let(ImageStudio::attachment)
                        try {
                            check(client.stillConnected() && sky.unlocked)
                            if (drawing) client.reply(Study.prompt(question, true), jpg)
                            else client.solve(Study.prompt(question, false), jpg, ::written)
                        } finally {
                            jpg?.fill(0)
                        }
                    }
                }
                if (
                    studying !== client || sky.ui !== this@Main || !sky.unlocked || page != "lesson"
                )
                    return@launch
                studying = null
                studyJob = null
                studyBloom?.visibility = View.GONE
                if (!drawing) teacher?.work(null)
                if (!client.stillConnected()) {
                    studyStatus?.text = "AI connection changed. Try again."
                    return@launch
                }
                val raw = result.getOrNull().orEmpty()
                if (drawing) {
                    val strokes = BluInk.decode(Study.unpack(raw))
                    if (strokes != null && DrawingArt.detailed(strokes))
                        return@launch sketch("Illustration", strokes = strokes)
                } else {
                    val parsed = Study.parse(raw) ?: local
                    if (parsed != null) return@launch display(parsed)
                }
                studyStatus?.text =
                    (result.exceptionOrNull() as? CloudVoice.Failure)?.detail
                        ?: if (drawing) "I couldn’t get enough detail. Try attaching a reference photo."
                        else "I couldn’t read the problem clearly. Try one question at a time."
            }
    }

    private fun lessonPage() {
        val data = lesson
        studyBloom = null
        studyStatus = null
        if (data == null && waitingForDrawing) {
            nav("Home") { showPage("home") }
            title("Sketchbook")
            studyStatus = text("Painting…")
            studyBloom =
                BluIntro(this, false).apply {
                    work(ActivityArt.PAINT)
                    add(this, 280)
                }
            return
        }
        blackboard(data)
    }

    private fun boardVoice() = prefs.getBoolean("boardVoice", true)

    private fun teach(words: String) {
        if (words.isNotBlank() && boardVoice()) playAnswer(words, true)
    }

    /** Blu stands beside the board, writes the answer out and then takes questions about it. */
    private fun blackboard(data: Lesson?) {
        val head =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                isBaselineAligned = false
            }
        head.addView(
            label("‹    Home", 16, accent, true).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                isFocusable = true
                setOnClickListener { showPage("home") }
            },
            LinearLayout.LayoutParams(0, dp(48), 1f),
        )
        val voice =
            label("", 14, fg, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(16), 0, dp(16), 0)
                background = glass(24)
                isFocusable = true
                fun state() {
                    text = if (boardVoice()) "Mute" else "Hear Blu"
                }
                state()
                setOnClickListener {
                    prefs.edit().putBoolean("boardVoice", !boardVoice()).apply()
                    state()
                    endSpeech()
                    if (boardVoice()) lesson?.let { teach(it.spoken) }
                }
            }
        head.addView(voice, LinearLayout.LayoutParams(-2, dp(48)).apply { marginEnd = dp(8) })
        val save =
            icon(R.drawable.sketch_save, "Save PNG") {
                val button = saveDrawing ?: return@icon
                val write = board?.takeIf { lesson != null }?.export() ?: return@icon
                button.isEnabled = false
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) { write() }
                    button.isEnabled = true
                    Toast.makeText(
                            this@Main,
                            if (ok) "Saved to Pictures/Freefall" else "Couldn’t save solution",
                            Toast.LENGTH_SHORT,
                        )
                        .show()
                }
            }
        saveDrawing = save
        head.addView(save, dp(48), dp(48))
        add(head, 48, 0)

        val figure =
            BluIntro(this, false).apply {
                work(if (data == null) ActivityArt.THINK else ActivityArt.TEACH)
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        teacher = figure
        content.addView(figure, LinearLayout.LayoutParams(-1, dp(if (keyboardOpen) 0 else 138)))
        studyStatus =
            text(if (data == null) "Reading your question…" else "", 15, muted, 0).apply {
                gravity = Gravity.CENTER
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                visibility = if (data == null) View.VISIBLE else View.GONE
            }

        val frame = BoardFrame(this)
        val paper = frame.board
        board = paper
        content.addView(
            frame,
            LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(6) },
        )
        paper.finished = {
            if (!doubting && lesson != null) teacher?.work(null)
        }
        paper.setOnClickListener { if (paper.writing) paper.finish() }
        if (data == null) paper.ask(
                asked.ifBlank { "Let me read this…" }.replaceFirstChar { it.uppercase() },
                asked.isNotBlank(),
            )
        else paper.solve(data)

        val bar =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                isBaselineAligned = false
            }
        bar.addView(
            label("Replay", 15, fg, true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(17), 0, dp(17), 0)
                background = glass(27)
                isFocusable = true
                setOnClickListener {
                    if (lesson == null) return@setOnClickListener
                    paper.replay()
                    teacher?.work(ActivityArt.TEACH)
                    endSpeech()
                    lesson?.let { teach(it.spoken) }
                }
            },
            LinearLayout.LayoutParams(-2, dp(54)).apply { marginEnd = dp(8) },
        )
        val box =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = glass(27)
                setPadding(dp(18), 0, dp(3), 0)
            }
        val entry =
            EditText(this).apply {
                hint = "Ask a doubt…"
                typeface = font
                textSize = 16f
                background = null
                setSingleLine()
                setTextColor(fg)
                setHintTextColor(muted)
                isSaveEnabled = false
                filters = arrayOf(InputFilter.LengthFilter(500))
                imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            }
        editor = entry
        box.addView(entry, LinearLayout.LayoutParams(0, -1, 1f))
        fun send() {
            val words = entry.text.toString().trim()
            if (words.isEmpty()) {
                if (voiceTap != null || direct?.isListening == true) {
                    voiceTap?.finish() ?: direct?.finish()
                } else listenOnce()
                return
            }
            if (askDoubt(words)) {
                entry.text.clear()
                entry.clearFocus()
                getSystemService(InputMethodManager::class.java)
                    .hideSoftInputFromWindow(entry.windowToken, 0)
            }
        }
        val action = icon(R.drawable.mic, "Ask by voice", true) { send() }
        box.addView(action, dp(48), dp(48))
        entry.setOnEditorActionListener { _, id, event ->
            if (id == EditorInfo.IME_ACTION_SEND || event?.action == KeyEvent.ACTION_DOWN) send()
            true
        }
        entry.doAfterTextChanged {
            val typed = !it.isNullOrBlank()
            action.setImageResource(if (typed) R.drawable.send else R.drawable.mic)
            action.contentDescription = if (typed) "Ask" else "Ask by voice"
        }
        bar.addView(box, LinearLayout.LayoutParams(0, dp(54), 1f))
        content.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
    }

    internal val teaching
        get() = page == "lesson" && lesson != null && sky.ui === this

    /** Returns false when the doubt was not accepted, so the words stay in the box. */
    internal fun askDoubt(words: String): Boolean {
        val data = lesson ?: return false
        val paper = board ?: return false
        if (doubting || !sky.unlocked) return false
        fun note(value: String) {
            studyStatus?.text = value
            studyStatus?.visibility = if (value.isEmpty()) View.GONE else View.VISIBLE
        }
        if (!ChatIntent.safe(words)) {
            note("Leave out private codes and try again.")
            return false
        }
        if (!aiAvailable || !CloudVoice.connected) {
            note("Connect AI in Settings to ask Blu a doubt.")
            return false
        }
        endSpeech()
        doubting = true
        note("Good question. Let me think…")
        teacher?.work(ActivityArt.THINK)
        val client = CloudVoice()
        studying = client
        studyJob =
            lifecycleScope.launch {
                val prompt = Study.doubt(asked.ifBlank { data.title }, paper.contentDescription.toString(), words)
                val reply =
                    runCatching {
                        withContext(Dispatchers.IO) {
                            check(client.stillConnected() && sky.unlocked)
                            client.solve(prompt) {}
                        }
                    }
                if (studying !== client) return@launch
                studying = null
                studyJob = null
                doubting = false
                if (sky.ui !== this@Main || page != "lesson" || board !== paper) return@launch
                val lines = reply.getOrNull()?.let(Study::parseDoubt)
                if (lines == null) {
                    teacher?.work(null)
                    return@launch note(
                        (reply.exceptionOrNull() as? CloudVoice.Failure)?.detail
                            ?: "I lost my chalk for a second. Ask me again."
                    )
                }
                note("")
                teacher?.work(ActivityArt.TEACH)
                paper.answer(words, lines)
                val answer = lines.joinToString("\n") { Formula.plain(it.write) }
                sky.recent.text(answer)
                teach(lines.joinToString(" ") { it.say.ifBlank { Formula.plain(it.write) } }.take(1400))
            }
        return true
    }

    private var sketchName = "Blu"
    private var sheet: DotSketch? = null

    private var saveDrawing: View? = null

    fun sketchAction(action: String): Boolean {
        board?.let {
            when (action) {
                "replay",
                "replay solution" -> it.replay()
                "show all",
                "show answer" -> it.finish()
                "save png",
                "save solution" -> saveDrawing?.performClick()
                else -> return false
            }
            return true
        }
        val pad = sheet ?: return false
        when (action) {
            "ink",
            "ink only",
            "show ink",
            "without colors" -> sketchModes?.select(true)
            "color",
            "colour",
            "show color",
            "show colors",
            "reveal colors" -> sketchModes?.select(false)
            "undo",
            "undo drawing",
            "undo last stroke" -> pad.undo()
            "replay",
            "replay drawing",
            "draw again" -> pad.replay()
            "save drawing",
            "save sketch",
            "save png" -> saveDrawing?.takeIf { it.isEnabled }?.performClick()
            else -> return false
        }
        return true
    }

    fun clearSketch() {
        sheet?.load(null)
    }

    private var customPath: Path? = null

    private var customInk: List<BluInk.Stroke>? = null
    private var streamingInk = false
    private var tracedPicture: SketchLayers? = null
    private var sketchModes: SketchModes? = null

    fun sketch(
        name: String,
        path: Path? = null,
        strokes: List<BluInk.Stroke>? = null,
        streaming: Boolean = false,
    ) {
        openSketch(name, path, strokes, streaming, null)
    }

    internal fun sketchPicture(name: String, picture: SketchLayers) =
        openSketch(name, null, null, false, picture)

    private fun openSketch(
        name: String,
        path: Path?,
        strokes: List<BluInk.Stroke>?,
        streaming: Boolean,
        picture: SketchLayers?,
    ) {
        tracedPicture = picture
        sketchName = name
        customPath = path
        customInk = strokes
        streamingInk = streaming
        showPage("sketch")
    }

    internal fun updateSketch(strokes: List<BluInk.Stroke>, finished: Boolean) {
        if (!streamingInk || page != "sketch") return
        sheet?.updateInk(strokes, finished)
        if (finished) {
            customInk = strokes
            streamingInk = false
            saveDrawing?.apply {
                isEnabled = true
                alpha = 1f
            }
        }
    }

    /** Ends the Sketchbook's painting animation when there is nothing to show. */
    internal fun drawingFailed(reason: String) {
        if (page != "lesson" || lesson != null) return
        studyBloom?.visibility = View.GONE
        studyStatus?.text = reason
    }

    internal fun sketchFailed() {
        if (!streamingInk) return
        customInk = null
        streamingInk = false
        sheet?.load(null)
        saveDrawing?.apply {
            isEnabled = true
            alpha = 1f
        }
    }

    private fun sketchPage() {
        val plain = prefs.getBoolean("plainInk", false)
        val pad =
            DotSketch(this).apply {
                monochrome = plain
                val strokes = customInk
                val picture = tracedPicture
                when {
                    picture != null -> loadPhoto(picture)
                    strokes != null -> loadInk(strokes, streamingInk)
                    else -> load(customPath ?: Markings.illustration(sketchName))
                }
            }
        sheet = pad
        val header =
            LinearLayout(this).apply {
                setPadding(dp(8), 0, dp(8), 0)
                gravity = Gravity.CENTER_VERTICAL
                isBaselineAligned = false
            }
        header.addView(
            sketchButton("", R.drawable.sketch_back, false) { showPage("home") },
            dp(48),
            dp(48),
        )
        header.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
        val save =
            sketchButton("Save PNG", R.drawable.sketch_save, true) {
                val write = pad.export()
                val control = saveDrawing
                if (write == null) {
                    Toast.makeText(this, "Draw something first", Toast.LENGTH_SHORT).show()
                } else if (control != null && control.isEnabled) {
                    control.isEnabled = false
                    kotlin.concurrent.thread(name = "Export Blu drawing") {
                        val message =
                            if (write()) "Saved to Pictures/Freefall" else "Couldn’t save drawing"
                        runOnUiThread {
                            control.isEnabled = true
                            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        saveDrawing = save
        save.isEnabled = !streamingInk
        save.alpha = if (streamingInk) .5f else 1f
        header.addView(save, -2, dp(48))
        add(header, 48, 0)
        content.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f))
        val modes =
            SketchModes(this, plain) {
                prefs.edit().putBoolean("plainInk", it).apply()
                if (pad.monochrome == it) pad.replay() else pad.monochrome = it
            }
        sketchModes = modes
        content.addView(
            modes,
            LinearLayout.LayoutParams(dp(246), dp(56)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
    }

    private data class Attachment(val uri: android.net.Uri, val bitmap: Bitmap)

    private var attachment: Attachment? = null
    private var attachmentView: LinearLayout? = null
    private var phonesPill: View? = null
    private var loadingImage: kotlinx.coroutines.Job? = null
    private val imagePicker =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null || page != "home" || !sky.unlocked) return@registerForActivityResult
            loadingImage?.cancel()
            loadingImage =
                lifecycleScope.launch {
                    val result =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    require(uri.scheme == "content")
                                    val bitmap =
                                        ImageDecoder.decodeBitmap(
                                            ImageDecoder.createSource(contentResolver, uri)
                                        ) { decoder, info, _ ->
                                            val edge = maxOf(info.size.width, info.size.height)
                                            require(edge in 1..64000)
                                            decoder.setTargetSampleSize((edge + 1799) / 1800)
                                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                        }
                                    Attachment(uri, bitmap)
                                }
                                .getOrNull()
                        }
                    if (page != "home" || !sky.unlocked || isFinishing) return@launch
                    if (result == null) {
                        sky.show("Can’t read this image. Choose another one.")
                        return@launch
                    }
                    attachImage(result.uri, result.bitmap)
                }
        }

    internal fun clearAttachment() {
        loadingImage?.cancel()
        loadingImage = null
        attachment = null
        attachmentView?.let { content.removeView(it) }
        attachmentView = null
        arrange()
        if (page == "home") {
            editor?.hint = sky.named(if (chatting) "Message Blu" else "Ask Blu anything")
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    internal fun attachImage(uri: android.net.Uri, bitmap: Bitmap) {
        if (page != "home" || !sky.unlocked || uri.scheme != "content" || bitmap.isRecycled) return
        attachment = Attachment(uri, bitmap)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        attachmentView?.let { content.removeView(it) }
        arrange()
        editor?.hint = "Ask about this photo"
        val tray =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = glass(22)
                setPadding(dp(8), dp(8), dp(6), dp(8))
            }
        tray.addView(
            ImageView(this).apply {
                setImageBitmap(bitmap)
                background = glass(14)
                clipToOutline = true
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Selected image"
            },
            dp(54),
            dp(54),
        )
        tray.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), 0, 0, 0)
                addView(label("Photo attached", 15, fg, true))
                val connected = aiAvailable && CloudVoice.connected
                addView(
                    label(
                        if (connected) "Shares with ${CloudVoice.provider?.label} when you send"
                        else "Connect AI for image questions",
                        12,
                        muted,
                    )
                )
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        tray.addView(
            label("×", 26, fg).apply {
                gravity = Gravity.CENTER
                contentDescription = "Remove attachment"
                isFocusable = true
                setOnClickListener { clearAttachment() }
            },
            dp(48),
            dp(48),
        )
        attachmentView = tray
        content.addView(tray, content.indexOfChild(composer), LinearLayout.LayoutParams(-1, -2))
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            tray.alpha = 0f
            tray.translationY = dp(8).toFloat()
            tray.animate().alpha(1f).translationY(0f).setDuration(210).start()
        }
    }

    internal val selectedImage
        get() = attachment?.uri

    internal fun handleAttachment(text: String): Boolean {
        val selected = attachment ?: return false
        if (page != "home" || !sky.unlocked || sky.ui !== this) return false
        val action = ImagePrompt.attached(text)
        if (action == ImagePrompt.Action.IGNORE) return false
        when (action) {
            ImagePrompt.Action.COMPARE -> {
                if (!ChatIntent.safe(text)) {
                    sky.show("Leave out private codes and try again.")
                    return true
                }
                clearAttachment()
                lookup(
                    text,
                    Research(ImagePrompt.item(text), similar = ImagePrompt.similar(text)),
                    selected.bitmap,
                )
                return true
            }
            ImagePrompt.Action.CIRCLE ->
                VisualSearch.open(sky, Shopping(visual = true), selected.bitmap)
            ImagePrompt.Action.LESSON,
            ImagePrompt.Action.SKETCH -> {
                study(text, selected.bitmap, action == ImagePrompt.Action.SKETCH)
                return true
            }
            ImagePrompt.Action.CREATE,
            ImagePrompt.Action.ASK ->
                ImageStudio.open(
                    this,
                    text,
                    selected.uri,
                    generate = action == ImagePrompt.Action.CREATE,
                )
            ImagePrompt.Action.SHARE -> {
                val file = Commands.fileRequest(text) ?: return false
                val pkg = file.app?.let(Apps::messenger) ?: return false
                reviewCapture(
                    selected.uri,
                    Sky.Picker(null, "image/*", pkg, recipient = file.recipient),
                )
            }
            ImagePrompt.Action.IGNORE -> return false
        }
        clearAttachment()
        return true
    }

    internal fun showMode(guide: Boolean): Boolean {
        if (page != "home" || !sky.unlocked) return false
        stopInput()
        endSpeech()
        val sample = if (guide) "Show me where to tap Search" else "Compare prices for a blue shirt"
        val tip =
            if (guide) "I’ll point to controls. You tap." else "I’ll follow your instructions."
        val voice =
            if (guide) "Guide mode. I’ll show you where to tap. Try asking, $sample."
            else "Ask me to do something, like, $sample."
        heard(sample)
        example = sample
        sky.show(tip)
        transcript?.apply {
            maxLines = 2
            contentDescription = "Try this example. $sample. Tap to edit."
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                animate().cancel()
                alpha = 0f
                translationY = dp(20).toFloat()
                animate()
                    .setStartDelay(620)
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(520)
                    .setInterpolator(android.view.animation.PathInterpolator(.19f, 1f, .29f, 1f))
                    .start()
            }
        }
        art?.performClick()
        if (
            !getSystemService(android.view.accessibility.AccessibilityManager::class.java)
                .isTouchExplorationEnabled
        ) {
            if (sky.session?.listening == true) sky.session?.talk(voice, true)
            else {
                prepareSpeech()
                oneShot?.say(voice, true)
            }
        }
        return true
    }

    fun heard(request: String) {
        example = null
        transcript?.apply {
            animate().cancel()
            animate().startDelay = 0L
            contentDescription = null
            maxLines = 1
            text = ConnectionRequest.display(request)
            visibility = if (request.isBlank()) View.GONE else View.VISIBLE
            if (request.isNotBlank() && android.animation.ValueAnimator.areAnimatorsEnabled()) {
                alpha = 0f
                translationY = dp(9).toFloat()
                animate().alpha(1f).translationY(0f).setDuration(280).start()
            }
        }
    }

    private var voiceTap: VoiceTap? = null
    private var verification: CloudVoice? = null
    private val aiAvailable
        get() = Build.VERSION.SDK_INT >= 31

    private fun stopInput() {
        hearing?.let(main::removeCallbacks)
        hearing = null
        main.removeCallbacksAndMessages(quickEnd)
        voiceTap?.stop()
        voiceTap = null
        router?.cancel()
        router = null
        verification?.cancel()
        verification = null
        direct?.cancel()
        direct = null
        sky.level = 0f
        cancelModel()
    }

    fun cancelModel() {
        endLookup()
        cancelStudy()
        chat?.interrupt()
        if (modelRequest?.busy == true) sky.status = ""
        modelRequest?.cancel()
        modelRequest = null
    }

    fun askModel(text: String, sketch: ((Path) -> Unit)? = null) {
        if (Build.VERSION.SDK_INT < 31 || !sky.unlocked || sky.ui !== this) return
        stopInput()
        val request =
            dev.mufasaxz.freefall.control.HomeRequest(
                this,
                sky::show,
                sketch,
                sky::generatedReply,
                sky.reviews,
            ) { preview, open ->
                confirm("Open destination?", preview, accept = open)
            }
        modelRequest = request
        request.ask(text)
    }

    internal fun submitVoice(words: String) {
        if (teaching && sky.unlocked && words.isNotBlank()) {
            if (!askDoubt(words.trim())) editor?.setText(words.trim())
            return
        }
        if (sky.ui !== this || !sky.unlocked || page != "home") return
        if (!editor?.text.isNullOrBlank()) {
            sky.show("Kept your typed request.")
            return
        }
        val command = Commands.tapRequest(words, sky.wake).ifBlank { words.trim() }
        if (command.isBlank()) return sky.show("What would you like to do?")
        spokenTurn = true
        spoke = true
        heard(command)
        sky.show(command)
        sky.engine.run(command, voiceFirst = command)
    }

    private val quickEnd = Any()
    private val talkPages = setOf("home", "lesson")

    /** The latest request on Home was spoken, so its follow-up can be spoken too. */
    internal var spoke = false
        private set

    private var missed = 0
    private var hearing: Runnable? = null

    /** Opens the microphone once Blu has finished asking. */
    internal fun listenAgain() {
        if (!spoke || sky.session?.listening == true) return
        hearing?.let(main::removeCallbacks)
        val from = SystemClock.elapsedRealtime()
        val next =
            object : Runnable {
                override fun run() {
                    if (hearing !== this || sky.ui !== this@Main || !sky.unlocked || page !in talkPages) return
                    if (voiceTap != null || direct != null || !editor?.text.isNullOrBlank()) return
                    val time = SystemClock.elapsedRealtime() - from
                    if (time < 12_000 && (time < 500 || oneShot?.speaking == true)) {
                        main.postDelayed(this, 120)
                        return
                    }
                    hearing = null
                    listenOnce()
                }
            }
        hearing = next
        main.postDelayed(next, 120)
    }

    /** Asks for unclear words once more, then leaves the microphone to the person. */
    private fun sayAgain(): Boolean {
        if (missed++ >= 1) {
            missed = 0
            return false
        }
        spoke = true
        spokenTurn = true
        sky.speak("Sorry, I didn’t catch that. Can you say it again?")
        listenAgain()
        return true
    }

    /** Live conversation failed a moment ago, so the usual microphone is used for a while. */
    private var liveRest = 0L

    internal fun listenWithoutLive() {
        liveRest = SystemClock.elapsedRealtime() + 600_000L
        if (page in talkPages) listenOnce()
    }

    private fun liveSwitch(explained: String) {
        switchRow("Live conversation", prefs.getBoolean("liveTalk", true)) {
            prefs.edit().putBoolean("liveTalk", it).apply()
            if (!it) sky.live?.end()
        }
        text(explained)
    }

    private fun liveReady() =
        aiAvailable &&
            page == "home" &&
            !sky.muse.preferred &&
            prefs.getBoolean("liveTalk", true) &&
            SystemClock.elapsedRealtime() >= liveRest &&
            (CloudVoice().talks || LiveChat.phone(sky) != null)

    private fun listenOnce() {
        if (example != null) heard("")
        if (liveReady()) {
            request(listOf(RECORD_AUDIO)) {
                if (!sky.unlocked || sky.ui !== this || page !in talkPages || sky.live != null)
                    return@request
                if (!granted(RECORD_AUDIO))
                    return@request sky.show("Allow microphone access to speak.")
                prepareSpeech()
                sky.show("Listening…")
                runCatching { startForegroundService(Intent(this, Session::class.java).setAction("talk")) }
                    .onFailure { listenWithoutLive() }
            }
            return
        }
        if (sky.muse.preferred || CloudVoice.listens || sky.hearing.ready) {
            request(listOf(RECORD_AUDIO)) {
                if (!sky.unlocked || sky.ui !== this || page !in talkPages || voiceTap != null)
                    return@request
                if (!granted(RECORD_AUDIO))
                    return@request sky.show("Allow microphone access to speak.")
                prepareSpeech()
                val tap =
                    VoiceTap(sky) { words, detail ->
                        voiceTap = null
                        if (sky.ui === this && page in talkPages && sky.unlocked) {
                            if (!words.isNullOrBlank()) {
                                missed = 0
                                submitVoice(words)
                            } else if (!detail.startsWith("No clear speech") || !sayAgain()) sky.show(detail)
                        }
                    }
                voiceTap = tap
                tap.start()
            }
            return
        }
        // The phone's full speech service follows accents better than the small wake model.
        val online = prefs.getBoolean("androidSpeech", true)
        val useNetwork = online && android.speech.SpeechRecognizer.isRecognitionAvailable(this)
        if (!useNetwork && sky.session?.ready == true) {
            endSpeech()
            return voice(true)
        }
        val voice = dev.mufasaxz.freefall.control.LocalVoice(this, useNetwork, backup = online)
        if (!voice.isAvailable()) {
            if (!prefs.getBoolean("handsFree", false)) showPage("access") else voice(true)
            return
        }
        request(listOf(RECORD_AUDIO)) {
            if (page !in talkPages || !sky.unlocked || isDestroyed) return@request
            if (!granted(RECORD_AUDIO)) return@request sky.show("Allow microphone access to speak.")
            voice.language =
                requireNotNull(
                    dev.mufasaxz.freefall.control.SpeechLanguage.parse(
                        if (sky.indianEnglish) "en-IN" else "en-US"
                    )
                )
            prepareSpeech()
            direct = voice
            voice.start(
                object : dev.mufasaxz.freefall.control.LocalVoice.Feedback {
                    override fun ready() = sky.show("Listening…")

                    override fun level(rmsDb: Float) {
                        sky.level = ((rmsDb + 2) / 12).coerceIn(0f, 1f)
                    }

                    override fun processing() = sky.show("Understanding…")
                },
                { words ->
                    sky.show(words)
                    // A finished command starts now instead of after the service’s own long pause.
                    main.removeCallbacksAndMessages(quickEnd)
                    QuickEnd.wait(words)?.let { pause ->
                        main.postDelayed({ if (direct === voice) voice.finish() }, quickEnd, pause)
                    }
                },
                { request ->
                    main.removeCallbacksAndMessages(quickEnd)
                    direct = null
                    sky.level = 0f
                    missed = 0
                    submitVoice(request)
                },
                { error ->
                    direct = null
                    sky.level = 0f
                    val unclear =
                        error == getString(dev.mufasaxz.freefall.control.R.string.voice_error_empty)
                    if (!unclear || !sayAgain()) sky.show("$error Set up offline voice in Settings.")
                },
            )
            if (voice.isListening) sky.show("Listening…")
        }
    }

    private var selectedCard = ProviderChoice.GEMINI
    private var router: dev.mufasaxz.freefall.control.AgentRouterSetup? = null
    private var museJob: kotlinx.coroutines.Job? = null
    private var museStatus: TextView? = null
    private var pairing: dev.mufasaxz.freefall.muse.pairing.BlePairingPeripheral? = null
    private var awaitingChatGpt = false
    private val onboarding
        get() = !prefs.getBoolean("setup", false)

    private val connectedAI
        get() = sky.muse.ready || BluControl.accountName != null

    private fun connectedTo(item: ProviderChoice) =
        when (item) {
            ProviderChoice.MUSE -> sky.muse.paired
            ProviderChoice.ROUTER -> linkedName("AgentRouter") != null
            ProviderChoice.CHATGPT -> linkedName("OpenAI", "ChatGPT") != null
            else -> linkedName(item.title) != null
        }

    private fun linkedName(vararg names: String) =
        (listOfNotNull(BluControl.accountName) + BluControl.standbyNames).firstOrNull { it in names }

    /** Manages a provider that is connected behind the first one. */
    private fun standbySetup(vararg names: String): Boolean {
        val name = linkedName(*names)?.takeIf { it != BluControl.accountName } ?: return false
        text("Connected · ${BluControl.standbyModel(name)}", 16, accent)
        text("Blu uses ${BluControl.accountName} first and moves here if it fails.")
        button("Use $name first", true) {
            BluControl.useFirst(name)
            showPage("providers")
        }
        button("Disconnect $name") {
            BluControl.disconnect(name)
            showPage("providers")
        }
        return true
    }

    private fun finishSetup() {
        if (!onboarding || !connectedAI || !sky.unlocked || sky.ui !== this) return
        val start = setupVoice && granted(RECORD_AUDIO)
        prefs.edit().putBoolean("setup", true).putBoolean("handsFree", start).apply()
        sky.prepareHearing(asked = true)
        tourStep = 0
        showPage("tour")
        Celebration.over(findViewById(android.R.id.content))
    }

    private var tourStep = 0
    private var tourTick: Runnable? = null

    /** Blu shows the main ideas one by one, and moves on when it has finished speaking. */
    private fun tour() {
        val steps = Tour.entries
        tourStep = tourStep.coerceIn(0, steps.lastIndex)
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(narrationControl(accent))
        bar.addView(Space(this), LinearLayout.LayoutParams(0, 1, 1f))
        bar.addView(
            label("Skip", 15, muted, true).apply {
                gravity = Gravity.CENTER
                minHeight = dp(48)
                minWidth = dp(64)
                isFocusable = true
                contentDescription = "Skip the tour"
                setOnClickListener { endTour() }
            }
        )
        add(bar, gap = 0)
        val progress = LinearLayout(this)
        val marks =
            steps.map {
                android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
                    .apply {
                        max = 1000
                        progressDrawable =
                            LayerDrawable(
                                    arrayOf(
                                        GradientDrawable().apply {
                                            cornerRadius = dp(3).toFloat()
                                            setColor(this@Main.colors.halo)
                                        },
                                        ClipDrawable(
                                            GradientDrawable().apply {
                                                cornerRadius = dp(3).toFloat()
                                                setColor(accent)
                                            },
                                            Gravity.START,
                                            ClipDrawable.HORIZONTAL,
                                        ),
                                    )
                                )
                                .apply {
                                    setId(0, android.R.id.background)
                                    setId(1, android.R.id.progress)
                                }
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        progress.addView(
                            this,
                            LinearLayout.LayoutParams(0, dp(4), 1f).apply {
                                if (progress.childCount > 0) marginStart = dp(6)
                            },
                        )
                    }
            }
        add(progress, gap = 6)
        val stage = TourStage(this)
        content.addView(stage, LinearLayout.LayoutParams(-1, dp(230), 1f))
        val heading =
            HomePrompt(this).apply {
                typeface = font
                fontVariationSettings = "'opsz' 32, 'wght' 620"
                textSize = 29f
                letterSpacing = -.03f
                gravity = Gravity.CENTER_HORIZONTAL
                includeFontPadding = false
                setTextColor(fg)
                accessibilityHeading()
                add(this, gap = 8)
            }
        val line =
            center("", 16, muted).apply {
                minLines = 3
                gravity = Gravity.CENTER_HORIZONTAL
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        var began = 0L
        lateinit var next: TextView
        fun hush() {
            endSpeech()
            if (sky.session?.listening == true) sky.session?.silence()
        }
        fun open() {
            hush()
            val step = steps[tourStep]
            began = SystemClock.elapsedRealtime()
            marks.forEachIndexed { i, mark -> mark.progress = if (i < tourStep) 1000 else 0 }
            stage.show(step)
            heading.say(step.title)
            line.text = step.line
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                line.animate().cancel()
                line.alpha = 0f
                line.translationY = dp(10).toFloat()
                line.animate().alpha(1f).translationY(0f).setStartDelay(260).setDuration(420).start()
            }
            next.text = if (tourStep == steps.lastIndex) "Start using Freefall" else "Next"
            lastNarrated = ""
            if (sky.session?.listening == true) {
                guidance = step.voice
                if (prefs.getBoolean("setupSpeech", true)) sky.session?.talk(step.voice)
            } else narrate(step.voice, 420L)
        }
        fun forward() {
            if (tourStep == steps.lastIndex) {
                prefs.edit().putBoolean("tourDone", true).apply()
                endTour()
            } else {
                tourStep++
                open()
            }
        }
        next = button("Next", true) { forward() }
        val reader =
            getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        var last = 0L
        val tick =
            object : Runnable {
                override fun run() {
                    if (page != "tour" || tourTick !== this) return
                    val now = SystemClock.elapsedRealtime()
                    val speaking = oneShot?.speaking == true || sky.session?.speaking == true
                    // Away from the screen, or under a dialog, the current idea waits.
                    if (sky.ui !== this@Main || !hasWindowFocus()) began += now - last
                    last = now
                    val spent = now - began
                    val length = steps[tourStep].millis
                    val part = (spent * 1000 / length).toInt()
                    marks[tourStep].progress = part.coerceIn(0, if (speaking) 960 else 1000)
                    // The last idea and screen readers wait for a tap.
                    if (
                        spent >= length &&
                            (!speaking || spent > 30_000L) &&
                            tourStep < steps.lastIndex &&
                            reader?.isTouchExplorationEnabled != true
                    )
                        forward()
                    main.postDelayed(this, 80L)
                }
            }
        tourTick = tick
        last = SystemClock.elapsedRealtime()
        open()
        main.postDelayed(tick, 80L)
    }

    private fun endTour() {
        tourTick = null
        if (sky.session?.listening == true) sky.session?.silence()
        showPage("home")
        if (sky.session?.listening != true) restoreVoice()
    }

    private fun connectedProvider() {
        if (onboarding) finishSetup() else showPage(aiParent())
    }

    private fun switchRow(caption: String, on: Boolean, change: (Boolean) -> Unit): CompoundButton {
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val toggle =
            com.google.android.material.materialswitch.MaterialSwitch(this).apply {
                text = caption
                typeface = strong
                setTextColor(fg)
                textSize = 16f
                minHeight = dp(54)
                isChecked = on
                isSaveEnabled = false
                thumbTintList =
                    android.content.res.ColorStateList(states, intArrayOf(colors.onAccent, muted))
                trackTintList =
                    android.content.res.ColorStateList(states, intArrayOf(accent, colors.halo))
                filterTouchesWhenObscured = true
                setOnCheckedChangeListener { _, value -> change(value) }
            }
        add(toggle)
        return toggle
    }

    private fun secret(hint: String) =
        field(hint, "", 512).apply {
            inputType =
                android.text.InputType.TYPE_CLASS_TEXT or
                    android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            if (Build.VERSION.SDK_INT >= 30)
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            isSaveEnabled = false
            filterTouchesWhenObscured = true
        }

    private fun chooseProvider() {
        if (onboarding)
            step(3, "Choose your AI", "Connect one provider to start using Blu.", "controls")
        else {
            nav("Back") { showPage(aiParent()) }
            title("Connect AI")
            text("Connect more than one and Blu switches by itself when one fails.", 16)
        }
        lateinit var action: TextView
        lateinit var description: TextView
        fun enter() {
            when (selectedCard) {
                ProviderChoice.MUSE -> showPage("muse")
                ProviderChoice.ROUTER,
                ProviderChoice.NVIDIA -> showPage("router")
                else -> {
                    selectedAI =
                        if (selectedCard == ProviderChoice.GEMINI) CloudVoice.Provider.GEMINI
                        else CloudVoice.Provider.OPENAI
                    showPage("ai")
                }
            }
        }
        fun update() {
            val linked = connectedTo(selectedCard)
            action.text = (if (linked) "Manage " else "Connect ") + selectedCard.title
            description.text =
                when (selectedCard) {
                    ProviderChoice.MUSE ->
                        "Pair once. Muse gets the first try at speech, chat and phone tasks."
                    ProviderChoice.GEMINI ->
                        sky.named("Talk to Blu, ask about a photo or compare prices with Google.")
                    ProviderChoice.ROUTER ->
                        if (linked) linkedModel(selectedCard)
                        else "Free chat models only. Your phone handles speech."
                    ProviderChoice.NVIDIA ->
                        if (linked) linkedModel(selectedCard)
                        else "Nemotron, Qwen, GLM and more with one free key. Your phone handles speech."
                    ProviderChoice.CHATGPT ->
                        if (aiAvailable)
                            "Sign in to ChatGPT or use an OpenAI key for speech and photos."
                        else "Use an OpenAI key for speech and chat."
                }
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                description.alpha = .45f
                description.animate().alpha(1f).setDuration(180).start()
            }
        }
        val board =
            ProviderBoard(this, selectedCard, ::connectedTo) { option, again ->
                selectedCard = option
                if (again) enter() else update()
            }
        add(board, gap = 28)
        description =
            center("", 15, muted).apply {
                minLines = 2
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        space()
        action = button("", true, ::enter)
        update()
        if (onboarding && connectedAI) button("Finish setup", true) { finishSetup() }
        if (aiAvailable) {
            if (!onboarding) {
                val other = BluControl.keyModelName?.takeIf { BluControl.accountName == null }
                button(other ?: "Anthropic, DeepSeek or your own server") {
                    startActivity(if (other == null) BluControl.moreProviders(this) else BluControl.models(this))
                }
            }
            if (BluControl.agentMode(this))
                center("Agent mode is on. During a task, your model can read the app on screen.", 13, muted)
        }
    }

    private fun providerHeader(option: ProviderChoice) {
        nav("Providers") { showPage("providers") }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(option.icon(this), dp(40), dp(40))
        row.addView(label(option.title, 28, fg, true).apply { setPadding(dp(14), 0, 0, 0) })
        add(row, gap = 20)
    }

    private fun linkedModel(option: ProviderChoice) =
        "Connected to ${option.title} · ${BluControl.standbyModel(option.title) ?: BluControl.keyModelName}"

    /** AgentRouter and NVIDIA both take one key and offer a list of models. */
    private fun routerSetup() {
        val option = if (selectedCard == ProviderChoice.NVIDIA) ProviderChoice.NVIDIA else ProviderChoice.ROUTER
        val nvidia = option == ProviderChoice.NVIDIA
        val name = option.title
        providerHeader(option)
        if (standbySetup(name)) return
        if (connectedTo(option)) {
            text("Connected · $name · ${BluControl.keyModelName}")
            button("Change model") { startActivity(BluControl.models(this)) }
            button("Disconnect $name") {
                BluControl.forgetProvider()
                showPage("providers")
            }
            return
        }
        text(
            if (nvidia) "Sign in at build.nvidia.com and choose Get API key. The free key has a request limit each minute."
            else "Create a key named Freefall and choose No expiration. Blu only uses models listed as free.",
            15,
        )
        val site = if (nvidia) "https://build.nvidia.com/settings/api-keys" else "https://agentrouter.org/console/token"
        button("Open $name") {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(site))) }
                .onFailure { sky.show("Open ${android.net.Uri.parse(site).host} in a browser.") }
        }
        val field = secret("Paste your $name key")
        text("Your key is saved encrypted on this phone until you disconnect.", 14)
        text("Your phone understands speech itself. Until your languages are downloaded, mic taps use Android’s speech service, which may process audio online.", 14)
        val feedback = text("", 14, accent)
        button("Connect $name", true) {
            if (router != null) return@button
            val key = field.text.toString().trim()
            if (key.length < 16 || !key.startsWith(if (nvidia) "nvapi-" else "sk-")) {
                field.error = if (nvidia) "An NVIDIA key starts with nvapi-" else "Enter an AgentRouter key"
                return@button
            }
            field.text.clear()
            val check = dev.mufasaxz.freefall.control.AgentRouterSetup(nvidia)
            router = check
            feedback.text = "Checking available models…"
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) { runCatching { check.verify(key) } }
                if (router !== check || sky.ui !== this@Main || !sky.unlocked || page != "router")
                    return@launch
                router = null
                result
                    .mapCatching { check.connect() }
                    .onSuccess { connectedProvider() }
                    .onFailure {
                        feedback.text =
                            (it as? CloudVoice.Failure)?.detail
                                ?: "Check your $name key and connection."
                    }
            }
        }
    }

    private val museScan =
        registerForActivityResult(ScanContract()) { result ->
            val data = result.contents ?: return@registerForActivityResult
            importMuse { data.byteInputStream() }
        }
    private val museFile =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri?.scheme == "content") importMuse { contentResolver.openInputStream(uri) }
        }

    private fun importMuse(read: () -> java.io.InputStream?) {
        if (page != "muse" || sky.muse.paired || !sky.unlocked || museJob?.isActive == true) return
        museStatus?.text = "Checking with Muse…"
        museJob =
            lifecycleScope.launch {
                val message = sky.muse.importPairing(read)
                if (page != "muse" || !sky.unlocked) return@launch
                if (sky.muse.paired) {
                    sky.muse.sync()
                    showPage("muse")
                } else museStatus?.text = message
            }
    }

    private fun stopPairing() {
        museJob?.cancel()
        museJob = null
        pairing?.stop()
        pairing = null
        museStatus = null
    }

    private fun museSetup() {
        providerHeader(ProviderChoice.MUSE)
        val link = sky.muse
        if (link.paired) {
            val state = text(link.state.value, 16, accent)
            switchRow("Use Muse first", link.preferred) { on ->
                link.setPreferred(on)
                showPage("muse")
            }
            text(
                "Blu sends requests and voice notes to your paired Muse. Wake detection stays on this phone.",
                14,
                gap = 0,
            )
            if (link.preferred && aiAvailable) {
                switchRow("Share visible controls", link.controls) { link.shareControls(it) }
                text("Include button labels during tasks. Screenshots stay off.", 14, gap = 0)
            }
            val done =
                button(if (onboarding) "Finish setup" else "Done", true) { connectedProvider() }
            button("Disconnect Muse") {
                link.forget()
                showPage("providers")
            }
            museJob =
                lifecycleScope.launch {
                    link.state.collect {
                        state.text = it
                        done.isEnabled = !onboarding || connectedAI
                        done.alpha = if (done.isEnabled) 1f else .5f
                        if (!link.paired && page == "muse") showPage("muse")
                    }
                }
            return
        }
        text(
            "Pair your Muse account for voice, chat and tasks. Muse receives your requests and voice notes first.",
            15,
        )
        button("Scan Muse Pair QR", true) {
            runCatching {
                    museScan.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setBeepEnabled(false)
                            .setPrompt("Scan your private Muse Pair code")
                    )
                }
                .onFailure { museStatus?.text = "Camera unavailable. Use a pairing file." }
        }
        button("Choose pairing file") {
            runCatching { museFile.launch("*/*") }
                .onFailure { museStatus?.text = "No file picker found." }
        }
        tag("WITH ANOTHER PHONE")
        text("Get your SDK token. In Muse on the other phone, open Devices and add Freefall.", 14)
        button("Get Muse SDK token") {
            runCatching {
                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://gadgets.muse.ai/settings/sdk-tokens"),
                        )
                    )
                }
                .onFailure { museStatus?.text = "Visit gadgets.muse.ai to get a token." }
        }
        val input = secret("Private Muse SDK token")
        val status = text("", 14, accent)
        museStatus = status
        button("Pair by Bluetooth") {
            if (pairing != null || museJob?.isActive == true) return@button
            val permissions =
                if (Build.VERSION.SDK_INT >= 31) listOf(BLUETOOTH_CONNECT, BLUETOOTH_ADVERTISE)
                else emptyList()
            request(permissions) {
                if (page != "muse" || !sky.unlocked || isDestroyed || link.paired) return@request
                if (permissions.any { !granted(it) }) {
                    status.text = "Allow Nearby devices to pair."
                    return@request
                }
                val token = dev.mufasaxz.freefall.muse.core.pairing.PairingStart.pasted(input.text)
                if (token == null) {
                    input.error = "Check your Muse SDK token"
                    return@request
                }
                input.text.clear()
                val peripheral =
                    runCatching { BlePairingPeripheral(applicationContext, token, link::save) }
                        .getOrNull()
                if (peripheral == null) {
                    status.text = "Bluetooth pairing unavailable."
                    return@request
                }
                pairing = peripheral
                if (runCatching { peripheral.start() }.isFailure) {
                    peripheral.stop()
                    pairing = null
                    status.text = "Turn on Bluetooth and try again."
                    return@request
                }
                museJob =
                    lifecycleScope.launch {
                        peripheral.state.collect { event ->
                            when (event) {
                                BlePairingPeripheral.State.Advertising ->
                                    status.text = "Ready to add in Muse…"
                                BlePairingPeripheral.State.Connected ->
                                    status.text = "Approve the connection in Muse."
                                is BlePairingPeripheral.State.Paired -> {
                                    pairing = null
                                    link.sync()
                                    showPage("muse")
                                }
                                is BlePairingPeripheral.State.Failed -> {
                                    peripheral.stop()
                                    pairing = null
                                    status.text = "Pairing stopped. Check Bluetooth or use a file."
                                    this.cancel()
                                }
                                else -> Unit
                            }
                        }
                    }
            }
        }
    }

    private var selectedAI = CloudVoice.Provider.GEMINI

    private fun aiParent() =
        when {
            aiFromSettings -> "settings"
            prefs.getBoolean("setup", false) -> "home"
            else -> "access"
        }

    internal fun localNotice(note: String) {
        prepareSpeech()
        oneShot?.say(note)
    }

    internal fun connectionChanged() {
        if (page in setOf("ai", "backup")) showPage(if (page == "backup") "ai" else page)
        else refresh()
    }

    private fun aiSetup() {
        val backup = page == "backup" && CloudVoice.connected
        fun back() = showPage(if (backup) "ai" else "providers")
        if (backup) nav("Back") { back() } else providerHeader(selectedCard)
        val provider = selectedAI
        val name = provider.label
        val google = provider == CloudVoice.Provider.GEMINI
        if (!backup && (if (google) standbySetup("Gemini") else standbySetup("OpenAI", "ChatGPT"))) return
        val company = if (google) "Google" else "OpenAI"
        val disclosure =
            "Your phone understands you by itself. $company receives Blu’s replies to speak them, and your voice only if you let $name listen too. API fees may apply."
        if (CloudVoice.provider == provider && !backup) {
            text("${BluControl.keyModelName}  ·  This session", 16, accent)
            val spare = CloudVoice.backupProvider
            if (spare == null) {
                button("Add backup key") {
                    selectedAI = provider
                    showPage("backup")
                }
            } else {
                button("Backup · ${spare.label}   /   Remove") {
                    CloudVoice.removeBackup()
                    showPage("ai")
                }
            }
            tag("VOICE")
            text(disclosure)
            switchRow("Speak with $name", CloudVoice.speaks) { CloudVoice.speak(it) }
            switchRow("Listen with $name", CloudVoice.listens) { CloudVoice.listen(it) }
            if (CloudVoice().talks || LiveChat.phone(sky) != null) {
                liveSwitch("After a mic tap, Blu hears each sentence until you say stop or stay quiet for a minute.")
            }
            BluControl.live(this)?.let { live ->
                button("Live voice and screen") { startActivity(live) }
            }
            space()
            button("Disconnect $name") {
                sky.recent.clear()
                CloudVoice.disconnect()
                sky.show("")
                back()
            }
            return
        }
        if (!backup && !google && aiAvailable) {
            if (BluControl.accountName == "ChatGPT") {
                text("${BluControl.keyModelName}  ·  Connected", 16, accent)
                button("Change model") { startActivity(BluControl.models(this)) }
                if (LiveChat.phone(sky) != null) {
                    liveSwitch("After a mic tap, your phone hears each sentence until you say stop or stay quiet for a minute.")
                }
                button("Disconnect ChatGPT") {
                    BluControl.forgetProvider()
                    back()
                }
                return
            }
            button("Continue with ChatGPT", true) {
                awaitingChatGpt = true
                startActivity(BluControl.chatGpt(this))
            }
            text("Your phone understands speech itself. Until your languages are downloaded, mic taps use Android’s speech service, which may process audio online.", 14)
            tag("OR USE AN OPENAI KEY")
        }
        if (backup) {
            title("Add backup key")
            text(
                if (backup)
                    "When this key fails, Blu switches and retries the request with the new one."
                else "Choose a provider for chat and tasks.",
                16,
            )
            val providers = LinearLayout(this).apply { isBaselineAligned = false }
            CloudVoice.Provider.entries.forEach { choice ->
                val chosen = choice == provider
                providers.addView(
                    label(choice.label, 16, if (chosen) night else fg, true).apply {
                        isSelected = chosen
                        isFocusable = true
                        gravity = Gravity.CENTER
                        background = glass(24, chosen)
                        setOnClickListener {
                            if (!chosen) {
                                selectedAI = choice
                                showPage(page)
                            }
                        }
                    },
                    LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        if (providers.childCount > 0) marginStart = dp(8)
                    },
                )
            }
            add(providers, gap = 20)
        }
        text(
            if (google) "Gemini has a limited free tier. Google may charge for paid usage."
            else "Use an OpenAI API key. API usage is billed separately from ChatGPT.",
            14,
        )
        button(if (google) "Sign in to Google AI Studio" else "Get an OpenAI API key") {
            runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(provider.keys)))
                }
                .onFailure {
                    Toast.makeText(this, "Open ${provider.keys} in a browser.", Toast.LENGTH_LONG)
                        .show()
                }
        }
        val input = secret("Paste your $name key")
        val opt = switchRow("Listen with $name", false) {}
        text(disclosure, 14, gap = 0)
        space()
        text(
            "$company receives requests and photos you send. Chat can include four turns from this connection. Your key is saved encrypted on this phone until you disconnect.",
            14,
        )
        val notice =
            text("", 14, accent, 4).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        button("Connect $name", true) {
                if (verification != null) return@button
                val key = input.text.toString().trim()
                if (!provider.accepts(key)) {
                    input.error = "Check your $name API key and provider"
                    return@button
                }
                input.text.clear()
                getSystemService(InputMethodManager::class.java)
                    .hideSoftInputFromWindow(input.windowToken, 0)
                val listen = opt.isChecked
                val client = CloudVoice(provider)
                verification = client
                notice.text = "Checking available models…"
                kotlin.concurrent.thread(name = "Verify AI access") {
                    val result = runCatching { client.verify(key) }
                    runOnUiThread {
                        if (
                            verification !== client ||
                                !sky.unlocked ||
                                sky.ui !== this ||
                                page !in setOf("ai", "backup")
                        )
                            return@runOnUiThread
                        verification = null
                        result
                            .mapCatching { model -> client.connect(key, model, listen, backup) }
                            .onSuccess {
                                sky.show("")
                                if (backup) {
                                    selectedAI = CloudVoice.provider ?: selectedAI
                                    back()
                                } else connectedProvider()
                            }
                            .onFailure { error ->
                                notice.text =
                                    (error as? CloudVoice.Failure)?.detail
                                        ?: "Couldn’t reach $company. Check your connection."
                            }
                    }
                }
            }
            .filterTouchesWhenObscured = true
    }

    private fun home() {
        brand()
        connectShortcut =
            center(
                    "Connect AI",
                    15,
                    if (colors.dark) 0xfff3ecff.toInt() else 0xff493172.toInt(),
                    true,
                )
                .apply {
                    minHeight = dp(48)
                    isFocusable = true
                    visibility =
                        if (sky.muse.preferred || BluControl.modelName != null) View.GONE
                        else View.VISIBLE
                    setOnClickListener { showPage("providers") }
                }
        art = BluIntro(this, false, chat = true).apply { onReaction = ::tickleLine; activityTalks = { oneShot?.speaking == true } }
        // Blu fills the spare height, and gives it up for the keyboard or a longer message.
        content.addView(art, LinearLayout.LayoutParams(-1, dp(104), 1f))
        caption =
            center("Blu is listening…", 13, muted).apply {
                visibility = View.GONE
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        headline =
            HomePrompt(this).apply {
                typeface = font
                fontVariationSettings = "'opsz' 36, 'wght' 560"
                if (resources.configuration.screenWidthDp >= 600)
                    gravity = Gravity.CENTER_HORIZONTAL
                textSize = 38f
                letterSpacing = -.048f
                setLineSpacing(0f, .94f)
                includeFontPadding = false
                setTextColor(fg)
                accessibilityHeading()
                add(this, gap = 6)
            }
        status =
            text("", 16, muted, 12).apply {
                if (resources.configuration.screenWidthDp >= 600)
                    gravity = Gravity.CENTER_HORIZONTAL
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                maxLines = 3
                ellipsize = android.text.TextUtils.TruncateAt.END
                setOnClickListener {
                    if (
                        sky.status.isEmpty() &&
                            sky.screen == null &&
                            !Settings.canDrawOverlays(this@Main) &&
                            sky.session?.ready == true
                    )
                        borderPermission()
                    else if (sky.status.isNotEmpty())
                        AlertDialog.Builder(this@Main)
                            .setMessage(sky.status)
                            .setPositiveButton("Close", null)
                            .show()
                }
            }
        transcript =
            center("", 15, accent, true).apply {
                background = glass(22)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                visibility = View.GONE
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                minHeight = dp(48)
                setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, R.drawable.pencil, 0)
                androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(
                    this,
                    android.content.res.ColorStateList.valueOf(accent),
                )
                setOnClickListener {
                    val value = text.toString()
                    sky.drawing.clear()
                    stopInput()
                    sky.session?.pause()
                    editor?.apply {
                        setText(value)
                        setSelection(length())
                        requestFocus()
                        getSystemService(InputMethodManager::class.java).showSoftInput(this, 0)
                    }
                    visibility = View.GONE
                }
            }
        space()
        val phones =
            label("Phones", 14, fg, true).apply {
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                background = glass(25)
                setPadding(dp(19), 0, dp(19), 0)
                val glyph =
                    getDrawable(R.drawable.phones)!!.mutate().apply {
                        setTint(accent)
                        setBounds(0, 0, dp(19), dp(19))
                    }
                setCompoundDrawablesRelative(glyph, null, null, null)
                compoundDrawablePadding = dp(8)
                isFocusable = true
                setOnClickListener { showPage("devices") }
            }
        phonesPill = phones
        fun pickPhoto() {
            stopInput()
            runCatching { imagePicker.launch("image/*") }
                .onFailure { sky.show("No photo picker available.") }
        }
        val row = Composer(this).apply { composer = this }
        val input =
            EditText(this).apply {
                hint = sky.named("Ask Blu anything")
                typeface = font
                isSaveEnabled = false
                setHintTextColor(muted)
                setTextColor(fg)
                textSize = 17f
                background = null
                setSingleLine()
                filters = arrayOf(InputFilter.LengthFilter(1500))
                imeOptions =
                    EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                if (Build.VERSION.SDK_INT >= 30)
                    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
        editor = input
        input.setOnFocusChangeListener { _, _ -> refresh() }
        fun go() {
            if (loadingImage?.isActive == true) {
                sky.show("Opening photo…")
                return
            }
            val request = input.text.toString()
            if (request.isBlank()) {
                if (sky.engine.sketching) {
                    sky.engine.cancelInk()
                    return
                }
                if (
                    voiceTap != null ||
                        direct?.isListening == true ||
                        modelRequest?.busy == true ||
                        replying
                ) {
                    stopInput()
                    sky.show("")
                } else if (sky.active) sky.session?.pause() else listenOnce()
                return
            }
            endSpeech()
            sky.session?.silence()
            stopInput()
            spoke = false
            heard("")
            input.text.clear()
            input.clearFocus()
            getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(input.windowToken, 0)
            sky.engine.run(request)
        }
        input.setOnEditorActionListener { _, id, event ->
            if (
                event != null &&
                    event.keyCode in listOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
            ) {
                if (
                    event.action == KeyEvent.ACTION_DOWN &&
                        event.repeatCount == 0 &&
                        input.text.isNotBlank()
                )
                    go()
                true
            } else if (id == EditorInfo.IME_ACTION_SEND) {
                go()
                true
            } else false
        }
        input.doAfterTextChanged {
            if (!it.isNullOrBlank()) {
                endSpeech()
                if (example != null) {
                    heard("")
                    sky.show("")
                }
            }
            if (!it.isNullOrBlank() && (voiceTap != null || direct != null)) {
                stopInput()
                sky.show("")
            }
            art?.typing = !it.isNullOrBlank()
            refresh()
        }
        val action = icon(R.drawable.mic, "Microphone", true) { go() }
        mic = action
        fun quiet(drawable: Int, words: String, click: () -> Unit) =
            icon(drawable, words, action = click).apply {
                background = null
                setColorFilter(muted)
            }
        row.apply {
            plus = icon(R.drawable.plus, "Attach image") { pickPhoto() }.apply { background = null }
            this.input = input
            mic = action
            keyboard =
                quiet(R.drawable.keyboard, "Type instead") {
                    endListening()
                    input.requestFocus()
                    getSystemService(InputMethodManager::class.java).showSoftInput(input, 0)
                }
            finish =
                quiet(R.drawable.send, "Finish speaking") {
                    voiceTap?.finish() ?: direct?.finish() ?: sky.show("Pause when you’re done.")
                }
            level = { sky.level }
            place(plus, input, keyboard, finish, action)
        }
        content.addView(
            phones,
            LinearLayout.LayoutParams(-2, dp(48)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(10)
            },
        )
        content.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        arrange(false)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            // Words first, then the box rising from the foot of the window.
            row.translationY = dp(190).toFloat()
            row.animate()
                .translationY(0f)
                .setStartDelay(560L)
                .setDuration(720L)
                .setInterpolator(settle)
                .start()
        }
    }

    fun borderPermission() {
        confirm(
            "Show drawings over apps?",
            "Allow Freefall to show temporary drawings and the listening wave. You can still touch the app underneath. This permission alone cannot read your screen or press buttons.",
        ) {
            val i =
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName"),
                )
            runCatching { startActivity(i) }.onFailure { showPage("access") }
        }
    }

    private fun privateApps() {
        val selected = dev.mufasaxz.freefall.control.PrivateApps.get(this).toMutableSet()
        lifecycleScope.launch {
            val choices =
                withContext(Dispatchers.IO) {
                    packageManager
                        .queryIntentActivities(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                            0,
                        )
                        .filter { it.activityInfo.packageName != packageName }
                        .map {
                            it.activityInfo.packageName to it.loadLabel(packageManager).toString()
                        }
                        .distinctBy { it.first }
                        .sortedBy { it.second.lowercase() }
                }
            if (page != "android" || sky.ui !== this@Main) return@launch
            val duplicate = choices.groupingBy { it.second }.eachCount()
            AlertDialog.Builder(this@Main)
                .setTitle("Exclude apps")
                .setMultiChoiceItems(
                    choices
                        .map { (pkg, name) -> if (duplicate[name] == 1) name else "$name · $pkg" }
                        .toTypedArray(),
                    BooleanArray(choices.size) { choices[it].first in selected },
                ) { _, i, checked ->
                    if (checked) selected.add(choices[i].first)
                    else selected.remove(choices[i].first)
                }
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save") { _, _ ->
                    if (selected.isNotEmpty()) {
                        if (aiAvailable) BluControl.stop()
                        sky.engine.cancel()
                        sky.screen?.clear()
                    }
                    dev.mufasaxz.freefall.control.PrivateApps.save(this@Main, selected)
                    showPage("android")
                }
                .show()
        }
    }

    private fun activityReport() {
        val entries = sky.activityLog.items()
        val report =
            entries.joinToString("\n\n") {
                "${it.kind.title}   ·   ${it.millis} ms\n${it.outcome.title}"
            }
        AlertDialog.Builder(this)
            .setTitle("Recent actions")
            .setMessage(report.ifEmpty { "No actions since unlock." })
            .setPositiveButton("Close", null)
            .apply {
                if (entries.isNotEmpty())
                    setNegativeButton("Clear") { _, _ -> sky.activityLog.clear() }
            }
            .show()
    }

    private fun settings() {
        if (page == "settings") {
            nav("Home") { showPage("home") }
            title("Settings")
            tag("ASSISTANT")
            add(CharacterPicker(this, Persona.of(sky.voice), ::wear), gap = 10)
            if (!sky.ultron) tag("APPEARANCE")
            val options = listOf("Day", "Night")
            val selection = prefs.getString("theme", "Night")
            val group =
                com.google.android.material.button.MaterialButtonToggleGroup(this).apply {
                    isSingleSelection = true
                    isSelectionRequired = true
                }
            options.forEach { option ->
                val chosen = selection == option
                val button =
                    com.google.android.material.button.MaterialButton(this).apply {
                        id = View.generateViewId()
                        text = option
                        textSize = 13f
                        isAllCaps = false
                        minWidth = 0
                        minHeight = dp(54)
                        setPadding(dp(2), 0, dp(2), 0)
                        backgroundTintList =
                            android.content.res.ColorStateList.valueOf(
                                if (chosen) accent else colors.card
                            )
                        setTextColor(if (chosen) night else fg)
                        strokeWidth = 0
                        setOnClickListener {
                            if (!chosen) {
                                prefs.edit().putString("theme", option).apply()
                                sky.syncStatus()
                                recreate()
                            }
                        }
                    }
                group.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
                if (chosen) group.check(button.id)
            }
            if (!sky.ultron) add(group)
        } else nav("Settings") { showPage("settings") }
        fun section(name: String): LinearLayout {
            tag(name)
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = glass(24)
                clipToOutline = true
                add(this, gap = 8)
            }
        }
        fun LinearLayout.setting(
            icon: Int,
            title: String,
            details: String = "",
            key: String? = null,
            on: Boolean? = null,
            changed: (Boolean) -> Unit = {},
            action: () -> Unit = {},
        ): TextView {
            if (childCount > 0)
                addView(
                    View(this@Main).apply { setBackgroundColor((fg and 0xffffff) or 0x1c000000) },
                    LinearLayout.LayoutParams(-1, 1).apply {
                        marginStart = dp(64)
                        marginEnd = dp(16)
                    },
                )
            val row =
                LinearLayout(this@Main).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(66)
                    setPadding(dp(14), dp(14), dp(14), dp(14))
                    background =
                        RippleDrawable(
                            android.content.res.ColorStateList.valueOf(
                                (accent and 0xffffff) or 0x20000000
                            ),
                            null,
                            ColorDrawable(Color.WHITE),
                        )
                }
            val glyph =
                ImageView(this@Main).apply {
                    setImageResource(icon)
                    setColorFilter(accent)
                    background =
                        GradientDrawable().apply {
                            cornerRadius = dp(13).toFloat()
                            setColor(this@Main.colors.halo)
                        }
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                }
            row.addView(glyph, dp(38), dp(38))
            val heading = label(title, 16, fg, true)
            val detail = label(details, 13, muted)
            val copy =
                LinearLayout(this@Main).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), 0, dp(8), 0)
                    addView(heading)
                    if (details.isNotBlank())
                        addView(
                            detail,
                            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) },
                        )
                }
            row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
            if (key != null || on != null) {
                val toggle =
                    com.google.android.material.materialswitch.MaterialSwitch(this@Main).apply {
                        thumbTintList =
                            android.content.res.ColorStateList(
                                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                                intArrayOf(colors.onAccent, colors.muted),
                            )
                        trackTintList =
                            android.content.res.ColorStateList(
                                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                                intArrayOf(colors.accent, colors.halo),
                            )
                        isChecked = on ?: prefs.getBoolean(key, key != "review")
                        contentDescription = title
                        setOnCheckedChangeListener { _, on ->
                            if (key != null) prefs.edit().putBoolean(key, on).apply()
                            changed(on)
                        }
                    }
                row.addView(toggle)
                row.setOnClickListener { toggle.performClick() }
            } else {
                row.addView(
                    label("›", 25, muted).apply {
                        gravity = Gravity.CENTER
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    dp(24),
                    -2,
                )
                row.setOnClickListener { action() }
            }
            addView(row, -1, -2)
            return detail
        }
        if (page == "settings") {
            val behavior = section("FREEFALL")
            behavior.setting(
                R.drawable.bubble,
                "AI model",
                when {
                    sky.muse.preferred -> "Muse  ·  ${sky.muse.state.value}"
                    BluControl.modelName == null -> "Connect a provider"
                    BluControl.accountName == null -> BluControl.modelName.orEmpty()
                    else -> BluControl.readerNames
                },
            ) {
                showPage("providers")
            }
            behavior.setting(R.drawable.wave, "Voice & listening", accentLabel()) {
                showPage("listening")
            }
            if (aiAvailable)
                behavior.setting(
                    R.drawable.assistant,
                    "Agent mode",
                    "Your model reads the app on screen to finish a task.",
                    on = BluControl.agentMode(this),
                    changed = { BluControl.setAgentMode(this, it) },
                )
            behavior.setting(
                R.drawable.shield,
                "Preview before acting",
                "Ask before sending, typing or tapping.",
                "review",
            )
            if (Build.VERSION.SDK_INT >= 31)
                floatLabel =
                    behavior.setting(
                        R.drawable.float_blu,
                        "Float Blu",
                        "Show Blu over other apps",
                    ) {
                        floatRequested = !BluControl.connected
                        BluControl.toggle(this)
                        refresh()
                    }
            behavior.setting(
                R.drawable.assistant,
                "Android controls",
                "Permissions, privacy and shortcuts",
            ) {
                showPage("android")
            }
            return
        }
        if (page == "listening") {
            title("Voice & listening")
            art =
                BluIntro(this, false).also {
                    it.visibility = View.GONE
                    add(it, 148, 6)
                }
            val micStatus = label("", 15, fg, true)
            val strip =
                LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background = glass(24)
                    setPadding(dp(18), dp(10), dp(18), dp(10))
                    addView(micStatus, LinearLayout.LayoutParams(0, -2, 1f))
                    val bars = MicMeter(this@Main, micStatus)
                    addView(bars, dp(90), dp(40))
                    meter = bars
                }
            add(strip, gap = 16)
            meter?.refresh()
            val behavior = section("SPEECH")
            val voice = behavior
            voice.setting(R.drawable.mic, "Language", accentLabel()) { chooseAccent() }
            voice.setting(R.drawable.globe, "Languages you speak", spokenLabel()) { chooseSpoken() }
            voice.setting(
                R.drawable.wave,
                "Online English speech",
                "Use Android’s speech service when your languages aren’t on this phone. It may process audio online.",
                "androidSpeech",
            )
            behavior.setting(
                R.drawable.mic,
                "Keep listening after a task",
                "Say the next thing without the wake name.",
                "followUp",
                changed = { if (aiAvailable) BluControl.setKeepListening(this, it) },
            )
            behavior.setting(
                R.drawable.wave,
                "Wake name & phone name",
                "${sky.wake}  ·  ${sky.savedName}",
            ) {
                showPage("names")
            }
            voiceLabel =
                button("End session") {
                    if (sky.session?.listening == true) {
                        sky.stopListening()
                        showPage("home")
                    } else voice()
                }
            return
        }
        title("Android controls")
        val system = section("ANDROID")
        val access = if (sky.screen == null) "Screen assistance off" else "Screen assistance on"
        system.setting(R.drawable.shield, "Permissions", access) { showPage("access") }
        val excluded = dev.mufasaxz.freefall.control.PrivateApps.get(this).size
        system.setting(
            R.drawable.shield,
            "Excluded apps",
            if (excluded == 0) "Pause screen control for private apps"
            else "$excluded excluded · Full-screen sharing off",
        ) {
            privateApps()
        }
        system.setting(
            R.drawable.bubble,
            "Recent actions",
            "Timing and results only · Clears on lock",
        ) {
            activityReport()
        }
        val root = dev.mufasaxz.freefall.control.root.RootShell.ensure(this)
        system.setting(
            R.drawable.shield,
            "Root access",
            when {
                root.isGranted -> "Root commands available for Blu"
                root.isChecking -> "Checking root…"
                root.suPresent -> "Not granted · Tap to ask root"
                else -> "No root (su) on this phone"
            },
        ) {
            dev.mufasaxz.freefall.control.root.RootShell.request(this)
            Toast.makeText(this, "Confirm the root prompt, then check again", Toast.LENGTH_SHORT).show()
            showPage("settings")
        }
        val lsposed = dev.mufasaxz.freefall.lsposed.LsposedBridge.status(this)
        if (lsposed.frameworkConnected) {
            system.setting(
                R.drawable.shield,
                "Keep screen assistance on",
                "LSPosed guard · Restores Freefall's services if they are switched off",
                on = lsposed.guardEnabled,
                changed = { enabled ->
                    if (!dev.mufasaxz.freefall.lsposed.LsposedBridge.setGuardEnabled(this, enabled))
                        Toast.makeText(this, "LSPosed did not accept the change", Toast.LENGTH_SHORT).show()
                },
            )
        } else {
            system.setting(
                R.drawable.shield,
                "LSPosed access",
                "Enable Freefall in LSPosed (system scope) to unlock the accessibility guard",
            ) {
                Toast.makeText(
                    this,
                    "Open LSPosed, enable the Freefall module and pick the system scope.",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        if (aiAvailable && Build.VERSION.SDK_INT >= 34)
            system.setting(
                R.drawable.photo,
                "Share screenshots",
                "Agent mode also sends screen images, for apps that hide their text.",
                on = BluControl.screenshots(this),
                changed = { BluControl.setScreenshots(this, it) },
            )
        system.setting(R.drawable.assistant, "Default assistant") {
            val roles = getSystemService(android.app.role.RoleManager::class.java)
            val role = android.app.role.RoleManager.ROLE_ASSISTANT
            if (roles.isRoleAvailable(role) && !roles.isRoleHeld(role))
                startActivity(roles.createRequestRoleIntent(role))
            else startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
        if (Build.VERSION.SDK_INT >= 33)
            system.setting(R.drawable.blu_tile, "Add Quick Settings tile") {
                getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
                    ComponentName(this, VoiceTile::class.java),
                    "Freefall",
                    Icon.createWithResource(this, R.drawable.blu_tile),
                    mainExecutor,
                ) { result ->
                    val info =
                        when (result) {
                            android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                "Tile added"
                            android.app.StatusBarManager
                                .TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                "Freefall is already in Quick Settings"
                            else -> "You can add Freefall from Edit in Quick Settings"
                        }
                    Toast.makeText(this, info, Toast.LENGTH_SHORT).show()
                }
            }
        else
            system.setting(
                R.drawable.blu_tile,
                "Quick Settings tile",
                "Open Quick Settings, tap Edit and add Freefall.",
            ) {
                Toast.makeText(
                        this,
                        "Drag Freefall into your Quick Settings tiles.",
                        Toast.LENGTH_LONG,
                    )
                    .show()
            }
    }

    private var nearbyTab = false
    private var pairingError = ""

    private var transferArt: BluIntro? = null

    internal val showingFiles
        get() = page == "files" && sky.ui === this

    internal fun showFiles() {
        if (prefs.getBoolean("setup", false)) showPage("files")
    }

    internal fun leaveFiles() {
        if (page == "files" || page == "similar") showPage("home")
    }

    /** False when there is no photo to compare with. */
    internal fun findSimilar(request: SimilarPhotos): Boolean {
        val photo = attachment ?: return false
        val bitmap = photo.bitmap.copy(Bitmap.Config.ARGB_8888, false)
        request(GalleryBatch.missingAccess(::granted)) {
            if (GalleryBatch.missingAccess(::granted).isNotEmpty())
                return@request sky.show("Allow photo access to find similar pictures.")
            sky.engine.photos.start(request, bitmap, photo.uri)
        }
        return true
    }

    private var similarNote: TextView? = null
    private var similarGrid: PhotoGrid? = null

    internal fun showSimilar() {
        if (prefs.getBoolean("setup", false)) showPage("similar")
    }

    internal fun similarProgress() {
        val hunt = sky.engine.photos.hunt ?: return
        if (page != "similar") return
        similarNote?.text = "Checked ${hunt.checked} of ${hunt.total} photos on this phone"
        similarGrid?.show(hunt.found.take(12).map { it.uri })
    }

    private fun similarPage() {
        similarNote = null
        similarGrid = null
        val desk = sky.engine.photos
        val hunt = desk.hunt
        nav("Home") {
            desk.cancel()
            showPage("home")
        }
        if (hunt == null) {
            title("Similar photos")
            return
        }
        val head =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    ImageView(this@Main).apply {
                        setImageBitmap(hunt.photo)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = glass(18)
                        clipToOutline = true
                        contentDescription = "Your photo"
                    },
                    dp(72),
                    dp(72),
                )
                addView(
                    label(
                            if (hunt.searching) "Finding photos like this"
                            else if (hunt.found.isEmpty()) "Nothing similar here"
                            else "Photos like this",
                            25,
                            fg,
                            true,
                        )
                        .apply { setPadding(dp(16), 0, 0, 0) },
                    LinearLayout.LayoutParams(0, -2, 1f),
                )
            }
        add(head, gap = 8)
        similarNote =
            text(
                when {
                    hunt.searching -> "Checking photos on this phone…"
                    hunt.failed -> "This phone couldn’t run the photo match."
                    hunt.found.isEmpty() -> "Blu checked your newest photos. Try another picture."
                    else -> "Tap to add or remove. The closest are first."
                },
                15,
            )
        var send: TextView? = null
        fun caption() {
            val n = hunt.picked.size
            send?.apply {
                text =
                    if (n == 0) "Choose a photo"
                    else "Send $n" + if (hunt.target.isBlank()) "" else " to ${hunt.target}"
                isEnabled = n > 0
                alpha = if (n > 0) 1f else .5f
            }
        }
        val grid = PhotoGrid(this)
        similarGrid = grid
        if (!hunt.searching && hunt.found.isNotEmpty()) {
            grid.selected = hunt.picked
            grid.changed = ::caption
        }
        grid.show(hunt.found.map { it.uri })
        add(grid, gap = 14)
        if (!hunt.searching && hunt.found.isNotEmpty()) {
            send = button("Send", true) { desk.send() }
            caption()
        }
    }

    /** One file request, from the search across folders to the file itself. */
    private fun filesPage() {
        val desk = sky.engine.desk
        val hunt = desk.hunt
        nav("Home") {
            desk.cancel()
            showPage("home")
        }
        if (hunt == null) {
            title("Files")
            text("Say or type part of a file’s name, like “Find my resume and share it”.", 16)
            return
        }
        val where = hunt.sourceName?.let { " on $it" }.orEmpty()
        val wanted = hunt.task.name
        fun blu(scene: ActivityArt?, height: Int = 190) {
            art =
                BluIntro(this, greeting = false).apply {
                    if (scene != null) work(scene)
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
            add(art!!, height, 0)
        }
        fun sweep(searching: Boolean) =
            FolderSweep(this).also {
                it.searching = searching
                it.hits = hunt.found.groupingBy { f -> f.section }.eachCount()
                it.contentDescription =
                    if (searching) "Checking every folder"
                    else it.hits.entries.joinToString { (s, n) -> "$n in ${s.label}" }
                add(it, gap = 18)
            }
        fun details(file: FileFinder.Found) =
            listOfNotNull(
                    file.folder.trim('/').ifBlank { file.section.label }.takeLast(46),
                    if (file.size > 0) android.text.format.Formatter.formatShortFileSize(this, file.size)
                    else null,
                    if (file.modified > 0)
                        android.text.format.DateUtils.formatDateTime(
                            this,
                            file.modified * 1000,
                            android.text.format.DateUtils.FORMAT_ABBREV_ALL,
                        )
                    else null,
                )
                .joinToString("  ·  ")
        fun symbol(file: FileFinder.Found) =
            when {
                file.type?.startsWith("image/") == true -> R.drawable.photo
                file.type?.startsWith("audio/") == true -> R.drawable.wave
                else -> R.drawable.file
            }
        fun pickMyself() =
            button("Choose it myself") {
                runCatching { filePicker.launch(arrayOf("*/*")) }
                    .onFailure { sky.show("No file picker available.") }
            }
        when (hunt.stage) {
            FileDesk.Stage.ACCESS -> {
                blu(null, 210)
                title("Let Blu look in your files")
                text(
                    "To find “$wanted” by name, Freefall needs access to the files on this phone. Android calls this “All files access”.",
                    16,
                )
                text(
                    "Blu searches names on this phone only. A file leaves it when you ask Blu to share it, or when a phone you paired asks for one.",
                    15,
                )
                button("Allow file access", true) {
                    val pages = FileFinder.accessPages(this)
                    if (pages.isEmpty())
                        request(listOf(READ_EXTERNAL_STORAGE)) { desk.resumed() }
                    else if (pages.none { runCatching { startActivity(it) }.isSuccess })
                        sky.show("Turn on All files access for Freefall in Android settings.")
                }
                pickMyself()
            }
            FileDesk.Stage.SEARCHING -> {
                blu(if (hunt.chosen != null) ActivityArt.RECEIVE else ActivityArt.LOOK)
                title(if (hunt.chosen != null) "Getting your file" else "Looking for “$wanted”")
                text(hunt.note.ifBlank { "Checking every folder$where…" }, 16)
                if (hunt.chosen == null) sweep(true)
            }
            FileDesk.Stage.PICK -> {
                title(if (hunt.found.size == 1) "Is this it?" else "Which one?")
                text(
                    if (hunt.found.size == 1) "The closest name to “$wanted”$where."
                    else "${hunt.found.size} files match “$wanted”$where. Tap one and Blu does the rest.",
                    16,
                )
                for (file in hunt.found)
                    choice(symbol(file), file.name, details(file)) { desk.choose(file) }
                space()
            }
            FileDesk.Stage.NONE -> {
                blu(null)
                title("Not found")
                text(hunt.note.ifBlank { "Nothing named “$wanted”$where." }, 16)
                if (hunt.source == null) {
                    sweep(false)
                    pickMyself()
                }
            }
            FileDesk.Stage.READY -> {
                blu(ActivityArt.FOUND)
                val file = hunt.chosen ?: return
                title("Got it")
                val uri = file.uri
                choice(symbol(file), file.name, details(file)) { uri?.let(desk::open) }
                if (uri != null) {
                    button("Open", true) { desk.open(uri) }
                    button("Share") { desk.shareWithApps(uri) }
                }
            }
        }
    }

    private fun devices() {
        val mesh = sky.session?.mesh
        val peers = mesh?.peers.orEmpty()
        nav("Home") { showPage("home") }
        title("Phones")
        transferArt =
            BluIntro(this, false).apply {
                visibility = View.GONE
                add(this, 158, 0)
            }
        text("This phone  ·  ${sky.name}", 16, accent, 5, true)
        for ((name, link) in peers) {
            val current = mesh ?: continue
            val quick = current.quickAllowed(link)
            val policy = if (quick) "Quick commands on" else "Review each request"
            val alias = current.alias(link)
            val badge = if (name.equals(alias, true)) "" else "$alias  ·  "
            choice(R.drawable.phones, name, "$badge${link.transport}  ·  $policy") {
                val version = current.grantVersion
                val actions =
                    arrayOf(
                        "Ask Blu on $name",
                        if (sky.reviews) "Preview before acting is on"
                        else if (quick) "Turn off quick commands" else "Allow quick commands",
                        "Disconnect",
                        "Rename on this phone",
                        if (current.files.auto(link)) "Ask before saving files"
                        else "Receive files automatically",
                    )
                AlertDialog.Builder(this)
                    .setTitle(name)
                    .setItems(actions) { _, index ->
                        if (
                            !sky.unlocked ||
                                current.grantVersion != version ||
                                current.peers[name] !== link
                        )
                            return@setItems
                        when (index) {
                            0 -> {
                                showPage("home")
                                editor?.apply {
                                    setText("On $name, ")
                                    setSelection(text.length)
                                    requestFocus()
                                    post {
                                        getSystemService(InputMethodManager::class.java)
                                            .showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                                    }
                                }
                            }
                            1 -> {
                                if (sky.reviews) {
                                    AlertDialog.Builder(this)
                                        .setTitle("Preview before acting")
                                        .setMessage(
                                            "To allow quick commands, turn off Preview before acting in Settings."
                                        )
                                        .setPositiveButton("OK", null)
                                        .show()
                                } else if (quick) {
                                    current.allowQuick(link, false)
                                    devicesChanged()
                                } else
                                    confirm(
                                        "Allow quick commands from $name?",
                                        "$name can open apps and Chrome tabs, minimize or resume Chrome and play music until you lock this phone or disconnect. Other tasks need approval.",
                                        accept = {
                                            if (
                                                sky.session?.mesh === current &&
                                                    current.grantVersion == version &&
                                                    current.peers[name] === link
                                            )
                                                current.allowQuick(link, true)
                                            devicesChanged()
                                        },
                                    )
                            }
                            2 -> current.disconnect(name)
                            4 ->
                                when {
                                    current.files.auto(link) -> {
                                        current.files.allow(link, false)
                                        sky.show("I’ll ask before saving files from $name.")
                                    }
                                    sky.reviews ->
                                        sky.show(
                                            "Preview before acting is on. I’ll ask before saving files."
                                        )
                                    else ->
                                        confirm(
                                            "Receive files from $name?",
                                            "Save files to Downloads / Freefall until this phone locks or disconnects.",
                                        ) {
                                            if (
                                                current.grantVersion == version &&
                                                    current.peers[name] === link
                                            ) {
                                                current.files.allow(link, true)
                                                sky.show(
                                                    "Files from $name will save automatically."
                                                )
                                            }
                                        }
                                }
                            3 -> {
                                val field =
                                    EditText(this).apply {
                                        setSingleLine()
                                        filters = arrayOf(InputFilter.LengthFilter(24))
                                        setText(name)
                                        selectAll()
                                    }
                                AlertDialog.Builder(this)
                                    .setTitle("Rename $alias")
                                    .setView(field)
                                    .setNegativeButton("Cancel", null)
                                    .setPositiveButton("Save") { _, _ ->
                                        if (
                                            current.grantVersion == version &&
                                                current.peers[name] === link &&
                                                !current.rename(link, field.text.toString())
                                        )
                                            sky.show("Use a unique name with letters or numbers.")
                                    }
                                    .show()
                            }
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
        }
        if (peers.isNotEmpty() && mesh?.canHost != true) {
            space()
            add(
                BluIntro(this, greeting = false).apply {
                    lesson = 2
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                },
                196,
                0,
            )
            center("Connected", 26, fg, true)
            center(
                "Try “Open YouTube and GitHub in separate tabs on ${peers.keys.first()}”. Keep both phones unlocked.",
                16,
                muted,
            )
            space()
            return
        }
        val tabs = LinearLayout(this).apply { isBaselineAligned = false }
        for (nearby in listOf(false, true)) {
            val selected = nearbyTab == nearby
            tabs.addView(
                label(
                        if (nearby) "Nearby" else "Local Wi-Fi",
                        15,
                        if (selected) night else fg,
                        true,
                    )
                    .apply {
                        gravity = Gravity.CENTER
                        isSelected = selected
                        background = glass(24, selected)
                        isFocusable = true
                        setOnClickListener {
                            if (!selected) {
                                mesh?.cancelPairing(notify = false)
                                pairingError = ""
                                nearbyTab = nearby
                                showPage("devices")
                            }
                        }
                    },
                LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (nearby) marginStart = dp(8) },
            )
        }
        add(tabs, gap = 20)
        if (nearbyTab) nearbyDevices(mesh) else wifiDevices(mesh)
    }

    private fun pairingNotice(mesh: Mesh?) {
        val message = pairingError.ifBlank { mesh?.pairingStatus.orEmpty() }
        if (message.isNotBlank())
            center(message, 15, accent, true).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
    }

    private fun wifiDevices(mesh: Mesh?) {
        val code = mesh?.invite
        if (code != null) {
            val target =
                ImageView(this).apply {
                    contentDescription = "Pairing QR code"
                    setBackgroundColor(Color.WHITE)
                }
            val size = dp(minOf(298, resources.configuration.screenWidthDp - 46).coerceAtLeast(180))
            content.addView(
                target,
                LinearLayout.LayoutParams(size, size).apply {
                    topMargin = dp(20)
                    gravity = Gravity.CENTER_HORIZONTAL
                },
            )
            kotlin.concurrent.thread(name = "Freefall pairing code") {
                val qr =
                    runCatching {
                            val side = size.coerceIn(256, 1024)
                            val pixels = PairCode.pixels(code, side)
                            Bitmap.createBitmap(pixels, side, side, Bitmap.Config.RGB_565)
                        }
                        .getOrNull()
                runOnUiThread {
                    if (target.parent === content && mesh.invite == code) {
                        if (qr != null) target.setImageBitmap(qr)
                        else mesh.cancelPairing("Couldn’t show this code. Try again.")
                    }
                }
            }
            pairingNotice(mesh)
            center("Only share this code with a phone you trust.", 14, muted)
            button("Refresh code", true) { mesh.host() }
            button("Close code") { mesh.cancelPairing() }
            return
        }
        space()
        val symbol =
            ImageView(this).apply {
                setImageResource(R.drawable.phones)
                setColorFilter(accent)
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(this@Main.colors.halo)
                    }
                setPadding(dp(21), dp(21), dp(21), dp(21))
            }
        content.addView(
            symbol,
            LinearLayout.LayoutParams(dp(88), dp(88)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        center("Pair with a code", 24, fg, true)
        center(
            "Connect both phones to the same Wi-Fi or hotspot. Show the code on one and scan it with the other.",
            15,
            muted,
        )
        pairingNotice(mesh)
        space()
        if (mesh != null && mesh.mode != Mesh.Mode.IDLE) {
            button("Cancel connection") { mesh.cancelPairing() }
        } else {
            button("Show pairing code", true) {
                pairingError = ""
                withSession { if (page == "devices" && !nearbyTab) it.host() }
            }
            if (mesh?.canJoin != false)
                button("Scan a code") {
                    pairingError = ""
                    request(listOf(CAMERA)) {
                        if (page != "devices" || nearbyTab) return@request
                        if (granted(CAMERA))
                            scanner.launch(
                                ScanOptions()
                                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt("Point at the Freefall code on the other phone")
                                    .setBeepEnabled(false)
                                    .setOrientationLocked(false)
                            )
                        else {
                            pairingError = "Allow camera access to scan the other phone’s code."
                            devicesChanged()
                        }
                    }
                }
        }
    }

    private fun nearbyDevices(mesh: Mesh?) {
        val scanning = mesh?.mode == Mesh.Mode.DISCOVERING
        val visible = mesh?.mode == Mesh.Mode.ADVERTISING
        val found = mesh?.found.orEmpty()
        when {
            mesh?.connecting == true ->
                add(BluIntro(this, false).apply { work(ActivityArt.PAIR) }, 184, 14)
            visible || found.isNotEmpty() ->
                add(
                    BluIntro(this, false).apply {
                        work(if (visible) ActivityArt.VISIBLE else ActivityArt.FOUND)
                    },
                    184,
                    14,
                )
            scanning -> add(NearbyRadar(this, true, emptyList()), 218, 14)
            else ->
                add(
                    ImageView(this).apply {
                        setImageResource(R.drawable.phones)
                        setColorFilter(accent)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    },
                    64,
                    36,
                )
        }
        center(
            when {
                mesh?.connecting == true -> "Pairing"
                visible -> "Visible nearby"
                found.isNotEmpty() -> "Phones nearby"
                scanning -> "Looking nearby"
                else -> "Pair without a code"
            },
            23,
            fg,
            true,
        )
        pairingNotice(mesh)
        if (!scanning && !visible) {
            center(
                "Make one phone visible, then scan on the other. Keep Bluetooth and Wi-Fi on.",
                15,
                muted,
            )
        }
        if (mesh != null && (scanning || visible)) {
            if (scanning && !mesh.connecting) {
                if (found.isEmpty()) center("On the other phone, choose Make visible.", 14, muted)
                for ((id, name) in found) choice(R.drawable.phones, name, "Tap to connect") {
                    mesh.choose(id)
                }
            }
            space()
            button(
                if (mesh.connecting) "Cancel pairing"
                else if (scanning) "Stop scanning" else "Stop sharing visibility"
            ) {
                mesh.cancelPairing()
            }
        } else {
            fun connect(host: Boolean) {
                pairingError = ""
                request(nearbyPermissions()) {
                    if (page != "devices" || !nearbyTab) return@request
                    if (!canNearby()) {
                        pairingError =
                            "Allow Nearby devices to find phones. On older Android versions, allow location too."
                        devicesChanged()
                        return@request
                    }
                    withSession {
                        if (page == "devices" && nearbyTab) {
                            if (host) it.advertise() else it.discover()
                        }
                    }
                }
            }
            space()
            if (mesh?.canJoin != false) button("Scan for phones", true) { connect(false) }
            button("Make visible", mesh?.canJoin == false) { connect(true) }
        }
        center("Only pair if the numbers match on both phones.", 13, muted)
    }

    private fun help() {
        nav("Settings") { showPage("settings") }
        title("Try saying")
        text(
            "Start with “Hey ${sky.wake}”. You have ${if(prefs.getBoolean("followUp",true))45 else 12} seconds for follow-ups. Say “stop” to interrupt or “end session” to turn off voice and links."
        )
        if (Commands.isDefaultWake(sky.wake)) text("You can also say “Hey Blu”.")
        tag("DRIVE & GUIDE")
        text(
            "Say “Guide mode” to have Blu point while you tap, or “Drive mode” to let Blu tap. Say “Highlight Search” to see a target. Say “stop” to take over."
        )
        text("Say “Show numbers”, then “Tap three”. Use “Hide numbers” to clear them.")
        text("Open Telegram, search for Study, open it, and read the latest post.")
        text("Take a photo from the back camera and send it to Rahul on WhatsApp.")
        text("Open Google and search for Lonavala then open the first result.")
        text("Open the second item. Or try “Dusra result kholo”.")
        text("Open Files then tap Downloads then switch to Photos then tap Albums.")
        text("Draw a heart on my home screen. Or try “Home screen pe ek heart banao”.")
        text(
            "Copy text from Phone 2 and paste it into Chrome on Phone 1. Confirm the note on each phone."
        )
        tag("CIRCLE TO SEARCH")
        text(
            "Tap + to attach a photo. Ask “Find similar shoes and compare prices” or say “Circle to Search” to select an area. Try “Generate an image of a forest” to create one."
        )
        text(
            "Try “Flipkart pe shirt search karo aur sabse sasta dikhao”. When the price card appears, say “Search this on Myntra” or “Add the 750 rupee one to my bag”. Check the item and price before adding it."
        )
        if (Build.VERSION.SDK_INT >= 31) {
            tag("BLU CONTROL")
            text(
                "Open Blu Control • Open phone tools • Use Blu to help me plan a day in Mumbai",
                16,
                fg,
            )
            text("Models, phone tools and Float Blu are in Settings.")
        }
        for ((name, example) in
            listOf(
                "BLU’S POINTER" to
                    "Click on Library then click on Albums • Click on Compose then type hello • Type lo-fi beats and click Search • Search Nova on Instagram and follow this user • Open message, type hi and send • Click on Photos on Phone 2",
                "IN ANY APP" to
                    "Say the names of visible controls. Try “Select Library then open Albums” or “Fill Title with Weekend plans”.",
                "CHATS" to
                    "Open Telegram and find the Physics channel • Open WhatsApp and send a message to Family saying I’m on my way",
                "MEDIA" to
                    "Open YouTube and search for PW lecture and open the channel videos • Take a photo and share it via Quick Share",
                "PHONE & TABLET" to
                    "Open the dialer • Call Riya • Decline the call • Put it on speaker • Mute the call • Hold the call • Resume the call • Increase volume • Lower brightness by 20 percent • Turn on the flashlight • Set a timer for 5 minutes",
                "APP STEPS" to
                    "Open Photos then tap Albums then scroll down • Open Maps and go to saved places",
                "CAMERA" to "Open camera and click a picture • Take a selfie",
                "PAIRED CAMERA" to
                    "Take a photo on Second Phone and send it back • Take a picture on Second Phone and share it via Telegram to Family",
                "NAVIGATION" to
                    "Open Maps then tap search • Go home • Scroll down • Show me where to tap compose",
                "GROUP CHATS" to
                    "Open Telegram then open the Study group and type See you at six and send it",
                "DRAWING" to
                    "Draw a cat on my screen • Draw a sun and a tree • Sketch Blu • Draw a happy face • Circle inbox • Draw an arrow to search • Write on screen hello • Clear",
                "FILES" to
                    "Find my resume and share it • Find budget on Phone 2 and send it to Phone 3 • With a photo attached: Send similar pics to a friend on Telegram",
                "STUDY" to
                    "Solve 2x + 3 = 11 • Attach a question and say Solve this • Then ask a doubt below the board",
                "MESSAGES" to "Read messages • Type see you at six • Tap send",
                "ONLINE" to
                    "Ask online what is a red dwarf • Ask Google why is the sky blue. The question goes to Wikipedia or Google. Only use these for public topics.",
                "ASSISTANCE" to "What can I do here? • Scan screen • What time is it?",
                "CHROME" to
                    "Open YouTube in one tab and GitHub in another • Add “on my other phone” to use the paired phone",
                "DEVICES" to
                    "Who is connected? • Open Telegram on my other phone • Open camera on Second Phone • Copy meeting time to Second Phone • Send a photo to Second Phone • Share a file",
            )) {
            tag(name)
            text(example, 16, fg)
        }
        text(
            "Blu uses your connected AI for questions and sketches. Try “Draw a sleeping kitten” offline."
        )
    }
}

internal fun attachment(context: Context, uri: android.net.Uri, fallback: String): Intent {
    val mime =
        runCatching { context.contentResolver.getType(uri) }
            .getOrNull()
            ?.takeIf {
                it.contains('/') &&
                    it != "*/*" &&
                    (fallback != "image/*" || it.startsWith("image/"))
            } ?: fallback
    return Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .apply { clipData = ClipData.newRawUri("Attachment", uri) }
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

/** Set while the window is rebuilt in new colours, so the new assistant can say hello. */
private var introduce = false
