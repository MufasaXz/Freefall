package dev.mufasaxz.freefall

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.widget.doAfterTextChanged

/** Every country in one searchable list. The current choice has a tick and is already in view. */
internal class CountryList(context: Context, private var chosen: String, private val pick: (String) -> Unit) :
    SearchList(context, "Search countries", Regions.codes) {
    init {
        open()
    }

    override fun name(code: String) = Regions.name(code)

    override fun mark(code: String) = Regions.flag(code)

    override fun on(code: String) = code == chosen

    override fun tap(code: String) {
        chosen = code
        pick(code)
    }
}

/** The languages of the phone’s recognizer. [chosen] changes with every tap, the first one is used most. */
internal class LanguageList(context: Context, private val chosen: MutableList<String>) :
    SearchList(
        context,
        "Search languages",
        chosen + (SpeechPacks.languages - chosen.toSet()).sortedBy { SpeechPacks.title(it).substringAfter("  ·  ") },
    ) {
    init {
        open()
    }

    override val markSize get() = 13f

    override fun name(code: String) = SpeechPacks.title(code)

    override fun mark(code: String) = code.substringBefore('-').uppercase()

    override fun on(code: String) = code in chosen

    override fun tap(code: String) {
        if (code in chosen) {
            // Somebody has to be understood.
            if (chosen.size > 1) chosen -= code
        } else if (chosen.size < SpeechPacks.MOST) chosen += code
        else Toast.makeText(context, "Choose up to ${SpeechPacks.MOST}. Tap one to remove it.", Toast.LENGTH_SHORT).show()
    }
}

/** A long list with a search field on top. */
internal abstract class SearchList(context: Context, private val hint: String, private val codes: List<String>) :
    LinearLayout(context) {
    abstract fun name(code: String): String

    abstract fun mark(code: String): String

    /** Flags are drawn larger than letters. */
    protected open val markSize get() = 22f

    abstract fun on(code: String): Boolean

    abstract fun tap(code: String)

    private val tones = context.palette()
    private val font = resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans)
    private var shown = codes
    private val list = ListView(context)
    private val rows =
        object : BaseAdapter() {
            override fun getCount() = shown.size

            override fun getItem(i: Int) = shown[i]

            override fun getItemId(i: Int) = i.toLong()

            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val row = old as? LinearLayout ?: blank()
                val code = shown[i]
                val on = on(code)
                (row.getChildAt(0) as TextView).text = mark(code)
                (row.getChildAt(1) as TextView).apply {
                    // The mark makes “العربية” start where the other names do.
                    text = "\u200e" + name(code)
                    typeface = Typeface.create(font, if (on) 650 else 450, false)
                    setTextColor(if (on) tones.accent else tones.fg)
                }
                row.getChildAt(2).visibility = if (on) VISIBLE else INVISIBLE
                row.isSelected = on
                row.contentDescription = name(code) + if (on) ", selected" else ""
                return row
            }
        }

    private fun px(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()

    private fun blank() =
        LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(54)
            setPadding(px(16), 0, px(16), 0)
            addView(
                TextView(context).apply {
                    textSize = markSize
                    typeface = font
                    setTextColor(tones.muted)
                },
                LayoutParams(px(42), -2),
            )
            addView(
                TextView(context).apply { textSize = 16f },
                LayoutParams(0, -2, 1f),
            )
            addView(TextView(context).apply {
                text = "✓"
                textSize = 18f
                setTextColor(tones.accent)
            })
        }

    /** Called by the list itself once it knows what is chosen. */
    protected fun open() {
        orientation = VERTICAL
        background =
            GradientDrawable().apply {
                cornerRadius = px(24).toFloat()
                setColor(tones.card)
                setStroke(px(1), (tones.fg and 0xffffff) or 0x18000000)
            }
        clipToOutline = true
        val search =
            EditText(context).apply {
                hint = this@SearchList.hint
                setSingleLine()
                isSaveEnabled = false
                textSize = 16f
                typeface = font
                setTextColor(tones.fg)
                setHintTextColor(tones.muted)
                background = null
                setPadding(px(16), 0, px(16), 0)
                compoundDrawablePadding = px(12)
                val icon = context.getDrawable(R.drawable.globe)?.mutate()?.apply {
                    setTint(tones.accent)
                    setBounds(0, 0, px(22), px(22))
                }
                setCompoundDrawablesRelative(icon, null, null, null)
            }
        addView(search, LayoutParams(-1, px(54)))
        addView(
            View(context).apply { setBackgroundColor((tones.fg and 0xffffff) or 0x18000000) },
            LayoutParams(-1, px(1)),
        )
        list.divider = null
        list.adapter = rows
        list.isVerticalScrollBarEnabled = false
        list.setOnItemClickListener { _, _, i, _ ->
            tap(shown[i])
            rows.notifyDataSetChanged()
        }
        keepScrolling()
        addView(list, LayoutParams(-1, 0, 1f))
        search.doAfterTextChanged { text ->
            val words = text.toString().trim()
            shown =
                if (words.isEmpty()) codes
                else
                    codes
                        .filter { it.equals(words, true) || name(it).contains(words, true) }
                        .sortedByDescending { name(it).startsWith(words, true) }
            rows.notifyDataSetChanged()
            list.setSelection(if (words.isEmpty()) start() else 0)
        }
        list.setSelection(start())
    }

    private fun start() = (shown.indexOfFirst(::on) - 1).coerceAtLeast(0)

    /** The page around the list scrolls as well, and would otherwise take the gesture. */
    @SuppressLint("ClickableViewAccessibility")
    private fun keepScrolling() =
        list.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) v.parent.requestDisallowInterceptTouchEvent(true)
            false
        }
}
