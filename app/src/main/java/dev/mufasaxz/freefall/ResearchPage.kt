package dev.mufasaxz.freefall

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.*
import android.view.*
import android.webkit.*
import android.widget.*
import androidx.lifecycle.lifecycleScope
import dev.mufasaxz.freefall.control.CloudVoice
import dev.mufasaxz.freefall.control.WebFindings
import kotlinx.coroutines.*

/** Web lookups never receive the selected pixels or any tools for acting on the phone. */
class ResearchPage : PanelActivity() {
    companion object {
        // Pass selected pixels once inside this process. No URI, image or recognized text in
        // intents.
        private data class Photo(
            val id: String,
            val bitmap: android.graphics.Bitmap,
            val hint: String,
        )

        private var pending: Photo? = null

        internal fun fromPhoto(
            context: Context,
            photo: android.graphics.Bitmap,
            hint: String,
            similar: Boolean,
        ) {
            if (!(context.applicationContext as Sky).unlocked || photo.isRecycled) return
            val entry = Photo(java.util.UUID.randomUUID().toString(), photo, hint.take(80))
            pending = entry
            val next =
                Intent(context, ResearchPage::class.java)
                    .putExtra("visual", entry.id)
                    .putExtra("similar", similar)
            if (context !is android.app.Activity) next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(next)
            } finally {
                Handler(Looper.getMainLooper())
                    .postDelayed({ if (pending === entry) pending = null }, 5000L)
            }
        }

