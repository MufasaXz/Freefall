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
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class Main : ComponentActivity() {
    private val sky
        get() = application as Sky

    private val prefs
        get() = sky.prefs

    private lateinit var scroll: ScrollView
    private lateinit var content: LinearLayout
    private var page = ""
    private var status: TextView? = null
    private var listen: TextView? = null
    private var stop: TextView? = null
    private var art: Aurora? = null
    private var deviceLabel: TextView? = null
    private var sessionTime: Chronometer? = null
    private var permissionLabel: TextView? = null
    private val modeViews = mutableListOf<TextView>()
    private val fg = Color.rgb(245, 245, 255)
    private val muted = Color.rgb(173, 176, 200)
    private val accent = Color.rgb(190, 177, 255)
    private val panel = Color.rgb(24, 25, 39)
    private val line = Color.rgb(46, 47, 68)
    private val night = Color.rgb(11, 11, 24)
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
    private val files =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                val target = fileTarget
                if (target == null) {
                    val share =
                        Intent(Intent.ACTION_SEND)
                            .setType(contentResolver.getType(uri) ?: "*/*")
                            .putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    startActivity(Intent.createChooser(share, "Share using"))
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

    private fun voice() {
        if (sky.session?.listening == true) {
            sky.finishSession()
            return
        }
        request(listOf(RECORD_AUDIO) + notifications()) {
            if (granted(RECORD_AUDIO))
                startForegroundService(Intent(this, Session::class.java).setAction("voice"))
            else sky.show("Allow microphone access for hands-free use, or type below.")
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

    private fun round(color: Int, radius: Int = 20, border: Int = line) =
        GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(color)
            setStroke(dp(1), border)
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
            typeface =
                Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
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
                background =
                    RippleDrawable(
                        android.content.res.ColorStateList.valueOf(0x335555aa),
                        if (primary)
                            GradientDrawable(
                                    GradientDrawable.Orientation.LEFT_RIGHT,
                                    intArrayOf(
                                        0xffa5eaff.toInt(),
                                        0xffc1aeff.toInt(),
                                        0xffe2bbff.toInt(),
                                    ),
                                )
                                .apply {
                                    cornerRadius = dp(30).toFloat()
                                }
                        else round(panel, 28),
                        null,
                    )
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
            background = round(panel, 17)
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
        super.onCreate(savedInstanceState)
        scroll =
            ScrollView(this).apply {
                isFillViewport = true
                background =
                    GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(0xff12132a.toInt(), 0xff090910.toInt(), 0xff080910.toInt()),
                    )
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
                ins
            }
        }
        content =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val margin = maxOf(dp(23), (resources.displayMetrics.widthPixels - dp(570)) / 2)
                setPadding(margin, dp(15), margin, dp(32))
            }
        scroll.addView(content)
        setContentView(scroll)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    when (page) {
                        "home",
                        "welcome" -> moveTaskToBack(true)
                        "setup",
                        "demo" -> showPage("welcome")
                        "access" ->
                            showPage(if (prefs.getBoolean("setup", false)) "home" else "setup")
                        else -> showPage("home")
                    }
                }
            },
        )
        showPage(
            if (prefs.getBoolean("setup", false)) intent.getStringExtra("page") ?: "home"
            else "welcome"
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (prefs.getBoolean("setup", false)) showPage(intent.getStringExtra("page") ?: "home")
    }

    override fun onResume() {
        super.onResume()
        sky.ui = this
        devicesChanged()
    }

    override fun onPause() {
        sky.ui = null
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
        status?.text = sky.status
        art?.live = sky.active
        listen?.text =
            when {
                sky.session?.ready == true -> "End voice session"
                sky.session?.listening == true -> "Preparing voice…"
                else -> "Start listening"
            }
        stop?.visibility =
            if (sky.session != null && sky.session?.listening != true) View.VISIBLE else View.GONE
        deviceLabel?.text = "Devices  ·  ${1+(sky.session?.mesh?.peers?.size?:0)}/3"
        sessionTime?.apply {
            val started = sky.session?.started
            visibility = if (started == null) View.GONE else View.VISIBLE
            if (started == null) stop()
            else if (base != started) {
                base = started
                start()
            }
        }
        permissionLabel?.text =
            if (sky.screen != null) "Screen assistance enabled" else "Enable screen assistance"
        modeViews.forEachIndexed { i, v ->
            val selected = sky.mode.ordinal == i
            v.background = if (selected) round(0xff363055.toInt(), 20, 0xff69609d.toInt()) else null
            v.setTextColor(if (selected) fg else muted)
            v.isSelected = selected
        }
    }

    private fun showPage(next: String) {
        page = next
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (next == "devices") window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        sessionTime?.stop()
        sessionTime = null
        content.removeAllViews()
        modeViews.clear()
        art = null
        status = null
        listen = null
        stop = null
        deviceLabel = null
        permissionLabel = null
        when (next) {
            "welcome" -> {
                tag("S K Y D I V E    /    01")
                art = Aurora(this).also { add(it, 242, 5) }
                title("Meet Skydive.")
                text("One voice across your phones.", 20, fg)
                text(
                    "Ask for directions, guide a tap or move a file. Voice runs on this phone. Your devices connect locally.",
                    16,
                )
                button("Get started   →", true) { showPage("setup") }
                button("Try the sketch studio") { practice() }
                button("Try Guide mode") {
                    sky.mode = Mode.Guide
                    showPage("demo")
                }
            }
            "demo" -> {
                nav("Introduction") { showPage("welcome") }
                title("See where to tap.")
                text(
                    "This preview highlights a button without touching it. No microphone or screen access needed."
                )
                val example = button("Example · Search") { sky.show("You tapped Search.") }
                button("Show me", true) {
                    example.background = round(0xff213454.toInt(), 28, 0xff73ddff.toInt())
                    example.text = "↓   Search here"
                    example
                        .animate()
                        .scaleX(.95f)
                        .scaleY(.95f)
                        .setDuration(230)
                        .withEndAction {
                            example.animate().scaleX(1f).scaleY(1f).start()
                        }
                        .start()
                }
                button("Get started") { showPage("setup") }
            }
            "setup",
            "names" -> {
                nav(if (next == "setup") "Introduction" else "Home") {
                    showPage(if (next == "setup") "welcome" else "home")
                }
                title("Make it yours.")
                tag("WAKE NAME")
                val wake = field("Try Nova", sky.wake, 28)
                text(
                    "Use one or two familiar English words. Say the name before your first request."
                )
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
                        if (n != sky.name || w != sky.wake) sky.finishSession()
                        prefs.edit().putString("name", n).putString("wake", w).apply()
                        getSystemService(InputMethodManager::class.java)
                            .hideSoftInputFromWindow(wake.windowToken, 0)
                        showPage(if (next == "setup") "access" else "home")
                    }
                }
            }
            "access" -> {
                nav("Back") { showPage(if (prefs.getBoolean("setup", false)) "home" else "setup") }
                title("Your controls.")
                text(
                    "Start listening to enable the wake name. The session ends when you lock the phone or tap Stop."
                )
                button("Allow microphone & notifications") {
                    request(listOf(RECORD_AUDIO) + notifications()) {
                        Toast.makeText(
                                this,
                                if (granted(RECORD_AUDIO)) "Microphone ready"
                                else "You can still type",
                                Toast.LENGTH_SHORT,
                            )
                            .show()
                    }
                }
                tag("SCREEN ASSISTANCE   ·   OPTIONAL")
                text(
                    "Accessibility lets Skydive read visible controls, highlight targets, edit fields and tap on your command. It can recognize text from a screen image on this phone. No screen stream is sent to other devices."
                )
                permissionLabel =
                    button("Enable screen assistance") {
                        confirm(
                            "Open Accessibility settings?",
                            "Only enable Skydive if you want screen controls. You can turn it off in Android settings at any time.",
                        ) {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    }
                text(
                    "Camera and Nearby access are requested only when pairing. Never approve an unfamiliar request."
                )
                button("Continue to Skydive", true) {
                    prefs.edit().putBoolean("setup", true).apply()
                    showPage("home")
                }
            }
            "devices" -> devices()
            "help" -> help()
            else -> home()
        }
        refresh()
        scroll.scrollTo(0, 0)
        content.translationY = dp(9).toFloat()
        content.alpha = .25f
        content.animate().alpha(1f).translationY(0f).setDuration(320).start()
    }

    private fun practice() {
        val dialog = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar)
        val sketch = Studio(this, true) { dialog.dismiss() }
        dialog.setContentView(sketch)
        dialog.show()
    }

    private fun home() {
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val brand = label("SKYDIVE    /    " + sky.name.uppercase(), 11, accent, true)
        brand.letterSpacing = .14f
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        sessionTime =
            Chronometer(this).apply {
                setTextColor(0xff96ffdc.toInt())
                textSize = 13f
                typeface = Typeface.MONOSPACE
                format = "●  %s"
                header.addView(this)
            }
        add(header, gap = 10)
        title("Hey, ${sky.wake}.")
        art =
            Aurora(this).also {
                it.contentDescription = "Toggle listening"
                it.setOnClickListener { voice() }
                add(it, 176, 0)
            }
        status =
            text("", 16, fg, 3).apply {
                gravity = Gravity.CENTER
                minHeight = dp(50)
            }
        val group =
            LinearLayout(this).apply {
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = round(panel, 25)
            }
        for (mode in Mode.entries) {
            val chip = label(mode.name, 15, fg, true)
            chip.gravity = Gravity.CENTER
            chip.setOnClickListener {
                sky.session?.pause()
                sky.mode = mode
                sky.show(
                    when (mode) {
                        Mode.Guide -> "I’ll point. You tap."
                        Mode.Act -> "I’ll follow one command at a time."
                        Mode.Ask -> "Ask about the current screen with Gemini Nano."
                    }
                )
            }
            group.addView(chip, LinearLayout.LayoutParams(0, -1, 1f))
            modeViews.add(chip)
        }
        add(group, 56)
        listen = button("Start listening", true) { voice() }
        val input = field("Type a command", limit = 1500)
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        fun go() {
            val text = input.text.toString()
            input.text.clear()
            input.clearFocus()
            getSystemService(InputMethodManager::class.java)
                .hideSoftInputFromWindow(input.windowToken, 0)
            sky.engine.run(text)
        }
        input.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEND) {
                go()
                true
            } else false
        }
        val row = LinearLayout(this)
        fun cell(s: String, click: () -> Unit) {
            val v =
                label(s, 15, accent, true).apply {
                    gravity = Gravity.CENTER
                    setOnClickListener { click() }
                }
            row.addView(v, LinearLayout.LayoutParams(0, -1, 1f))
        }
        cell("Pause") { sky.engine.run("pause") }
        cell("Run   →") { go() }
        add(row, 48, 0)
        val tiles = LinearLayout(this)
        fun tile(title: String, devices: Boolean, open: () -> Unit) {
            val panel =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background =
                        GradientDrawable(
                                GradientDrawable.Orientation.TL_BR,
                                if (devices) intArrayOf(0xff192940.toInt(), 0xff121725.toInt())
                                else intArrayOf(0xff302140.toInt(), 0xff1a1428.toInt()),
                            )
                            .apply {
                                cornerRadius = dp(24).toFloat()
                                setStroke(
                                    dp(1),
                                    if (devices) 0xff314462.toInt() else 0xff453052.toInt(),
                                )
                            }
                    setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        open()
                    }
                    isFocusable = true
                }
            panel.addView(TileArt(this, devices), LinearLayout.LayoutParams(dp(88), dp(48)))
            val t = label(title, 15, fg, true)
            t.gravity = Gravity.CENTER
            t.setPadding(0, dp(5), 0, 0)
            if (devices) deviceLabel = t
            panel.addView(t)
            tiles.addView(
                panel,
                LinearLayout.LayoutParams(0, -1, 1f).apply { if (!devices) leftMargin = dp(12) },
            )
        }
        tile("Devices", true) { showPage("devices") }
        tile("Sketch studio", false) { practice() }
        add(tiles, 110, 4)
        stop = button("End session") { sky.finishSession() }
        tag("PERSONALIZE")
        fun setting(name: String, open: () -> Unit) {
            val item =
                LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    isFocusable = true
                    setOnClickListener { open() }
                    background =
                        RippleDrawable(
                            android.content.res.ColorStateList.valueOf(0x339782ff),
                            null,
                            round(Color.WHITE),
                        )
                }
            item.addView(label(name, 16), LinearLayout.LayoutParams(0, -2, 1f))
            item.addView(label("›", 25, accent))
            add(item, 55, 0)
            add(View(this).apply { setBackgroundColor(line) }, 1, 0)
        }
        setting("Voice commands") { showPage("help") }
        setting("Set up on-device AI") {
            confirm(
                "Check for Gemini Nano?",
                "On compatible Android phones, Google may download model files using your internet connection. Your prompts run on the device.",
            ) {
                scroll.smoothScrollTo(0, 0)
                sky.engine.prepareModel()
            }
        }
        setting("Wake name & device") { showPage("names") }
        setting("Permissions") { showPage("access") }
    }

    private fun devices() {
        nav("Home") { showPage("home") }
        title("Your devices.")
        text(sky.name + "   ·   This phone", 17, fg)
        status = text(sky.status)
        val mesh = sky.session?.mesh
        for (peer in mesh?.peers?.keys?.toList().orEmpty()) {
            tag(peer.uppercase())
            button("Open camera on $peer") { sky.engine.run("open camera on $peer") }
            button("Send text to $peer") {
                val box =
                    EditText(this).apply {
                        hint = "Type or paste text"
                        filters = arrayOf(InputFilter.LengthFilter(3500))
                    }
                AlertDialog.Builder(this)
                    .setTitle("Share with $peer")
                    .setView(box)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Send") { _, _ -> mesh?.sendText(peer, box.text.toString()) }
                    .show()
            }
            button("Send file to $peer") {
                fileTarget = peer
                files.launch(arrayOf("*/*"))
            }
            button("Disconnect $peer") { mesh?.disconnect(peer) }
        }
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
            "Keep both phones unlocked. Only show your one-use code to someone you trust. A session supports two other phones and ends on lock."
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
            "Nearby uses Google Play services. Check that the pairing numbers match. For direct transfers up to 8 MB, keep this page open."
        )
        button("Quick Share or another app") {
            fileTarget = null
            files.launch(arrayOf("*/*"))
        }
        if (mesh != null)
            button("End session") {
                sky.finishSession()
                showPage("home")
            }
    }

    private fun help() {
        nav("Home") { showPage("home") }
        title("Voice commands")
        for ((name, tips) in
            listOf(
                "LISTEN" to
                    "Start listening and say “${sky.wake}, guide search”. Follow up within 12 seconds. Say “stop” to pause or “end session” to disconnect.",
                "GUIDE" to
                    "“Highlight compose” · “Find settings” · “Draw arrow to search” · “Circle search” · “Spotlight inbox” · “Box the menu” · “Draw Hello” · “Clear”. Say “Drawing mode” for a two-minute sketch layer. Try “Pen”, “Circle tool”, “Undo”, “Change color” or “Close drawing”. The arrow follows a visible label. You do the tapping.",
                "ACT" to
                    "Say “Act mode”, then “Open camera”, “Open Maps”, “Search for coffee shops”, “Scroll down”, “Tap inbox”, “Back” or “Home”. You can also say “Open Maps then tap search”.",
                "READ & REPLY" to
                    "Open a conversation. Try “Read screen” or “Scan screen”. Focus a field and say “Type hello”, then “Tap send”. Review prompts before confirming.",
                "ASK" to
                    "Say “Ask what can I do here?” Uses Gemini Nano if installed and available. Direct controls work independently of the model.",
                "TOGETHER" to
                    "Pair phones in Devices. Try “Open camera on Second Phone” or “Type Hello on Second Phone”. Confirm on the other phone. Say “Copy meeting time to Second Phone” or “Send text hello to Second Phone”. Keep Devices open there.",
                "PRIVACY" to
                    "Recognition runs in English on this device. Web searches open your search app. No background session starts on boot. Stop in the notification or lock the phone.",
            )) {
            tag(name)
            text(tips, 16)
        }
    }
}
