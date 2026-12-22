package dev.mufasaxz.skydive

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
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class Main : ComponentActivity() {
    private val sky
        get() = application as Sky

    private val prefs
        get() = sky.prefs

    private lateinit var backdrop: Backdrop
    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var page = ""
    private var status: TextView? = null
    private var art: Particles? = null
    private var deviceLabel: TextView? = null
    private var mic: ImageButton? = null
    private var permissionLabel: TextView? = null
    private var nanoLabel: TextView? = null
    private var voiceLabel: TextView? = null
    private var headline: TextView? = null
    private var editor: EditText? = null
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
            result.contents?.let { raw -> withSession { it.join(raw, canNearby()) } }
        }
    private var fileTarget: String? = null
    private var fileApp: String? = null
    private var picking = false

    private var photo: Photo? = null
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

    fun checkPicker() {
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
                    Photo(this, ::connected, pending.selfie) { uri, reason ->
                        photo = null
                        if (uri != null && sky.unlocked && sky.ui === this) {
                            when {
                                !connected() ->
                                    sky.show("Photo saved. The requesting phone disconnected.")
                                app != null || target != null -> reviewCapture(uri, pending)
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
        fileTarget = target
        picking = true
        files.launch(arrayOf(type))
    }

    private fun reviewCapture(uri: android.net.Uri, request: Sky.Picker) {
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
        if (label == null) return sky.show("Photo saved. Sharing destination unavailable.")
        sky.show("Preparing photo for review…")
        kotlin.concurrent.thread(name = "Preview captured photo") {
            val bitmap = runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) {
                    decoder,
                    info,
                    _ ->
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
                    return@runOnUiThread sky.show(
                        "Saved the photo. Preview unavailable, so sharing stopped."
                    )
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
                                val intent =
                                    Intent(Intent.ACTION_SEND)
                                        .setType("image/jpeg")
                                        .setPackage(app)
                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                runCatching { startActivity(intent) }
                                    .onFailure { sky.show("$label can’t receive this photo.") }
                            }
                        }
                        .create()
                shareDialog = popup
                popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                popup.show()
                popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
                sky.show("Photo saved to Pictures.")
            }
        }
    }

    private fun quickShare(uri: android.net.Uri) {
        val send =
            Intent(Intent.ACTION_SEND)
                .setType(contentResolver.getType(uri) ?: "*/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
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

    private val files =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            picking = false
            if (sky.unlocked && uri != null) {
                if (quick) return@registerForActivityResult quickShare(uri)
                val target = fileTarget
                if (target == null) {
                    val share =
                        Intent(Intent.ACTION_SEND)
                            .setType(contentResolver.getType(uri) ?: "*/*")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if (fileApp != null) {
                        share.setPackage(fileApp)
                        if (share.resolveActivity(packageManager) == null) {
                            sky.show("That app can’t receive this file.")
                            return@registerForActivityResult
                        }
                        confirm(
                            "Share this file?",
                            "Send the selected file to " +
                                packageManager.getApplicationLabel(
                                    packageManager.getApplicationInfo(requireNotNull(fileApp), 0)
                                ) +
                                "?",
                        ) {
                            runCatching { startActivity(share) }
                                .onFailure { sky.show("Sharing unavailable.") }
                        }
                    } else startActivity(Intent.createChooser(share, "Share using"))
                } else
                    confirm(
                        "Send file?",
                        "Transfer the selected file to $target over the local link.",
                    ) {
                        sky.session?.mesh?.sendFile(target, uri)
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
        startForegroundService(Intent(this, Session::class.java).setAction("local"))
        fun waitForStart(retry: Int) {
            val service = sky.session
            if (service != null) next(service.mesh)
            else if (retry > 0) main.postDelayed({ waitForStart(retry - 1) }, 100)
        }
        waitForStart(25)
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
            text = s
            textSize = size.toFloat()
            setTextColor(color)
            typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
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

    fun confirm(title: String, body: String, reject: () -> Unit = {}, accept: () -> Unit) {
        if (isFinishing || isDestroyed || !sky.unlocked) return
        val popup =
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(body)
                .setNegativeButton("Cancel") { _, _ -> reject() }
                .setOnCancelListener { reject() }
                .setPositiveButton("Confirm") { _, _ -> if (sky.unlocked) accept() }
                .create()
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.show()
        popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(
            when (colors) {
                Palette.DARK -> R.style.SkyDark
                Palette.GEMINI -> R.style.SkyBlue
                Palette.LIGHT -> R.style.SkyTheme
            }
        )
        super.onCreate(savedInstanceState)
        window.navigationBarColor = colors.base
        window.statusBarColor = colors.base
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.dark
            isAppearanceLightNavigationBars = !colors.dark
        }
        quick = savedInstanceState?.getBoolean("quick") == true
        fileApp = savedInstanceState?.getString("app")
        fileTarget = savedInstanceState?.getString("target")
        picking = savedInstanceState?.getBoolean("picking") == true
        scroll =
            ScrollView(this).apply {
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
                if (ins.isVisible(WindowInsets.Type.ime()) && editor?.hasFocus() == true) {
                    v.post { if (editor?.hasFocus() == true) scroll.fullScroll(View.FOCUS_DOWN) }
                }
                ins
            }
        }
        content =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val margin = maxOf(dp(23), (resources.displayMetrics.widthPixels - dp(570)) / 2)
                setPadding(margin, dp(12), margin, dp(18))
            }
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
                    when (page) {
                        "home",
                        "welcome" -> moveTaskToBack(true)
                        "replay" -> showPage("settings")
                        "setup" -> showPage("welcome")
                        "access" ->
                            showPage(if (prefs.getBoolean("setup", false)) "settings" else "setup")
                        "names",
                        "help" -> showPage("settings")
                        else -> showPage("home")
                    }
                }
            },
        )
        val setup = prefs.getBoolean("setup", false)
        val requestedPage = startPage(intent)
        val initial =
            when {
                !setup -> "welcome"
                !prefs.getBoolean("metBlu", false) && requestedPage == null -> "welcome"
                !prefs.contains("handsFree") -> "access"
                else -> requestedPage ?: "home"
            }
        showPage(savedInstanceState?.getString("page") ?: initial)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("quick", quick)
        outState.putString("app", fileApp)
        outState.putString("target", fileTarget)
        outState.putBoolean("picking", picking)
        outState.putString("page", page)
    }

    private fun startPage(intent: Intent) =
        intent.getStringExtra("page")?.takeIf { it in setOf("home", "access", "devices", "help") }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (prefs.getBoolean("setup", false)) showPage(startPage(intent) ?: "home")
        if (sky.ui === this && hasWindowFocus()) checkPicker()
    }

    override fun onResume() {
        super.onResume()
        sky.ui = this
        sky.border.sync()
        if (
            sky.session?.listening != true &&
                prefs.getBoolean("handsFree", false) &&
                !prefs.getBoolean("voiceStopped", false) &&
                granted(RECORD_AUDIO) &&
                sky.unlocked
        ) {
            startForegroundService(Intent(this, Session::class.java).setAction("voice"))
        }
        devicesChanged()
        if (prefs.getBoolean("setup", false)) sky.engine.prepareModel(true)
        checkPicker()
    }

    override fun onPause() {
        photo?.close()
        if (sky.ui === this) sky.ui = null
        sky.border.sync()
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    fun devicesChanged() {
        if (page == "devices") showPage("devices") else refresh()
    }

    fun refresh() {
        val session = sky.session
        val ready = session?.ready == true
        val live = session?.listening == true
        val waiting = sky.active && sky.status == "Listening…"
        art?.live = sky.active
        headline?.text =
            when {
                waiting -> "Listening…"
                ready -> "Say “Hey ${sky.wake}”"
                live -> "Getting ready…"
                else -> "How can I help?"
            }
        status?.text =
            when {
                page != "home" -> sky.status
                waiting -> "What would you like to do?"
                sky.status.isNotEmpty() -> sky.status
                ready && sky.screen == null && !Settings.canDrawOverlays(this) ->
                    "Tap here to enable the listening wave over other apps."
                ready && Commands.isDefaultWake(sky.wake) -> "You can also say “Hey Blu”."
                ready -> "I’m here, even in other apps."
                else -> "Type a request or tap the microphone."
            }
        val connected = session?.mesh?.peers?.isNotEmpty() == true
        deviceLabel?.text = sky.connections
        deviceLabel?.setTextColor(if (connected) accent else muted)
        permissionLabel?.text =
            if (sky.screen != null) "Screen assistance  ·  On" else "Enable screen assistance"
        nanoLabel?.text = sky.engine.nanoState
        voiceLabel?.text = if (session != null) "End session" else "Enable hands-free voice"
        val send = !editor?.text.isNullOrBlank()
        mic?.setImageResource(
            if (send) R.drawable.send else if (sky.active) R.drawable.pause else R.drawable.mic
        )
        mic?.contentDescription =
            if (send) "Send request" else if (sky.active) "Pause" else "Microphone"
    }

    private fun showPage(next: String) {
        page = next
        val intro = next == "welcome" || next == "replay"
        backdrop.intro = intro
        val surface = if (intro) 0xff060915.toInt() else colors.base
        window.statusBarColor = surface
        window.navigationBarColor = surface
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !intro && !colors.dark
            isAppearanceLightNavigationBars = !intro && !colors.dark
        }
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (next == "devices") window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        content.removeAllViews()
        art = null
        sheet = null
        status = null
        deviceLabel = null
        permissionLabel = null
        nanoLabel = null
        voiceLabel = null
        mic = null
        editor = null
        headline = null
        if (next == "home" && prefs.getBoolean("setup", false)) sky.engine.prepareModel(true)
        when (next) {
            "welcome",
            "replay" -> welcome()
            "setup",
            "names" -> {
                nav(if (next == "setup") "Introduction" else "Home") {
                    showPage(if (next == "setup") "welcome" else "home")
                }
                title("Make it yours.")
                tag("WAKE NAME")
                val wake = field("Try Nova", sky.wake, 28)
                text("Try “Blu” or keep “Skydive” to use both “Hey Blu” and “Hey Skydive”.")
                tag("THIS PHONE")
                val name = field("Name this phone", sky.name, 24)
                text("Give each phone a different name, like Main Phone or Second Phone.")
                button("Continue   →", true) {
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
                        if (n != sky.name && sky.session != null)
                            sky.session?.mesh?.peers?.keys?.toList()?.forEach {
                                sky.session?.mesh?.disconnect(it)
                            }
                        prefs.edit().putString("name", n).putString("wake", w).apply()
                        getSystemService(InputMethodManager::class.java)
                            .hideSoftInputFromWindow(wake.windowToken, 0)
                        sky.session?.reloadName()
                        sky.session?.notification()
                        showPage(if (next == "setup") "access" else "home")
                    }
                }
            }
            "access" -> {
                nav("Back") {
                    showPage(if (prefs.getBoolean("setup", false)) "settings" else "setup")
                }
                title("Hands-free voice")
                text(
                    "Skydive listens for “${sky.wake}” on this phone while it’s unlocked, even in other apps. Opening Skydive resumes voice until you end the session. Voice pauses on lock. End the session from the notification or Settings.",
                    16,
                )
                tag("SCREEN CONTROL")
                text(
                    "Android Accessibility lets Skydive read visible labels, recognize text in screenshots, draw over apps, tap and type on request. These controls work locally. In the separate Blu Control mode, you choose a model and whether to share screen text or screenshots."
                )
                permissionLabel =
                    button("Enable screen assistance") {
                        confirm(
                            "Allow screen controls?",
                            "In Accessibility, select Skydive screen assistance. You can turn it off there at any time. Only enable it on a phone you control.",
                        ) {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                if (sky.screen == null && !Settings.canDrawOverlays(this))
                    button("Allow just the listening wave") { borderPermission() }
                tag("SPEECH")
                button(accentLabel()) { chooseAccent() }
                tag("MICROPHONE & NOTIFICATIONS")
                text(
                    "Voice setup automatically downloads up to 168 MB once. Allow microphone access for wake detection and notifications for session controls. For the wave on your Home screen, enable screen assistance or allow display over other apps."
                )
                button("Enable hands-free voice", true) {
                    prefs.edit().putBoolean("setup", true).putBoolean("handsFree", false).apply()
                    showPage("home")
                    voice()
                }
                button("Continue without voice") {
                    prefs.edit().putBoolean("setup", true).putBoolean("handsFree", false).apply()
                    sky.stopListening()
                    showPage("home")
                }
            }
            "devices" -> devices()
            "help" -> help()
            "sketch" -> sketchPage()
            "settings" -> settings()
            else -> home()
        }
        refresh()
        scroll.scrollTo(0, 0)
        content.animate().cancel()
        if (intro || !android.animation.ValueAnimator.areAnimatorsEnabled()) {
            content.alpha = 1f
            content.translationY = 0f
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

    private fun welcome() {
        val known = prefs.getBoolean("setup", false)
        val white = Color.WHITE
        val soft = 0xffc3d1ef.toInt()
        val brand = center("SKYDIVE", 12, soft, true).apply { letterSpacing = .24f }
        val bot = BluIntro(this)
        content.addView(bot, LinearLayout.LayoutParams(-1, dp(245), 1f))
        val title = center("Meet Blu", 37, white, true)
        val subtitle =
            center(
                "Your voice can open apps, sketch ideas and bring your phones together.",
                17,
                soft,
            )
        space()
        val note = center("You choose when to enable the microphone and screen access.", 13, soft)
        val next =
            button(if (known) "Continue" else "Get started", true) {
                prefs.edit().putBoolean("metBlu", true).apply()
                showPage(
                    when {
                        page == "replay" -> "settings"
                        !known -> "setup"
                        !prefs.contains("handsFree") -> "access"
                        else -> "home"
                    }
                )
            }
        next.setTextColor(0xff071637.toInt())
        next.background =
            RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x443879cf),
                GradientDrawable().apply {
                    setColor(white)
                    cornerRadius = dp(30).toFloat()
                },
                null,
            )
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            listOf(brand, title, subtitle, note, next).forEachIndexed { i, view ->
                view.alpha = 0f
                view.translationY = dp(12).toFloat()
                view
                    .animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(if (i == 0) 120L else 970L + i * 85)
                    .setDuration(420)
                    .setInterpolator(android.view.animation.DecelerateInterpolator(1.7f))
                    .start()
            }
        }
    }

    private fun accentLabel() = if (sky.indianEnglish) "English (India)" else "English (US)"

    private fun chooseAccent() {
        AlertDialog.Builder(this)
            .setTitle("Offline speech recognition")
            .setSingleChoiceItems(
                arrayOf("English (India) · 38 MB", "English (US) · 41 MB"),
                if (sky.indianEnglish) 0 else 1,
            ) { dialog, choice ->
                dialog.dismiss()
                val india = choice == 0
                if (sky.indianEnglish != india) {
                    prefs.edit().putBoolean("enIN", india).apply()
                    if (Build.VERSION.SDK_INT >= 31) dev.freedive.BluControl.setEnglish(india)
                    sky.session?.changeAccent()
                    showPage(page)
                }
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
            background = glass(30, bright)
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
        row.addView(
            ImageView(this).apply { setImageResource(dev.freedive.R.drawable.pip_idle) },
            dp(42),
            dp(42),
        )
        row.addView(
            label("Skydive", 24, fg, true).apply {
                letterSpacing = -.045f
                setPadding(dp(10), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        if (page == "home")
            row.addView(icon(R.drawable.tune, "Settings") { showPage("settings") }, dp(48), dp(48))
        add(row, 52, 0)
    }

    private fun space() {
        content.addView(Space(this), LinearLayout.LayoutParams(-1, dp(16), .36f))
    }

    private fun sphere() {
        val orb = Particles(this)
        art = orb
        content.addView(orb, LinearLayout.LayoutParams(-1, dp(176), 1f))
    }

    private var sketchName = "Blu"
    private var sheet: DotSketch? = null

    fun clearSketch() {
        sheet?.load(null)
    }

    private var customPath: Path? = null

    fun sketch(name: String, path: Path? = null) {
        sketchName = name
        customPath = path
        showPage("sketch")
    }

    private fun sketchPage() {
        nav("Home") { showPage("home") }
        title("Draw with dots")
        text("Pick a shape or add a line with your finger.")
        val sheet =
            DotSketch(this).apply {
                background = glass(26)
                clipToOutline = true
                load(customPath ?: Markings.illustration(sketchName))
                this@Main.sheet = this
            }
        fun chips(block: LinearLayout.() -> Unit) {
            val rail = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            rail.addView(LinearLayout(this).apply(block))
            add(rail)
        }
        fun LinearLayout.option(title: String, click: () -> Unit) {
            addView(
                label(title, 14, accent, true).apply {
                    background = glass()
                    minHeight = dp(48)
                    gravity = Gravity.CENTER
                    setPadding(dp(15), 0, dp(15), 0)
                    isFocusable = true
                    setOnClickListener { click() }
                },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) },
            )
        }
        chips {
            option("Blank") { sheet.load(null) }
            for (name in Markings.gallery) option(name.replaceFirstChar { it.uppercase() }) {
                sheet.load(Markings.illustration(name))
            }
        }
        add(sheet, minOf(425, resources.configuration.screenWidthDp - 46).coerceAtLeast(210))
        chips {
            option("Replay") { sheet.replay() }
            option("Undo") { sheet.undo() }
            option("Clear") { sheet.load(null) }
        }
        val save = button("Save PNG", true) {}
        save.setOnClickListener {
            val write = sheet.export()
            if (write == null) {
                Toast.makeText(this, "Draw something first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            save.isEnabled = false
            kotlin.concurrent.thread(name = "Export Blu drawing") {
                val message = if (write()) "Saved to Pictures/Skydive" else "Couldn’t save drawing"
                runOnUiThread {
                    save.isEnabled = true
                    Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun openBlu() {
        if (Build.VERSION.SDK_INT < 31) return
        sky.session?.pause()
        startActivity(dev.freedive.BluControl.dashboard(this))
    }

    private fun home() {
        brand()
        sphere()
        headline = center("", 30, fg, true)
        status =
            center("", 16, muted).apply {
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
        space()
        val actions = LinearLayout(this).apply { gravity = Gravity.CENTER }
        fun action(title: String, onTap: () -> Unit) {
            val chip =
                label(title, 14, accent, true).apply {
                    minHeight = dp(48)
                    gravity = Gravity.CENTER
                    background = glass()
                    isFocusable = true
                    setOnClickListener { onTap() }
                }
            actions.addView(
                chip,
                LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (actions.childCount > 0) marginStart = dp(8)
                },
            )
        }
        if (Build.VERSION.SDK_INT >= 31) action("Blu Control") { openBlu() }
        action("Draw with dots") { sketch("Blu") }
        add(actions, gap = 0)
        val devices =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER
                background = glass()
                setPadding(dp(16), dp(8), dp(16), dp(8))
                minimumHeight = dp(48)
                setOnClickListener { showPage("devices") }
                isFocusable = true
            }
        devices.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.phones)
                setColorFilter(accent)
            },
            dp(22),
            dp(22),
        )
        deviceLabel =
            label("", 14, fg, true).apply {
                setPadding(dp(9), 0, dp(9), 0)
                gravity = Gravity.CENTER
            }
        devices.addView(deviceLabel, LinearLayout.LayoutParams(0, -2, 1f))
        devices.addView(label("›", 22, muted))
        add(devices, gap = 8)
        val row =
            LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = glass(36)
                setPadding(dp(20), dp(8), dp(8), dp(8))
            }
        val input =
            EditText(this).apply {
                hint = "Ask Skydive"
                setHintTextColor(muted)
                setTextColor(fg)
                textSize = 17f
                background = null
                setSingleLine()
                filters = arrayOf(InputFilter.LengthFilter(1500))
                imeOptions = EditorInfo.IME_ACTION_SEND
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
        editor = input
        fun go() {
            val request = input.text.toString()
            if (request.isBlank()) {
                if (sky.active) sky.session?.pause()
                else if (!prefs.getBoolean("handsFree", false)) showPage("access") else voice(true)
                return
            }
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
            art?.typing = !it.isNullOrBlank()
            refresh()
        }
        row.addView(input, LinearLayout.LayoutParams(0, -1, 1f))
        mic = icon(R.drawable.mic, "Microphone", true) { go() }
        row.addView(mic, dp(48), dp(48))
        add(row, 66, 14)
    }

    private fun borderPermission() {
        confirm(
            "Show the listening wave?",
            "Allow Skydive to display a touch-through wave over apps when you speak. Screen assistance also provides this wave and is needed for app controls.",
        ) {
            val i =
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:$packageName"),
                )
            runCatching { startActivity(i) }.onFailure { showPage("access") }
        }
    }

    private fun settings() {
        nav("Home") { showPage("home") }
        title("Settings")
        tag("APPEARANCE")
        val options = listOf("System", "Light", "Dark", "Gemini")
        val selection = prefs.getString("theme", "System")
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
                            sky.border.restyle()
                            recreate()
                        }
                    }
                }
            group.addView(button, LinearLayout.LayoutParams(0, -2, 1f))
            if (chosen) group.check(button.id)
        }
        add(group)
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
            if (key != null) {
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
                        isChecked = prefs.getBoolean(key, true)
                        contentDescription = title
                        setOnCheckedChangeListener { _, on ->
                            prefs.edit().putBoolean(key, on).apply()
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
        val behavior = section("ASSISTANT")
        behavior.setting(
            R.drawable.shield,
            "Review actions",
            "Ask before routine actions and messages. Sensitive actions still need review.",
            "review",
        )
        behavior.setting(
            R.drawable.mic,
            "Continue listening",
            "Allow 45 seconds after a reply for your next request. Off uses 12 seconds.",
            "followUp",
        )
        behavior.setting(R.drawable.wave, "Wake name", sky.wake) { showPage("names") }
        nanoLabel =
            behavior.setting(R.drawable.mark, "Gemini Nano", sky.engine.nanoState) {
                sky.engine.prepareModel()
            }
        val voice = section("VOICE & DEVICES")
        voice.setting(R.drawable.mic, "Speech recognition", accentLabel()) { chooseAccent() }
        voice.setting(R.drawable.phones, "Local devices", sky.connections) { showPage("devices") }
        voice.setting(R.drawable.wave, "Test spoken replies") {
            if (sky.session?.ready == true)
                sky.session?.talk("I’m here. What would you like to do next?")
            else showPage("access")
        }
        voice.setting(R.drawable.bubble, "Voice examples") { showPage("help") }
        voice.setting(R.drawable.mark, "Meet Blu", "Replay the introduction") { showPage("replay") }
        if (Build.VERSION.SDK_INT >= 31) {
            val tools = section("BLU CONTROL")
            tools.setting(
                R.drawable.mark,
                "Floating assistant",
                "Models, screen actions and live sessions",
            ) {
                openBlu()
            }
            tools.setting(
                R.drawable.tune,
                "Phone tools",
                "Shortcuts, conversions, dates and places",
            ) {
                startActivity(dev.freedive.BluControl.tools(this))
            }
        }
        val system = section("ANDROID")
        system.setting(R.drawable.shield, "Permissions", "Microphone, camera and screen access") {
            showPage("access")
        }
        if (sky.screen == null)
            system.setting(R.drawable.wave, "Listening wave over apps") { borderPermission() }
        system.setting(R.drawable.mark, "Default assistant") {
            val roles = getSystemService(android.app.role.RoleManager::class.java)
            val role = android.app.role.RoleManager.ROLE_ASSISTANT
            if (roles.isRoleAvailable(role) && !roles.isRoleHeld(role))
                startActivity(roles.createRequestRoleIntent(role))
            else startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
        if (Build.VERSION.SDK_INT >= 33)
            system.setting(R.drawable.tile, "Add Quick Settings tile") {
                getSystemService(android.app.StatusBarManager::class.java).requestAddTileService(
                    ComponentName(this, VoiceTile::class.java),
                    "Skydive",
                    Icon.createWithResource(this, R.drawable.mark),
                    mainExecutor,
                ) { result ->
                    if (result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED)
                        Toast.makeText(this, "Tile added", Toast.LENGTH_SHORT).show()
                }
            }
        voiceLabel =
            button("End session") {
                if (sky.session != null) {
                    sky.stopListening()
                    showPage("home")
                } else showPage("access")
            }
    }

    private fun devices() {
        nav("Home") { showPage("home") }
        title("Local devices")
        text("${sky.name}  ·  This phone", 17, fg)
        val mesh = sky.session?.mesh
        val known = prefs.getStringSet("known", emptySet()).orEmpty()
        if (known.isEmpty()) text("No phones connected")
        for (peer in known) {
            val link = mesh?.peers?.get(peer)
            if (link != null) {
                text("$peer  ·  Connected via ${link.transport}", 16, accent)
                button("Disconnect $peer") { mesh.disconnect(peer) }
            } else text("$peer  ·  Offline")
        }
        status = text(sky.status)
        val code = mesh?.invite
        if (code != null) {
            val matrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 720, 720)
            val bitmap = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.RGB_565)
            val pixels =
                IntArray(matrix.width * matrix.height) {
                    if (matrix[it % matrix.width, it / matrix.width]) Color.BLACK else Color.WHITE
                }
            bitmap.setPixels(pixels, 0, matrix.width, 0, 0, matrix.width, matrix.height)
            add(
                ImageView(this).apply {
                    setImageBitmap(bitmap)
                    contentDescription = "Pairing QR code"
                },
                300,
            )
        }
        tag("LOCAL PAIRING")
        text(
            "Keep both phones unlocked. Only show your one-use code to someone you trust. A session supports two other phones and pauses on lock."
        )
        button(if (code == null) "Show pairing code" else "Refresh code", true) {
            request(nearbyPermissions() + notifications()) { withSession { it.host(canNearby()) } }
        }
        button("Scan a code") {
            request(listOf(CAMERA) + nearbyPermissions() + notifications()) {
                if (granted(CAMERA))
                    scanner.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("Scan the main phone’s code")
                            .setBeepEnabled(false)
                    )
                else sky.show("Camera permission is needed to scan a code.")
            }
        }
        button("Find nearby without Wi-Fi") {
            request(nearbyPermissions() + notifications()) {
                if (canNearby()) withSession { it.discover() }
                else sky.show("Allow Nearby permissions to connect.")
            }
        }
        text(
            "Nearby uses Google Play services. Check that the pairing numbers match. Direct transfers support files up to 8 MB."
        )
        if (mesh != null)
            button("End session") {
                sky.stopListening()
                showPage("home")
            }
    }

    private fun help() {
        nav("Settings") { showPage("settings") }
        title("Try saying")
        text(
            "Start with “Hey ${sky.wake}”. You have ${if(prefs.getBoolean("followUp",true))45 else 12} seconds for follow-ups. Say “stop” to interrupt or “end session” to turn off voice and links."
        )
        if (Commands.isDefaultWake(sky.wake)) text("You can also say “Hey Blu”.")
        if (Build.VERSION.SDK_INT >= 31) {
            tag("BLU CONTROL")
            text(
                "Open Blu Control • Open phone tools • Use Blu to help me plan a day in Mumbai",
                16,
                fg,
            )
            text(
                "Set up the floating assistant for model requests. Review what you share in Blu Control settings."
            )
        }
        for ((name, example) in
            listOf(
                "IN ANY APP" to
                    "Say the names of visible controls. Try “Select Library then open Albums” or “Fill Title with Weekend plans”.",
                "CHATS" to
                    "Open Telegram and find the Physics channel • Open WhatsApp and send a message to Family saying I’m on my way",
                "MEDIA" to
                    "Open YouTube and search for PW lecture and open the channel videos • Take a photo and share it via Quick Share",
                "PHONE & TABLET" to
                    "Turn on the flashlight • Open Bluetooth settings • Set brightness to 45 percent • Set media volume to 30 percent • Battery level • Set a timer for 5 minutes",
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
                    "Draw a whale • Sketch Blu • Draw a happy face • Circle inbox • Draw an arrow to search • Write on screen hello • Clear",
                "MESSAGES" to "Read messages • Type see you at six • Tap send",
                "ONLINE" to
                    "Ask online what is a red dwarf • Ask Google why is the sky blue. The question goes to Wikipedia or Google. Only use these for public topics.",
                "ASSISTANCE" to "What can I do here? • Scan screen • What time is it?",
                "DEVICES" to
                    "Who is connected? • Open Telegram on my other phone • Open camera on Second Phone • Copy meeting time to Second Phone • Send a photo to Second Phone • Share a file",
            )) {
            tag(name)
            text(example, 16, fg)
        }
        text(
            "Some actions require a tap to confirm. Open questions and custom line drawings use Gemini Nano on supported phones."
        )
    }
}
