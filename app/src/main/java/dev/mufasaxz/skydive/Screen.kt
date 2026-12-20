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
    private var sketch: Studio? = null

    fun drawPad() {
        clear()
        val panel = Studio(this) { clear() }
        val params =
            WindowManager.LayoutParams(
                -1,
                -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            )
        if (runCatching { wm.addView(panel, params) }.isSuccess) {
            sketch = panel
            handler.postDelayed(fade, 120000)
        }
    }

    fun drawingCommand(s: String) = sketch?.voice(s) == true

    fun finishGlow() {
        if (sketch == null) clear()
    }

    private var lastAction = 0L

    override fun onServiceConnected() {
        sky.screen = this
        sky.update()
    }

    override fun onDestroy() {
        clear()
        dismiss()
        sky.screen = null
        sky.update()
        super.onDestroy()
    }

    override fun onInterrupt() {
        sky.session?.pause()
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (sky.session == null || e.packageName == packageName || dialog != null || sketch != null)
            return
        if (
            e.eventType == AccessibilityEvent.TYPE_TOUCH_INTERACTION_START ||
                (e.eventType in
                    listOf(
                        AccessibilityEvent.TYPE_VIEW_SCROLLED,
                        AccessibilityEvent.TYPE_VIEW_CLICKED,
                    ) && SystemClock.elapsedRealtime() - lastAction > 800L)
        )
            sky.session?.pause()
    }

    fun acted() {
        lastAction = SystemClock.elapsedRealtime()
    }

    fun clear() {
        handler.removeCallbacks(fade)
        sketch?.let { runCatching { wm.removeView(it) } }
        sketch = null
        edge?.let { runCatching { wm.removeView(it) } }
        edge = null
    }

    fun glow(
        bounds: Rect? = null,
        label: String = "",
        ink: String? = null,
        tool: Tool = Tool.ARROW,
    ) {
        if (!sky.unlocked || sketch != null) return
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
            this.tool = tool
            started = SystemClock.uptimeMillis()
            invalidate()
        }
        handler.removeCallbacks(fade)
        handler.postDelayed(fade, if (bounds != null || ink != null) 10000 else 3500)
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    fun confirm(title: String, message: String, accept: () -> Unit) {
        dismiss()
        val popup =
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Confirm") { _, _ ->
                    handler.postDelayed({ if (sky.unlocked && sky.session != null) accept() }, 300)
                }
                .create()
        dialog = popup
        popup.setOnDismissListener { if (dialog === popup) dialog = null }
        popup.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        popup.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        popup.show()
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

fun AccessibilityNodeInfo.label() = (text ?: contentDescription ?: "").toString().trim()

fun AccessibilityNodeInfo.rect() = Rect().also { getBoundsInScreen(it) }
