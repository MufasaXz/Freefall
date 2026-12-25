package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import dev.mufasaxz.freefall.control.BluFigure
import kotlin.math.*

/** The composer remains mounted while the large Blu settles beside the first answer. */
internal class ChatPane(
    context: Context,
    private val startY: Float,
    private val startSize: Float,
    close: () -> Unit,
    private val speak: (String) -> Unit,
) : LinearLayout(context) {
    val session = BluChat((context.applicationContext as? Sky)?.muse) {
        (context.applicationContext as? Sky)?.hindi == true
    }
    private val palette = context.palette()
    private val font = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
    private val entries = LinearLayout(context).apply { orientation = VERTICAL }
    private val messages =
        ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(entries, -1, -2)
        }
    private val began = frameTime()
    private var pending: ReplyView? = null
    private var active: ChatBlu? = null
    private var arrived = !ValueAnimator.areAnimatorsEnabled() || startSize < 1f
    private val flight = BluFigure(context).apply { resize(startSize) }
    private val target = Rect()
    private val line =
        TextView(context).apply {
            setTextColor(palette.muted)
            typeface = font
            textSize = 14f
            maxLines = 2
            gravity = Gravity.CENTER
            visibility = GONE
        }

    init {
        orientation = VERTICAL
        addView(
            TextView(context).apply {
                typeface = Typeface.create(font, 560, false)
                text = "×   Close chat"
                textSize = 14f
                isFocusable = true
                contentDescription = "Close chat"
                setTextColor(palette.fg)
                setPadding(dp(18), 0, dp(18), 0)
                gravity = Gravity.CENTER
                background =
                    GradientDrawable().apply {
                        cornerRadius = dp(25).toFloat()
                        setColor(if (palette.dark) 0x221e112e else 0x78ffffff)
                        setStroke(dp(1), 0x40ffffff)
                    }
                setOnClickListener { close() }
            },
            LayoutParams(-2, dp(48)).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        addView(messages, LayoutParams(-1, 0, 1f).apply { topMargin = dp(16) })
        addView(line, -1, -2)
        entries.setPadding(0, dp(8), 0, dp(16))
    }

    // The outer Home ScrollView measures once without a height, then distributes its viewport.
    // Let the inner list do the scrolling, even with the keyboard open.
    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(
            w,
            if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED)
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.EXACTLY)
            else h,
        )
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (h > 0) bottom()
    }

    private fun dp(v: Int) = context.dp(v)

    private fun animateIn(view: View, delay: Long) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        view.alpha = 0f
        view.translationY = dp(16).toFloat()
        view
            .animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay)
            .setDuration(310)
            .setInterpolator(android.view.animation.PathInterpolator(.18f, 1f, .29f, 1f))
            .start()
    }

    private fun bottom() {
        messages.doOnPreDraw {
            messages.scrollTo(0, (entries.height - messages.height).coerceAtLeast(0))
        }
    }

    private fun surface(me: Boolean) =
        GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                when {
                    me && palette.dark ->
                        intArrayOf(palette.tone(0xffa386ed.toInt()), palette.tone(0xffc09bf6.toInt()), palette.tone(0xffecceff.toInt()))
                    me -> intArrayOf(palette.tone(0xff7657be.toInt()), palette.tone(0xff523091.toInt()))
                    palette.dark -> intArrayOf(palette.tone(0xff242033.toInt()), palette.tone(0xff171620.toInt()))
                    else -> intArrayOf(Color.WHITE, 0xfffcfaff.toInt())
                },
            )
            .apply {
                val r = dp(21).toFloat()
                val s = dp(6).toFloat()
                cornerRadii =
                    if (me) floatArrayOf(r, r, r, r, s, s, r, r)
                    else floatArrayOf(s, s, r, r, r, r, r, r)
                setStroke(dp(1), if (palette.dark) 0x1effffff else 0x1269509a)
            }

    fun append(words: String) {
        interrupt()
        active?.apply {
            visibility = VISIBLE
            alpha = 1f
            rest()
        }
        val first = entries.childCount == 0
        while (entries.childCount >= 40) entries.removeViews(0, 2)
        val user =
            TextView(context).apply {
                typeface = Typeface.create(font, 510, false)
                text = words
                maxWidth = (min(resources.displayMetrics.widthPixels, dp(570)) * .72f).toInt()
                setTextColor(if (palette.dark) palette.tone(0xff211338.toInt()) else Color.WHITE)
                textSize = 16f
                setLineSpacing(dp(2).toFloat(), 1f)
                background = surface(true)
                setPadding(dp(16), dp(11), dp(16), dp(11))
            }
        entries.addView(
            user,
            LayoutParams(-2, -2).apply {
                gravity = Gravity.END
                if (!first) topMargin = dp(24)
            },
        )
        animateIn(user, if (first) 75L else 0L)
        val row =
            LinearLayout(context).apply {
                gravity = Gravity.TOP
                isBaselineAligned = false
            }
        val avatar = ChatBlu(context).apply { if (!arrived) visibility = INVISIBLE }
        active = avatar
        row.addView(avatar, dp(44), dp(48))
        val answer =
            ReplyView(context, palette).apply {
                typeface = font
                background = surface(false)
                setPadding(dp(15), dp(12), dp(15), dp(12))
                contentDescription = "Blu is thinking"
            }
        pending = answer
        row.addView(
            answer,
            LayoutParams(-2, -2).apply {
                marginStart = dp(6)
                marginEnd = dp(5)
            },
        )
        entries.addView(row, LayoutParams(-1, -2).apply { topMargin = dp(18) })
        animateIn(answer, if (first) 320L else 100L)
        bottom()
    }

    fun finish(words: String, read: Boolean = true) {
        val answer = pending ?: return
        val follow = !messages.canScrollVertically(1)
        pending = null
        answer.reveal(
            words,
            if (!arrived) (began + 480 - frameTime()).coerceAtLeast(0) else 0,
        )
        active?.apply {
            answering()
            if (read) {
                contentDescription = "Read Blu’s reply aloud"
                setOnClickListener { speak(words) }
            }
        }
        if (follow)
            messages.doOnPreDraw {
                val row = answer.parent as? View ?: return@doOnPreDraw
                messages.scrollTo(
                    0,
                    minOf(
                        (entries.height - messages.height).coerceAtLeast(0),
                        (row.top - dp(54)).coerceAtLeast(0),
                    ),
                )
            }
    }

    private val widgets = mutableListOf<android.webkit.WebView>()

    fun dispose() {
        widgets.forEach {
            (it.parent as? LinearLayout)?.removeView(it)
            it.destroy()
        }
        widgets.clear()
    }

    fun sources(result: SearchResult) {
        fun browse(url: String) {
            val source = dev.mufasaxz.freefall.control.WebFindings.source(url) ?: return
            runCatching {
                context.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(source.url),
                    )
                )
            }
        }
        val column = LinearLayout(context).apply { orientation = VERTICAL }
        val row = entries.getChildAt(entries.childCount - 1) as? LinearLayout ?: return
        val answer = row.getChildAt(1) ?: return
        row.removeView(answer)
        column.addView(answer, LayoutParams(-1, -2))
        row.addView(column, LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        for ((i, card) in result.cards.withIndex()) {
            val tile =
                LinearLayout(context).apply {
                    orientation = VERTICAL
                    setPadding(dp(16), dp(12), dp(16), dp(12))
                    background =
                        GradientDrawable().apply {
                            cornerRadius = dp(18).toFloat()
                            setColor(palette.card)
                            setStroke(dp(1), palette.halo)
                        }
                    isFocusable = true
                    val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
                    val logo =
                        StoreSearch.logo(card.storeDomain?.let { "https://$it/" } ?: card.url)
                    if (logo != null)
                        head.addView(
                            android.widget.ImageView(context).apply {
                                setImageResource(logo)
                                background =
                                    GradientDrawable().apply {
                                        setColor(Color.WHITE)
                                        cornerRadius = dp(9).toFloat()
                                    }
                                clipToOutline = true
                                setPadding(dp(3), dp(3), dp(3), dp(3))
                            },
                            LayoutParams(dp(32), dp(32)).apply { marginEnd = dp(10) },
                        )
                    head.addView(
                        TextView(context).apply {
                            typeface = Typeface.create(font, 620, false)
                            text = card.title
                            setTextColor(palette.fg)
                            textSize = 15f
                            maxLines = 2
                            ellipsize = android.text.TextUtils.TruncateAt.END
                        },
                        LayoutParams(0, -2, 1f),
                    )
                    head.addView(
                        TextView(context).apply {
                            text = "↗"
                            textSize = 18f
                            setTextColor(palette.muted)
                        }
                    )
                    addView(head, LayoutParams(-1, -2))
                    card.price?.let { price ->
                        addView(
                            TextView(context).apply {
                                typeface = Typeface.create(font, 680, false)
                                text = price
                                textSize = 23f
                                setTextColor(palette.accent)
                                setPadding(0, dp(8), 0, 0)
                            }
                        )
                        if (i == 0 && result.cards.size > 1)
                            addView(
                                TextView(context).apply {
                                    text = "Lowest found"
                                    textSize = 12f
                                    setTextColor(
                                        if (palette.dark) 0xff81e7bd.toInt() else 0xff146844.toInt()
                                    )
                                    typeface = Typeface.create(font, 600, false)
                                }
                            )
                    }
                    if (card.detail != card.storeDomain)
                        addView(
                            TextView(context).apply {
                                typeface = font
                                text = card.detail
                                setTextColor(palette.muted)
                                textSize = 14f
                                maxLines = 3
                                ellipsize = android.text.TextUtils.TruncateAt.END
                                setPadding(0, dp(5), 0, 0)
                            }
                        )
                    setOnClickListener { browse(card.url) }
                }
            column.addView(tile, LayoutParams(-1, -2).apply { topMargin = dp(8) })
            animateIn(tile, 270L + i * 55L)
        }
        for (html in result.html.take(3)) {
            val widget = android.webkit.WebView(context)
            widget.settings.apply {
                javaScriptEnabled = false
                allowContentAccess = false
                allowFileAccess = false
                blockNetworkLoads = true
            }
            widget.webViewClient =
                object : android.webkit.WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: android.webkit.WebView,
                        request: android.webkit.WebResourceRequest,
                    ): Boolean {
                        if (request.isForMainFrame && request.hasGesture())
                            browse(request.url.toString())
                        return true
                    }
                }
            widgets.add(widget)
            column.addView(widget, LayoutParams(-1, -2).apply { topMargin = dp(8) })
            widget.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        }
    }

    fun interrupt() {
        session.stop()
        if (pending != null) finish("Stopped.", false)
    }

    fun listening(text: String?) {
        line.visibility = if (text.isNullOrBlank()) GONE else VISIBLE
        line.text = text
    }

    override fun dispatchDraw(canvas: Canvas) {
        val t = ((frameTime() - began) / 530f).coerceIn(0f, 1f)
        if (!arrived && t >= 1f) {
            arrived = true
            active?.visibility = VISIBLE
        }
        super.dispatchDraw(canvas)
        if (arrived) return
        val blu = active ?: return
        if (blu.width == 0) return
        target.set(0, 0, blu.width, blu.height)
        offsetDescendantRectToMyCoords(blu, target)
        val u = 1 - (1 - t).pow(3)
        val arc = sin(PI.toFloat() * t)
        val x = width * .5f + (target.exactCenterX() - width * .5f) * u
        val y = startY + (target.exactCenterY() - startY) * u - dp(43) * arc
        flight.pose.roll = -13 * arc
        flight.pose.gazeX = 7 * arc
        flight.pose.rightY = 118 - 47 * arc
        flight.draw(canvas, x, y, startSize + (blu.width - startSize) * u)
        postInvalidateOnAnimation()
    }
}

