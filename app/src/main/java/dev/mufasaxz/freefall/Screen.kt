package dev.mufasaxz.freefall

import android.accessibilityservice.AccessibilityService
import android.app.AlertDialog
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

class Screen : AccessibilityService() {
    private val sky
        get() = application as Sky

    private var edge: Edge? = null
    private val wm
        get() = getSystemService(WindowManager::class.java)

    private val handler = Handler(Looper.getMainLooper())
    private val fade = Runnable { clear() }
    private var dialog: AlertDialog? = null
    val reviewing
        get() = dialog?.isShowing == true

    internal var numbers: NumberedControls? = null
        private set

    private val recheck = Runnable { if (numbers?.valid(this) == false) clear() }

    internal fun numberControls(): Int {
        clear()
        val map = NumberedControls.scan(this) ?: return 0
        glow()
        val overlay = edge ?: return 0
        numbers = map
        overlay.numbered = map.entries.map { Point(it.x, it.y) }
        overlay.invalidate()
        handler.removeCallbacks(fade)
        handler.postDelayed(fade, NumberedControls.LIFETIME)
        return map.entries.size
    }

    fun finishGlow() {
        if (numbers != null) return
        if (edge?.illustration == null && edge?.ink == null) clear()
    }

    fun feedback(text: String) {
        if (prices != null || numbers != null) return
        if (edge?.box == null && edge?.illustration == null && edge?.ink == null && dialog == null)
            glow(label = text)
    }

    private var prices: PriceCard? = null

    internal fun visiblePrices(): PriceList? {
        val ref = prices?.result ?: return null
        val current = root() ?: return null
        return ref.takeIf {
            it.pkg == current.packageName?.toString() && current.windowId == it.window
        }
    }

    internal fun closePrices() {
        prices?.let { runCatching { wm.removeView(it) } }
        prices = null
    }