        internal fun open(context: Context, request: Research) {
            val intent =
                Intent(context, ResearchPage::class.java)
                    .putExtra("q", request.query)
                    .putExtra("advice", request.advice)
                    .putExtra("reddit", request.reddit)
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    private val market by lazy { Market(Regions.selected(sky)) }
    private lateinit var request: Research
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private var service: CloudVoice? = null
    private var job: Job? = null
    private val widgets = mutableListOf<WebView>()
    private var loaded = false
    private var photo: Photo? = null
    private lateinit var topic: TextView
    private val connected
        get() = Build.VERSION.SDK_INT >= 31 && CloudVoice.connected

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val text = intent.getStringExtra("q").orEmpty()
        val key = intent.getStringExtra("visual")
        if (key != null) {
            photo = pending?.takeIf { it.id == key } ?: return finish()
            pending = null
        }
        if (!sky.unlocked || (text.isBlank() && photo == null) || text.length > 300) return finish()
        request =
            Research(
                text,
                intent.getBooleanExtra("advice", false),
                intent.getBooleanExtra("reddit", false),
                intent.getBooleanExtra("similar", false),
            )
        val heading =
            when {
                request.advice -> "Buying guide"
                request.similar -> "Similar products"
                else -> "Compare prices"
            }
        add(label(heading, 29, colors.fg, true), 8)
        add(label("${market.country}  ·  ${market.currency}", 14, colors.accent, true), 6)
        topic = add(label(text.ifBlank { "Finding the product…" }, 19, colors.fg, true), 22)
        status =
            add(label("", 14, colors.muted), 8).apply {
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }
        results = add(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }, 2)
        if (photo != null) return
        directLinks()
        if (!loaded && state != null) retry("Search paused.")
    }

    private fun directLinks() {
        if (!connected) {
            status.text =
                if (Build.VERSION.SDK_INT >= 31)
                    "Connect AI in Settings for cited results. Or search directly."
                else "Choose a site to search."
            loaded = true
        }
        add(label("Search directly", 17, colors.fg, true), 22)
        val key = request.query
        val direct = buildList {
            if (request.advice) {
                add("Google" to market.google(key, false))
                add("Reddit" to "https://www.reddit.com/search/?q=" + Uri.encode(key))
            } else {
                for (site in market.stores) add(site.name to site.url(key))
                add("Google Shopping" to market.google(key, true))
            }
        }
        direct.forEachIndexed { i, (name, url) ->
            reveal(
                add(
                    button("$name   ↗") { browse(url) }.apply { gravity = Gravity.CENTER_VERTICAL },
                    8,
                ),
                i,
            )
        }
    }

    private fun identify(entry: Photo) {
        loaded = true
        results.removeAllViews()
        if (!connected) {
            topic.text = "Image search needs a vision model"
            status.text = "Connect Gemini or OpenAI in AI & models, then send the photo again."
            return
        }
        val client = CloudVoice()
        service = client
        status.text = "Looking for a match in ${market.country}…"
        add(ImageBloom(this).apply { working = true }, 6, results).layoutParams.height = dp(152)
        job =
            lifecycleScope.launch {
                val result =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val input = entry.bitmap
                            val scale = minOf(1f, 1080f / maxOf(input.width, input.height))
                            val scaled =
                                android.graphics.Bitmap.createScaledBitmap(
                                    input,
                                    (input.width * scale).toInt().coerceAtLeast(1),
                                    (input.height * scale).toInt().coerceAtLeast(1),
                                    true,
                                )
                            val jpeg =
                                try {
                                    ImageStudio.attachment(scaled)
                                } finally {
                                    if (scaled !== input) scaled.recycle()
                                }
                            try {
                                check(sky.unlocked && client.stillConnected())
                                client.identify(jpeg, entry.hint).query
                            } finally {
                                jpeg.fill(0)
                            }
                        }
                    }
                if (service !== client || !sky.unlocked || isFinishing || sky.guide) return@launch
                service = null
                val item =
                    result.getOrNull()?.takeIf { client.stillConnected() && !Goal.blocked(it) }
                        ?: return@launch retry(
                            (result.exceptionOrNull() as? CloudVoice.Failure)?.detail
                                ?: "I couldn’t match this photo. Try a closer view."
                        )
                photo = null
                topic.text = item
                request = request.copy(query = item)
                results.removeAllViews()
                directLinks()
                if (Research.needsReview(item, sky.reviews)) {
                    status.text = "Check the product name before sharing it with web search."
                    add(
                        button("Search for this product", true) { if (sky.unlocked) search() },
                        8,
                        results,
                    )
                } else search()
            }
    }

    override fun onResume() {
        super.onResume()
        if (!sky.unlocked) return finish()
        if (!loaded) search()
    }

    private fun search() {
        if (!sky.unlocked || sky.guide) return retry("Switch to Drive to search.")
        photo?.let {
            return identify(it)
        }
        if (!connected) return retry("Reconnect AI in Settings.")
        loaded = true
        clearWidgets()
        results.removeAllViews()
        val cloud = CloudVoice()
        service = cloud
        status.text = "Searching with ${CloudVoice.provider?.label}…"
        val spinner =
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                isIndeterminate = true
            }
        add(spinner, 10, results)
        job =
            lifecycleScope.launch {
                val answer =
                    withContext(Dispatchers.IO) {
                        runCatching { cloud.research(request.prompt(market)) }
                    }
                if (service !== cloud || !sky.unlocked || isFinishing) return@launch
                service = null
                if (!cloud.stillConnected()) return@launch retry("Search disconnected.")
                answer.fold(::showResults) {
                    retry(
                        (it as? CloudVoice.Failure)?.detail
                            ?: "Web search is unavailable. Try a site below."
                    )
                }
            }
    }

    private fun retry(message: String) {
        loaded = true
        status.text = message
        results.removeAllViews()
        if (connected) add(button("Search again") { search() }, 10, results)
    }

    internal fun showResults(data: WebFindings) {
        results.removeAllViews()
        sky.recent.forget()
        val listings =
            if (request.advice) emptyList() else market.prices(data, request.query, request.similar)
        val cards =
            if (listings.isNotEmpty()) {
                status.text =
                    if (listings.size == 1) "One matching listing. Check the final price."
                    else "${listings.size} stores · Lowest first. Check the variant."
                listings.map { entry ->
                    WebFindings.Line(
                        "${entry.store.name}   ·   ${entry.offer.display}\n${entry.offer.title}",
                        listOf(entry.source),
                    )
                }
            } else {
                val reddit =
                    data.lines.any {
                        it.sources.any { s ->
                            s.host == "reddit.com" || s.host.endsWith(".reddit.com")
                        }
                    }
                status.text =
                    when {
                        request.reddit && !reddit ->
                            "I couldn’t verify Reddit comments. Here are the other sources."
                        !request.advice -> "No comparable store prices. Check these sources."
                        else -> "Based on current web results. Check prices before buying."
                    }
                data.lines.filter { line ->
                    request.advice ||
                        !Market.includesPrice(line.text) && line.text.none(Char::isDigit)
                }
            }
        if (cards.isEmpty()) retry("No matching sources. Try a direct search.")
        else {
            // Reuse the cards the user can actually see, including a cited link per result.
            val copy = buildString {
                append(request.query)
                for (card in cards) {
                    val line = "\n\n" + card.text + "\n" + card.sources.firstOrNull()?.url.orEmpty()
                    if (length + line.length > 3500) break
                    append(line)
                }
            }
            if (copy.length > request.query.length) sky.recent.text(copy, prices = true)
        }
        for ((index, result) in cards.withIndex()) {
            val card =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(17), dp(15), dp(17), dp(4))
                    background = rounded()
                }
            val split = result.text.split('\n', limit = 2)
            add(
                label(split.first(), if (split.size > 1) 18 else 16, colors.fg, split.size > 1),
                0,
                card,
            )
            if (split.size > 1) add(label(split[1], 15, colors.muted), 6, card)
            for (source in result.sources) {
                add(
                    label("${source.host}  ↗", 14, colors.accent, true).apply {
                        isFocusable = true
                        minHeight = dp(48)
                        gravity = Gravity.CENTER_VERTICAL
                        setOnClickListener { browse(source.url) }
                    },
                    0,
                    card,
                )
            }
            reveal(add(card, 10, results), index)
        }
        for (html in data.suggestions) suggestions(html)
    }

    private fun browse(url: String) {
        if (!sky.unlocked || WebFindings.source(url) == null) return
        runCatching {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .addCategory(Intent.CATEGORY_BROWSABLE)
                )
            }
            .onFailure { Toast.makeText(this, "No browser available.", Toast.LENGTH_SHORT).show() }
    }

    private fun suggestions(html: String) {
        // Render Google's supplied search entry point without JS, file access or a native bridge.
        val widget = WebView(this)
        widget.settings.apply {
            javaScriptEnabled = false
            allowContentAccess = false
            allowFileAccess = false
            blockNetworkLoads = true
        }
        widget.webViewClient =
            object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest,
                ): Boolean {
                    if (request.isForMainFrame && request.hasGesture())
                        browse(request.url.toString())
                    return true
                }
            }
        widgets.add(widget)
        add(widget, 12, results)
        widget.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    override fun onStop() {
        job?.cancel()
        service?.let {
            it.cancel()
            service = null
            if (!isFinishing && sky.unlocked) retry("Search paused.")
        }
        if (!sky.unlocked) finish()
        super.onStop()
    }

    private fun clearWidgets() {
        widgets.forEach {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
        widgets.clear()
    }

    override fun onDestroy() {
        service?.cancel()
        clearWidgets()
        super.onDestroy()
    }
}
