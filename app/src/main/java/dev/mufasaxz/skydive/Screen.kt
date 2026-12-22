package dev.mufasaxz.skydive

import android.accessibilityservice.AccessibilityService
import android.app.AlertDialog
import android.graphics.*
import android.os.*
import android.view.*
import android.view.accessibility.*
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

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

    fun finishGlow() {
        if (edge?.illustration == null && edge?.ink == null) clear()
    }

    fun feedback(text: String) {
        if (edge?.box == null && edge?.illustration == null && edge?.ink == null && dialog == null)
            glow(label = text)
    }

    private var lastAction = 0L
    private var pill: android.widget.LinearLayout? = null
    private var line: android.widget.TextView? = null

    fun progress() {
        val active =
            sky.unlocked && sky.ui == null && (sky.active || sky.engine.navigating) && !reviewing
        if (!active) {
            pill?.let { runCatching { wm.removeView(it) } }
            pill = null
            line = null
            return
        }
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
                    setPadding(dp(16), 0, dp(2), 0)
                    elevation = dp(4).toFloat()
                }
            val label =
                android.widget.TextView(this).apply {
                    setTextColor(colors.fg)
                    textSize = 14f
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
            row.addView(label, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(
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
                        if (Build.VERSION.SDK_INT >= 31) dev.freedive.BluControl.stop()
                        clear()
                        sky.show("Stopped.")
                    }
                },
                dp(68),
                dp(48),
            )
            val params =
                WindowManager.LayoutParams(
                        minOf(dp(324), resources.displayMetrics.widthPixels - dp(28)),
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
            if (runCatching { wm.addView(row, params) }.isFailure) return
            pill = row
            line = label
        }
        line?.text = sky.status.ifBlank { if (sky.active) "Listening…" else "Working…" }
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
        sky.border.sync()
        sky.update()
    }

    override fun onDestroy() {
        sky.engine.cancel()
        clear()
        dismiss()
        pill?.let { runCatching { wm.removeView(it) } }
        pill = null
        line = null
        sky.screen = null
        sky.border.sync()
        sky.update()
        super.onDestroy()
    }

    override fun onInterrupt() {
        sky.session?.pause()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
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

    fun acted() {
        lastAction = SystemClock.elapsedRealtime()
    }

    fun clear() {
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

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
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

    fun root(): AccessibilityNodeInfo? {
        if (!sky.unlocked) return null
        val root = rootInActiveWindow ?: return null
        val id = root.packageName?.toString() ?: return null
        if (
            Commands.protectedPackage(id) ||
                root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.isPassword == true
        )
            return null
        return root
    }

    fun nodes(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val list = mutableListOf<AccessibilityNodeInfo>()
        var count = 0
        fun add(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || ++count > 420 || depth > 32 || n.isPassword) return
            if (n.isVisibleToUser) list.add(n)
            for (i in 0 until minOf(100, n.childCount)) add(n.getChild(i), depth + 1)
        }
        add(root, 0)
        return list
    }

    fun ocr(done: (List<Pair<String, Rect>>) -> Unit) {
        if (Build.VERSION.SDK_INT < 30 || root() == null) return done(emptyList())
        val window = root()?.windowId
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onFailure(errorCode: Int) = done(emptyList())

                override fun onSuccess(result: ScreenshotResult) {
                    val bitmap =
                        result.hardwareBuffer.use {
                            Bitmap.wrapHardwareBuffer(it, result.colorSpace)
                                ?.copy(Bitmap.Config.ARGB_8888, false)
                        } ?: return done(emptyList())
                    val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    reader.process(InputImage.fromBitmap(bitmap, 0)).addOnCompleteListener {
                        val lines =
                            if (it.isSuccessful && root()?.windowId == window)
                                it.result.textBlocks.flatMap { b ->
                                    b.lines.mapNotNull { l ->
                                        l.boundingBox?.let { r -> l.text to r }
                                    }
                                }
                            else emptyList()
                        bitmap.recycle()
                        reader.close()
                        done(lines)
                    }
                }
            },
        )
    }
}

fun AccessibilityNodeInfo.label() =
    (text?.takeIf { it.isNotBlank() } ?: contentDescription ?: "").toString().trim()

fun AccessibilityNodeInfo.rect() = Rect().also { getBoundsInScreen(it) }