/** Keep older avatars still. Only the most recent one blinks and responds. */
private class ChatBlu(context: Context) : View(context) {
    private val blu = BluFigure(context)
    private var start = frameTime()
    private var thinking = true
    private var live = true

    fun rest() {
        live = false
        invalidate()
    }

    fun answering() {
        start = frameTime()
        thinking = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val moving = live && ValueAnimator.areAnimatorsEnabled()
        val seconds = if (moving) (frameTime() - start) / 1000f else 0f
        val pose = blu.pose
        pose.reset()
        if (moving) {
            pose.openLeft = Arrival.blink(seconds + 1.3f)
            pose.openRight = pose.openLeft
            pose.gazeX = 5f
            pose.roll = 3 * sin(seconds * 2)
            if (thinking) pose.think(seconds, .88f)
            else if (seconds < 1.9f) {
                val wave = sin(PI.toFloat() * seconds / 1.9f)
                pose.grin = wave * (.62f + .36f * sin(seconds * 22))
                pose.lift = wave * 4 * sin(seconds * 10)
                pose.rightY -= wave * 27
            }
            if (isShown) postInvalidateOnAnimation()
        }
        blu.draw(canvas, width * .5f, height * .5f, width.toFloat())
    }
}

/** Use the final line breaks from the first frame, revealing text without reflow. */
private class ReplyView(context: Context, private val palette: Palette) :
    androidx.appcompat.widget.AppCompatTextView(context) {
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accent }
    private var started = -1L
    private var duration = 0L
    private val clip = Path()

    init {
        setTextColor(palette.fg)
        textSize = 16f
        setLineSpacing(context.dp(3).toFloat(), 1f)
        minWidth = context.dp(70)
        minHeight = context.dp(48)
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }

    fun reveal(answer: String, delay: Long) {
        contentDescription = null
        started = frameTime() + delay
        duration = (answer.length * 14L).coerceIn(270, 1900)
        text = answer
        setTextIsSelectable(true)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = frameTime()
        val animate = ValueAnimator.areAnimatorsEnabled()
        if (started < 0) {
            val t = if (animate) (now % 1200) / 1200f else 0f
            val d = resources.displayMetrics.density
            repeat(3) { i ->
                val b = max(0f, sin(t * PI.toFloat() * 2 - i * .69f))
                dots.alpha = (134 + 119 * b).toInt()
                canvas.drawCircle(
                    width * .5f + (i - 1) * 11 * d,
                    height * .51f - b * 4 * d,
                    (2.75f + .55f * b) * d,
                    dots,
                )
            }
            if (animate && isShown) postInvalidateOnAnimation()
            return
        }
        if (!animate || now >= started + duration || layout == null) return super.onDraw(canvas)
        postInvalidateOnAnimation()
        if (now < started) return
        val progress = (now - started).toFloat() / duration
        val at = (progress * text.length).toInt()
        val body = layout
        val n = body.getLineForOffset(at)
        val y = body.getLineTop(n).toFloat() + totalPaddingTop
        val edge = body.getPrimaryHorizontal(at) + totalPaddingLeft
        val right = body.getParagraphDirection(n) > 0
        clip.rewind()
        clip.addRect(0f, 0f, width.toFloat(), y, Path.Direction.CW)
        clip.addRect(
            if (right) 0f else edge,
            y,
            if (right) edge else width.toFloat(),
            body.getLineBottom(n) + totalPaddingTop.toFloat(),
            Path.Direction.CW,
        )
        canvas.save()
        canvas.clipPath(clip)
        super.onDraw(canvas)
        canvas.restore()
    }
}
