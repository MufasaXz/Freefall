package dev.mufasaxz.skydive

import android.app.AlertDialog
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dev.freedive.CloudVoice
import java.io.ByteArrayOutputStream

/** Private activity. Neither screen contents nor provider credentials go in an intent. */
class VisualSearch : ComponentActivity() {
    private val sky
        get() = application as Sky

    private val colors by lazy { palette() }
    private val font by lazy { resources.getFont(dev.freedive.R.font.pip_sans) }
    private lateinit var image: CircleSelection
    private lateinit var query: EditText
    private lateinit var note: TextView
    private lateinit var identify: TextView
    private lateinit var search: TextView
    private var provider: CloudVoice? = null
    private var store = Shop.GOOGLE
    private var request = Shopping()
    private var version = 0
    private var pickerOpen = false
    private var initialQuery = ""
    private val photos =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            pickerOpen = false
            if (uri == null || !sky.unlocked) return@registerForActivityResult
            val id = ++version
            note.text = "Opening photo…"
            kotlin.concurrent.thread(name = "Read selected photo") {
                val photo =
                    runCatching {
                            require(uri.scheme == "content")
                            ImageDecoder.decodeBitmap(
                                ImageDecoder.createSource(contentResolver, uri)
                            ) { decoder, info, _ ->
                                val size = maxOf(info.size.width, info.size.height)
                                require(size in 1..64000)
                                decoder.setTargetSampleSize((size + 1799) / 1800)
                                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            }
                        }
                        .getOrNull()
                runOnUiThread {
                    if (id == version && !isDestroyed && sky.unlocked) {
                        image.photo = photo
                        query.setText(initialQuery)
                        note.text =
                            if (photo == null) "Can’t read this photo. Choose another one."
                            else hint()
                        ready()
                    }
                }
            }
        }

    companion object {
        private class Selection(
            val request: Shopping,
            val bitmap: Bitmap?,
            val autoCompare: Boolean,
        )

        private var pending: Selection? = null

        internal fun open(
            sky: Sky,
            request: Shopping,
            bitmap: Bitmap?,
            autoCompare: Boolean = false,
        ) {
            if (!sky.unlocked) return
            val entry = Selection(request, bitmap, autoCompare && bitmap != null && !request.cart)
            pending = entry
            val context: Context = sky.ui ?: sky.screen ?: sky
            runCatching {
                    context.startActivity(
                        Intent(context, VisualSearch::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
                .onFailure {
                    pending = null
                    sky.show("Open Circle to Search in Settings.")
                }
            Handler(Looper.getMainLooper())
                .postDelayed({ if (pending === entry) pending = null }, 5000)
        }
    }

    private fun cloud() = Build.VERSION.SDK_INT >= 31 && CloudVoice.connected

    private fun hint() =
        when {
            image.photo == null -> "Choose a photo or screenshot. You can also type a product name."
            cloud() ->
                "Identify sends only the circled pixels and item name to ${CloudVoice.provider?.label}."
            else ->
                "Read text on this phone or type a name. Connect AI on Home for image recognition."
        }

    private fun ready() {
        identify.text =
            if (cloud()) "Identify with ${CloudVoice.provider?.label}" else "Read circled text"
        identify.isEnabled = image.photo != null && !image.busy
        identify.alpha = if (identify.isEnabled) 1f else .43f
        search.text =
            if (request.cart && store != Shop.GOOGLE) "Find & review for bag" else "Compare prices"
        search.isEnabled = query.text.isNotBlank() && !image.busy
        search.alpha = if (search.isEnabled) 1f else .5f
    }

    private fun surface(radius: Int, primary: Boolean = false) =
        GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(
                if (primary) this@VisualSearch.colors.accent else this@VisualSearch.colors.card
            )
        }

    private fun label(value: String, size: Int, color: Int) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            typeface = font
            includeFontPadding = false
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(if (colors.dark) R.style.SkyDark else R.style.SkyTheme)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val entry = pending
        pending = null
        request = entry?.request ?: Shopping(visual = true)
        store = request.shop
        initialQuery = request.query
        val content =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val margin = maxOf(dp(20), (resources.displayMetrics.widthPixels - dp(560)) / 2)
                setPadding(margin, dp(8), margin, dp(20))
            }
        val scroll =
            ScrollView(this).apply {
                isFillViewport = true
                setBackgroundColor(colors.base)
                addView(content)
                if (Build.VERSION.SDK_INT >= 30)
                    setOnApplyWindowInsetsListener { v, ins ->
                        val insets =
                            ins.getInsets(
                                WindowInsets.Type.systemBars() or
                                    WindowInsets.Type.ime() or
                                    WindowInsets.Type.displayCutout()
                            )
                        v.setPadding(insets.left, insets.top, insets.right, insets.bottom)
                        ins
                    }
            }
        setContentView(scroll)
        fun add(view: View, gap: Int = 10) {
            content.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(gap) })
        }
        fun button(title: String, primary: Boolean = false, action: () -> Unit) =
            label(title, 16, if (primary) colors.onAccent else colors.fg).apply {
                minHeight = dp(50)
                gravity = Gravity.CENTER
                background = surface(25, primary)
                isFocusable = true
                filterTouchesWhenObscured = true
                setOnClickListener { action() }
            }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        bar.addView(
            label("‹   Back", 16, colors.accent).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        bar.addView(
            label("Choose photo", 16, colors.accent).apply {
                minHeight = dp(48)
                gravity = Gravity.CENTER
                setOnClickListener {
                    if (!image.busy && !pickerOpen) {
                        pickerOpen = true
                        runCatching { photos.launch("image/*") }
                            .onFailure {
                                pickerOpen = false
                                note.text = "No photo picker available."
                            }
                    }
                }
            }
        )
        add(bar, 0)
        add(
            label("Circle to Search", 28, colors.fg).apply {
                typeface = Typeface.create(font, 650, false)
                letterSpacing = -.03f
            },
            4,
        )
        add(label("Tap an item or draw a loop around it.", 15, colors.muted), 5)
        image =
            CircleSelection(this).apply {
                background = surface(22)
                clipToOutline = true
                photo = entry?.bitmap
                changed = {
                    query.setText(initialQuery)
                    note.text = hint()
                    ready()
                }
            }
        content.addView(
            image,
            LinearLayout.LayoutParams(-1, dp(226), 1f).apply { topMargin = dp(14) },
        )
        note =
            label(hint(), 14, colors.muted).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        add(note)
        identify = button("Identify") { identifyItem() }
        add(identify)
        query =
            EditText(this).apply {
                setSingleLine()
                setText(initialQuery)
                setTextColor(colors.fg)
                setHintTextColor(colors.muted)
                textSize = 16f
                typeface = font
                isSaveEnabled = false
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                if (Build.VERSION.SDK_INT >= 30)
                    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
                hint = "Product or search words"
                filters = arrayOf(android.text.InputFilter.LengthFilter(100))
                background = surface(16)
                setPadding(dp(15), dp(13), dp(15), dp(13))
            }
        add(query)
        val row = LinearLayout(this)
        val country = Regions.selected(sky)
        val regional = if (country == "IN") emptyList() else Market(country).stores
        var direct: Retailer? = null
        fun displayName() = direct?.name ?: if (store == Shop.GOOGLE) "All stores" else store.title
        val site = button(displayName()) {}
        site.setOnClickListener {
            val labels =
                if (country == "IN") Shop.entries.drop(1).map { it.title }
                else regional.map { it.name }
            AlertDialog.Builder(this)
                .setTitle("Search in")
                .setItems((listOf("All stores") + labels).toTypedArray()) { _, i ->
                    direct = regional.getOrNull(i - 1)
                    store = if (country == "IN") Shop.entries[i] else Shop.GOOGLE
                    site.text = displayName()
                    ready()
                }
                .show()
        }
        site.textSize = 14f
        row.addView(site, LinearLayout.LayoutParams(0, -1, 1f))
        search =
            button("Compare prices", true) {
                if (!sky.unlocked || image.busy || sky.guide) {
                    note.text = "Switch to Drive on Home to open a shop."
                    return@button
                }
                val words = query.text.toString().trim()
                if (words.isBlank() || Goal.blocked(words) || words.any(Char::isISOControl)) {
                    query.error = "Use a product name"
                    return@button
                }
                val selection = direct
                if (store == Shop.GOOGLE && selection == null)
                    ResearchPage.open(this, Research(words))
                else if (sky.screen == null || selection != null) {
                    runCatching {
                            startActivity(
                                if (selection == null) store.search(words, country)
                                else
                                    Intent(
                                            Intent.ACTION_VIEW,
                                            android.net.Uri.parse(selection.url(words)),
                                        )
                                        .addCategory(Intent.CATEGORY_BROWSABLE)
                            )
                        }
                        .onFailure {
                            note.text = "No shopping app or browser is available."
                            return@button
                        }
                } else {
                    sky.engine.cancel()
                    sky.engine.shop(
                        Shopping(
                            words,
                            store,
                            compare = true,
                            cart = request.cart && store != Shop.GOOGLE,
                        )
                    )
                }
                finish()
            }
        search.textSize = 14f
        row.addView(search, LinearLayout.LayoutParams(0, -2, 1.2f).apply { marginStart = dp(7) })
        add(row)
        query.doAfterTextChanged { ready() }
        ready()
        if (entry?.bitmap == null && savedInstanceState == null) bar.getChildAt(1).performClick()
        else if (
            entry?.autoCompare == true &&
                savedInstanceState == null &&
                cloud() &&
                !sky.guide &&
                sky.unlocked
        )
            identifyItem(true)
    }

    private fun identifyItem(autoCompare: Boolean = false) {
        val clip = image.crop(fullPhoto = autoCompare) ?: return
        val id = ++version
        image.busy = true
        query.isEnabled = false
        ready()
        note.text =
            if (autoCompare) "Finding the product for a price comparison…"
            else "Looking at the selection…"
        fun complete(name: String?, box: List<Int>?, error: String) {
            if (version != id || isDestroyed || !sky.unlocked) return
            image.busy = false
            query.isEnabled = true
            if (name.isNullOrBlank()) note.text = error
            else {
                if (box != null) image.locate(box)
                query.setText(name.take(100))
                if (
                    autoCompare &&
                        cloud() &&
                        !isFinishing &&
                        !sky.guide &&
                        !Goal.blocked(name) &&
                        !Research.needsReview(name, sky.reviews)
                ) {
                    ResearchPage.open(this, Research(name))
                    finish()
                    return
                }
                note.text = "Check the words below, then choose where to compare live prices."
            }
            ready()
        }
        if (!cloud()) {
            val reader = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            reader.process(InputImage.fromBitmap(clip, 0)).addOnCompleteListener {
                val text =
                    if (it.isSuccessful)
                        it.result.textBlocks.firstOrNull()?.lines?.firstOrNull()?.text
                    else null
                reader.close()
                clip.recycle()
                complete(text, null, "No readable label here. Type the name or connect AI.")
            }
            return
        }
        val model = CloudVoice()
        provider = model
        val topic = query.text.toString().trim().take(80)
        kotlin.concurrent.thread(name = "Identify selection") {
            val result = runCatching {
                val bytes =
                    ByteArrayOutputStream().use { buffer ->
                        check(clip.compress(Bitmap.CompressFormat.JPEG, 88, buffer))
                        buffer.toByteArray()
                    }
                try {
                    model.identify(bytes, topic)
                } finally {
                    bytes.fill(0)
                }
            }
            clip.recycle()
            runOnUiThread {
                if (provider !== model) return@runOnUiThread
                provider = null
                val item = result.getOrNull()?.takeIf { model.stillConnected() }
                complete(
                    item?.query,
                    item?.box,
                    (result.exceptionOrNull() as? CloudVoice.Failure)?.detail
                        ?: "Couldn’t identify this item. Type its name or try again.",
                )
            }
        }
    }

    override fun onPause() {
        if (::image.isInitialized && image.busy) {
            version++
            provider?.cancel()
            provider = null
            image.busy = false
            query.isEnabled = true
            note.text = hint()
            ready()
        }
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        if (!pickerOpen && ::image.isInitialized) {
            image.photo = null
            finish()
        }
    }

    override fun onDestroy() {
        version++
        provider?.cancel()
        super.onDestroy()
    }
}