    internal fun showPrices(data: PriceList) {
        closePrices()
        if (!sky.unlocked || data.items.isEmpty() || sky.screen !== this) return
        val card =
            PriceCard(
                this,
                data,
                { rank, cart ->
                    if (visiblePrices() === data) sky.engine.selectPrice(data, rank, cart)
                    else closePrices()
                },
                { shop ->
                    if (visiblePrices() === data) {
                        sky.engine.cancel()
                        sky.engine.shop(Shopping(data.query, shop, compare = true))
                    } else closePrices()
                },
                ::closePrices,
            )
        val layout =
            WindowManager.LayoutParams(
                    minOf(dp(386), resources.displayMetrics.widthPixels - dp(24)),
                    -2,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_SECURE,
                    PixelFormat.TRANSLUCENT,
                )
                .apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    y = dp(14)
                }
        if (runCatching { wm.addView(card, layout) }.isFailure) return
        prices = card
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            card.translationY = dp(22).toFloat()
            card.alpha = 0f
            card.animate().alpha(1f).translationY(0f).setDuration(230L).start()
        }
        handler.postDelayed({ if (prices === card) closePrices() }, 45000L)
    }

    private var lastAction = 0L
    private var pill: android.widget.LinearLayout? = null
    private var line: android.widget.TextView? = null

    private var finished = 0L
    private var typing: Runnable? = null

    /** The card at the top stays for a moment and writes what was done. */
    internal fun done(text: String) {
        if (!sky.unlocked || sky.ui != null || dialog != null || numbers != null) return
        remove()
        build(true)
        val label = line ?: return
        finished = android.os.SystemClock.uptimeMillis() + 3200L + 34L * text.length
        val full = "✓  $text"
        label.contentDescription = text
        var shown = if (android.animation.ValueAnimator.areAnimatorsEnabled()) 1 else full.length
        val step =
            object : Runnable {
                override fun run() {
                    if (line !== label) return
                    label.text = full.take(shown)
                    val more = shown < full.length
                    if (more) shown = minOf(full.length, shown + 2)
                    else typing = Runnable { closeDone() }
                    handler.postDelayed(typing ?: return, if (more) 32L else 3200L)
                }
            }
        typing = step
        step.run()
    }

    private fun remove() {
        typing?.let(handler::removeCallbacks)
        typing = null
        finished = 0L
        pill?.let { runCatching { wm.removeView(it) } }
        pill = null
        line = null
    }

    /** A new request, or time passing, ends the note. The working card returns if Blu is busy. */
    internal fun closeDone() {
        if (finished == 0L) return
        remove()
        progress()
    }

    fun progress() {
        if (finished != 0L) {
            if (android.os.SystemClock.uptimeMillis() < finished + 500L && sky.unlocked && sky.ui == null) return
            remove()
        }
        val active =
            sky.unlocked && sky.ui == null && (sky.active || sky.engine.navigating) && !reviewing
        if (!active) {
            pill?.let { runCatching { wm.removeView(it) } }
            pill = null
            line = null
            return
        }
        build(false)
        line?.text = sky.status.ifBlank { if (sky.active) "Listening…" else "Working…" }
    }

    private fun build(complete: Boolean) {
        if (pill == null) {
            val colors = palette()
            val row =
                android.widget.LinearLayout(this).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    background =
                        android.graphics.drawable.GradientDrawable().apply {
                            setColor(colors.card)
                            cornerRadius = dp(28).toFloat()
                            setStroke(dp(1), colors.accent)
                        }
                    setPadding(dp(7), 0, dp(2), 0)
                    elevation = dp(4).toFloat()
                }
            val label =
                android.widget.TextView(this).apply {
                    setTextColor(colors.fg)
                    textSize = 14f
                    maxLines = if (complete) 3 else 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
            row.addView(
                TaskBlu(this),
                android.widget.LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(9) },
            )
            row.addView(label, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            if (complete) row.setPadding(dp(7), dp(8), dp(16), dp(8))
            else row.addView(
                android.widget.TextView(this).apply {
                    text = "Stop"
                    textSize = 15f
                    gravity = Gravity.CENTER
                    setTextColor(colors.accent)
                    isFocusable = true
                    filterTouchesWhenObscured = true
                    setOnClickListener {
                        sky.engine.cancel()
                        sky.session?.pause()
                        if (Build.VERSION.SDK_INT >= 31) dev.mufasaxz.freefall.control.BluControl.stop()
                        clear()
                        sky.show("Stopped.")
                    }
                },
                dp(68),
                dp(48),
            )
            val params =
                WindowManager.LayoutParams(
                        minOf(dp(if (complete) 320 else 236), resources.displayMetrics.widthPixels - dp(28)),
                        -2,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                            WindowManager.LayoutParams.FLAG_SECURE,
                        PixelFormat.TRANSLUCENT,
                    )
                    .apply {
                        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                        y = dp(8)
                    }
            place = params
            if (runCatching { wm.addView(row, params) }.isFailure) return
            pill = row
            line = label
            if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
                row.alpha = .2f
                row.translationY = -dp(8).toFloat()
                row.animate().alpha(1f).translationY(0f).setDuration(180L).start()
            }
        }
    }

    private var place: WindowManager.LayoutParams? = null

    /** Search boxes sit at the top and Send at the bottom. The card moves away from both. */
    internal fun clear(bounds: Rect): Boolean {
        val overlay = pill ?: return false
        val params = place ?: return false
        val height = overlay.height.coerceAtLeast(dp(52)) + dp(56)
        val screenHeight = resources.displayMetrics.heightPixels
        val top = params.gravity and Gravity.BOTTOM != Gravity.BOTTOM
        val covered = if (top) bounds.top < height + dp(24) else bounds.bottom > screenHeight - height - dp(96)
        if (!covered) return false
        params.gravity = (if (top) Gravity.BOTTOM else Gravity.TOP) or Gravity.CENTER_HORIZONTAL
        params.y = if (top) dp(96) else dp(8)
        return runCatching { wm.updateViewLayout(overlay, params) }.isSuccess
    }

    internal fun blocks(bounds: Rect): Boolean {
        val overlay = pill ?: return false
        val xy = IntArray(2)
        overlay.getLocationOnScreen(xy)
        return Rect.intersects(
            bounds,
            Rect(xy[0], xy[1], xy[0] + overlay.width, xy[1] + overlay.height),
        )
    }

    override fun onServiceConnected() {
        sky.screen = this
        sky.syncStatus()
        sky.update()
    }

    override fun onDestroy() {
        sky.engine.cancel()
        cursor.hide()
        clear()
        dismiss()
        pill?.let { runCatching { wm.removeView(it) } }
        pill = null
        line = null
        sky.screen = null
        sky.syncStatus()
        sky.update()
        super.onDestroy()
    }

    override fun onInterrupt() {
        sky.session?.pause()
    }

    private val changes = MutableStateFlow(0L)

    // Respond to a window transition promptly, while retaining the timeout for silent apps.
    internal suspend fun awaitUpdate(ms: Long): Boolean {
        if (ms <= 40L) {
            delay(ms)
            return false
        }
        val before = changes.value
        val changed = withTimeoutOrNull(ms) { changes.first { it != before } } != null
        if (changed) delay(Reading.rest())
        return changed
    }

    internal suspend fun settle(limit: Long, done: suspend () -> Boolean): Boolean =
        settled(limit, { awaitUpdate(it) }) { done() }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (
            e.packageName != packageName &&
                e.eventType in
                    setOf(
                        AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                        AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
                        AccessibilityEvent.TYPE_VIEW_SCROLLED,
                    )
        )
            changes.value++
        if (numbers != null) {
            when (e.eventType) {
                AccessibilityEvent.TYPE_TOUCH_INTERACTION_START,
                AccessibilityEvent.TYPE_VIEW_CLICKED,
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (e.packageName != packageName) clear()
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ->
                    if (!handler.hasCallbacks(recheck)) handler.postDelayed(recheck, 90L)
            }
        }
        if (prices != null && e.packageName != packageName) {
            if (
                e.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START &&
                    !sky.engine.navigating
            )
                return
            if (
                e.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
                    e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
                    e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                        visiblePrices() == null
            )
                closePrices()
        }
        if (
            e.packageName == packageName ||
                dialog != null ||
                (sky.session == null && edge == null && !sky.engine.navigating)
        )
            return
        if (
            e.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START ||
                // Results can scroll automatically. Touch still cancels immediately.
                (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED &&
                    SystemClock.elapsedRealtime() - lastAction > 800L)
        ) {
            if (sky.session != null) sky.session?.takeOver()
            else {
                sky.engine.cancel()
                clear()
            }
        }
    }

    internal val cursor by lazy { BluCursor(this) { clear(it) } }

    fun acted() {
        lastAction = SystemClock.elapsedRealtime()
    }

    fun clear() {
        handler.removeCallbacks(recheck)
        numbers = null
        handler.removeCallbacks(fade)
        edge?.let { runCatching { wm.removeView(it) } }
        edge = null
    }

    fun glow(
        bounds: Rect? = null,
        label: String = "",
        ink: String? = null,
        tool: Tool = Tool.ARROW,
        sketch: Path? = null,
    ) {
        if (!sky.unlocked) return
        if (numbers != null) clear()
        if (edge == null) {
            val view = Edge(this)
            val params =
                WindowManager.LayoutParams(
                    -1,
                    -1,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                )
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            if (runCatching { wm.addView(view, params) }.isFailure) return
            edge = view
        }
        edge?.apply {
            box = bounds
            caption = label
            this.ink = ink
            illustration = sketch
            this.tool = tool
            started = SystemClock.uptimeMillis()
            invalidate()
        }
        handler.removeCallbacks(fade)
        handler.postDelayed(
            fade,
            if (sketch != null || ink != null) 18000 else if (bounds != null) 10000 else 5500,
        )
    }

    private var suggestion: AlertDialog? = null

    /** A spoken yes is only valid for a highlighted match, never a Send or permission dialog. */
    internal fun answerMatch(words: String): Boolean {
        val d = suggestion ?: return false
        if (!sky.unlocked || d !== dialog || !d.isShowing) return false
        val button =
            when (Commands.clean(words).trimEnd('.', '!')) {
                "yes",
                "yes that one",
                "yes please",
                "that's it",
                "haan",
                "हाँ" -> AlertDialog.BUTTON_POSITIVE
                "no",
                "nope",
                "not that one",
                "nahi",
                "नहीं" -> AlertDialog.BUTTON_NEGATIVE
                else -> return false
            }
        suggestion = null
        d.getButton(button).performClick()
        return true
    }

    private var choices: Pair<List<String>, (Int) -> Unit>? = null

    /** Lets the person pick one of several real matches by tapping a row or saying it. */
    /** Blu asked which one is meant and waits for a name or a number. */
    internal val choosing
        get() = choices != null && dialog?.isShowing == true

    /** The question as it is spoken, such as “I found Alex and Alex Reed. Which one do you mean?”. */
    internal var asked = ""
        private set

    /** [names] are the short names to read out and to compare an answer with. */
    internal fun choose(title: String, labels: List<String>, names: List<String> = emptyList(), answer: (Int) -> Unit) {
        dismiss()
        var picked = -1
        val session = sky.session
        lateinit var popup: AlertDialog
        val finish = { n: Int ->
            picked = n
            popup.dismiss()
        }
        popup =
            AlertDialog.Builder(
                    this,
                    if (palette().dark) android.R.style.Theme_Material_Dialog_Alert
                    else android.R.style.Theme_Material_Light_Dialog_Alert,
                )
                .setTitle(title)
                .setItems(labels.toTypedArray()) { _, n -> picked = n }
                .setNegativeButton("Cancel", null)
                .create()
        dialog = popup
        choices = names.ifEmpty { labels } to finish
        asked = Choice.question(names)
        popup.setOnDismissListener {
            if (dialog === popup) {
                dialog = null
                choices = null
            }
            progress()
            handler.postDelayed(
                { answer(if (sky.unlocked && sky.session === session) picked else -1) },
                if (picked < 0) 0 else 300,
            )
        }
        popup.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.window?.setGravity(Gravity.BOTTOM)
        popup.show()
        progress()
        popup.listView.filterTouchesWhenObscured = true
        // A live conversation hears the question from its own voice.
        if (sky.live?.told(asked) != true) sky.session?.talk(asked)
        sky.ui?.listenAgain()
        handler.postDelayed({ if (popup.isShowing) popup.dismiss() }, 40000)
    }

    /** A small box for one answer, for people who type or keep the microphone off. */
    internal fun askBox(title: String, answer: (String?) -> Unit) {
        dismiss()
        val style =
            if (palette().dark) android.R.style.Theme_Material_Dialog_Alert
            else android.R.style.Theme_Material_Light_Dialog_Alert
        val field =
            android.widget.EditText(android.view.ContextThemeWrapper(this, style)).apply {
                hint = "Type the name"
                isSingleLine = true
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
        var words: String? = null
        val popup =
            AlertDialog.Builder(this, style)
                .setTitle(title)
                .setView(field)
                .setPositiveButton("Continue") { _, _ -> words = field.text.toString().trim().ifEmpty { null } }
                .setNegativeButton("Cancel", null)
                .create()
        field.setOnEditorActionListener { _, _, _ ->
            popup.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            true
        }
        dialog = popup
        popup.setOnDismissListener {
            val current = dialog === popup
            if (current) dialog = null
            progress()
            // Closed because the answer was spoken: nothing more to report.
            if (current) handler.post { answer(words.takeIf { sky.unlocked }) }
        }
        popup.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        popup.window?.setGravity(Gravity.BOTTOM)
        popup.show()
        progress()
        handler.postDelayed({ if (popup.isShowing) popup.dismiss() }, 44_000)
    }

    internal fun answerChoice(words: String): Boolean {
        val (labels, finish) = choices ?: return false
        if (!sky.unlocked || dialog?.isShowing != true) return false
        val n = Choice.spoken(words, labels)
        if (n != null) finish(n)
        else {
            // “Alex” still fits both. Asking again is better than taking it for a new request.
            if (!Choice.unclear(words, labels)) return false
            sky.tell(Choice.AGAIN)
            sky.ui?.listenAgain()
        }
        return true
    }

    internal fun matchPrompt() {
        val d = dialog ?: return
        suggestion = d
        d.getButton(AlertDialog.BUTTON_POSITIVE).text = "Yes"
        d.getButton(AlertDialog.BUTTON_NEGATIVE).text = "No"
        d.window?.setGravity(Gravity.BOTTOM)
        sky.session?.talk("Is this the one you mean?")
    }

    fun dismiss() {
        val old = dialog
        dialog = null
        choices = null
        old?.dismiss()
    }

    fun confirm(title: String, message: String, accept: () -> Unit) =
        confirm(title, message, accept, {})

    fun confirm(title: String, message: String, accept: () -> Unit, reject: () -> Unit) {
        dismiss()
        val session = sky.session
        var accepted = false
        val popup =
            AlertDialog.Builder(
                    this,
                    if (palette().dark) android.R.style.Theme_Material_Dialog_Alert
                    else android.R.style.Theme_Material_Light_Dialog_Alert,
                )
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Confirm") { _, _ ->
                    accepted = true
                    handler.postDelayed(
                        { if (sky.unlocked && sky.session === session) accept() },
                        300,
                    )
                }
                .create()
        dialog = popup
        popup.setOnDismissListener {
            if (suggestion === popup) suggestion = null
            if (dialog === popup) dialog = null
            progress()
            if (!accepted) reject()
        }
        popup.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.show()
        progress()
        popup.getButton(AlertDialog.BUTTON_POSITIVE).filterTouchesWhenObscured = true
        handler.postDelayed({ if (popup.isShowing) popup.dismiss() }, 25000)
    }

    private fun privateWindow(id: String): Boolean {
        var queried: List<AccessibilityWindowInfo> = emptyList()
        return try {
            dev.mufasaxz.freefall.control.PrivateApps.hidden(this, id) { windows.also { queried = it } }
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) queried.forEach { it.recycle() }
        }
    }

    // Some Android versions host only the Settings search box in Settings Intelligence.
    // This exception is scoped to a search we opened, never to the general screen agent.
    internal fun settingsPanel(owner: String, search: Boolean = false): AccessibilityNodeInfo? {
        if (!sky.unlocked || owner != "com.android.settings") return null
        val root = rootInActiveWindow ?: return null
        val pkg = root.packageName?.toString() ?: return null
        if (pkg != owner) {
            if (!search || pkg != "com.android.settings.intelligence") return null
            val trusted =
                runCatching {
                        packageManager
                            .getApplicationInfo(
                                pkg,
                                android.content.pm.PackageManager.MATCH_SYSTEM_ONLY,
                            )
                            .flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
                    }
                    .getOrDefault(false)
            if (!trusted) return null
        }
        if (privateWindow(owner) || pkg != owner && privateWindow(pkg)) return null
        return root.takeUnless {
            it.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isPassword == true
        }
    }

    fun root(): AccessibilityNodeInfo? {
        if (!sky.unlocked) return null
        val root = rootInActiveWindow ?: return null
        val id = root.packageName?.toString() ?: return null
        if (
            Commands.protectedPackage(id) ||
                privateWindow(id) ||
                root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isPassword == true
        )
            return null
        return root
    }

    fun nodes(
        root: AccessibilityNodeInfo,
        includePasswordMarker: Boolean = false,
    ): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        var count = 0
        val excluded = dev.mufasaxz.freefall.control.PrivateApps.get(this)
        val area = root.rect()
        val at = Rect()
        // Cross-platform apps put a button inside dozens of boxes, so the depth is generous.
        fun add(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || ++count > 700 || depth > 90 || n.packageName?.toString() in excluded)
                return
            if (n.isPassword) {
                if (includePasswordMarker && n.isVisibleToUser) list.add(n)
                return
            }
            if (n.isVisibleToUser) list.add(n)
            else if (depth > 0) {
                // Tabs that wait beside this one hold nothing a person can see. Reading them is slow.
                n.getBoundsInScreen(at)
                if (!at.isEmpty && !area.isEmpty && !Rect.intersects(area, at)) return
            }
            for (i in 0 until minOf(200, n.childCount)) add(n.getChild(i), depth + 1)
        }
        add(root, 0)
        return list
    }

    /** An image and its coordinate system have one lifetime, including rotation and split view. */
    @androidx.annotation.RequiresApi(30)
    private fun captureFrame(): ScreenFrame? {
        val source = root() ?: return null
        val pkg = source.packageName?.toString() ?: return null
        if (
            pkg == packageName ||
                nodes(source, true).any { it.isPassword || it.isEditable && it.isFocused }
        )
            return null
        val target =
            windows.singleOrNull {
                it.id == source.windowId &&
                    it.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                    it.displayId == Display.DEFAULT_DISPLAY
            } ?: return null
        val display =
            getSystemService(android.hardware.display.DisplayManager::class.java)
                .getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        val area = Rect().also(target::getBoundsInScreen)
        if (area.isEmpty) return null
        return ScreenFrame(pkg, target.id, display.rotation, area, wm.maximumWindowMetrics.bounds)
    }

    private var callArt: CallArt? = null

    internal fun stopEffects() {
        cursor.rest()
        callArt?.close()
        callArt = null
    }

    internal fun effects(mode: CallArtMode) {
        stopEffects()
        val root = root()
        val pkg = root?.packageName?.toString()
        if (
            Build.VERSION.SDK_INT < 30 ||
                pkg == null ||
                pkg !in
                    WhatsAppCall.supported +
                        setOf(
                            "com.google.android.apps.tachyon",
                            "com.google.android.apps.meetings",
                            "us.zoom.videomeetings",
                        )
        ) {
            sky.show("Open a supported video call first.")
            return
        }
        runCatching {
                CallArt(this, mode, pkg, root.windowId).also {
                    callArt = it
                    it.start()
                }
            }
            .onFailure {
                stopEffects()
                sky.show("Call effects aren’t available here.")
            }
    }

    internal fun capture(done: (ScreenFrame?, Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) return done(null, null)
        val frame = captureFrame() ?: return done(null, null)
        val singleWindow = Build.VERSION.SDK_INT >= 34
        val callback =
            object : TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) = done(null, null)

                override fun onSuccess(result: ScreenshotResult) {
                    val bitmap =
                        runCatching {
                                result.hardwareBuffer.use { buffer ->
                                    if (captureFrame() != frame) return@use null
                                    val source =
                                        Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                                            ?: return@use null
                                    val copy =
                                        source.copy(Bitmap.Config.ARGB_8888, false)
                                            ?: return@use null
                                    if (singleWindow) copy
                                    else {
                                        // Android 11–13 supplies the full display. Discard other
                                        // app windows locally.
                                        val region =
                                            frame.crop(copy.width, copy.height)
                                                ?: run {
                                                    copy.recycle()
                                                    return@use null
                                                }
                                        Bitmap.createBitmap(
                                                copy,
                                                region.left,
                                                region.top,
                                                region.width(),
                                                region.height(),
                                            )
                                            .also { if (it !== copy) copy.recycle() }
                                    }
                                }
                            }
                            .getOrNull()
                    done(frame, bitmap)
                }
            }
        handler.postDelayed(
            {
                if (frame != captureFrame()) return@postDelayed done(null, null)
                runCatching {
                        if (Build.VERSION.SDK_INT >= 34)
                            takeScreenshotOfWindow(frame.window, mainExecutor, callback)
                        else takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)
                    }
                    .onFailure { done(null, null) }
            },
            240,
        )
    }

    internal fun imageForSearch(done: (Bitmap?) -> Unit) = capture { _, bitmap -> done(bitmap) }

    fun ocr(done: (List<Pair<String, Rect>>) -> Unit) = capture { frame, bitmap ->
        if (bitmap == null || frame == null || Build.VERSION.SDK_INT < 30)
            return@capture done(emptyList())
        val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        reader.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener { answer ->
            val lines =
                if (answer.isSuccessful && frame == captureFrame())
                    answer.result.textBlocks.flatMap { block ->
                        block.lines.mapNotNull { line ->
                            val box = line.boundingBox ?: return@mapNotNull null
                            frame.map(box, bitmap.width, bitmap.height)?.takeUnless(::blocks)?.let { line.text to it }
                        }
                    }
                else emptyList()
            bitmap.recycle()
            reader.close()
            done(lines)
        }
    }
}

fun AccessibilityNodeInfo.label() =
    (text?.takeIf { it.isNotBlank() } ?: contentDescription ?: "").toString().trim()

fun AccessibilityNodeInfo.rect() = Rect().also { getBoundsInScreen(it) }
