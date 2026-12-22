package dev.mufasaxz.freefall

import android.animation.ValueAnimator
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity

/** Freefall’s private, scrollable detail pages. */
abstract class PanelActivity : ComponentActivity() {
    protected val sky
        get() = application as Sky

    protected val colors by lazy { palette() }
    protected val column by lazy {
        LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    }
    protected val font by lazy { resources.getFont(dev.mufasaxz.freefall.control.R.font.pip_sans) }

    override fun onCreate(state: Bundle?) {
        setTheme(if (colors.dark) R.style.SkyDark else R.style.SkyTheme)
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.statusBarColor = colors.base
        window.navigationBarColor = colors.base
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !colors.dark
            isAppearanceLightNavigationBars = !colors.dark
        }
        val scroll =
            ScrollView(this).apply {
                isFillViewport = true
                addView(column)
            }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
            val padding =
                insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                        androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                )
            view.setPadding(padding.left, padding.top, padding.right, padding.bottom)
            insets
        }
        val side = maxOf(dp(21), (resources.displayMetrics.widthPixels - dp(548)) / 2)
        column.setPadding(side, dp(10), side, dp(30))
        setContentView(
            FrameLayout(this).apply {
                addView(Backdrop(this@PanelActivity), -1, -1)
                addView(scroll, -1, -1)
            }
        )
        add(
            label("‹   Back", 16, colors.accent, true).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(48)
                setOnClickListener { finish() }
            },
            0,
        )
    }

    protected fun <T : View> add(view: T, gap: Int = 12, holder: LinearLayout = column): T {
        holder.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(gap) })
        return view
    }

    protected fun label(
        value: String,
        size: Int = 15,
        color: Int = colors.fg,
        bold: Boolean = false,
    ) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            typeface = if (bold) Typeface.create(font, 610, false) else font
            setTextColor(color)
            setLineSpacing(dp(2).toFloat(), 1f)
            includeFontPadding = false
            if (size >= 24) {
                letterSpacing = -.04f
                isAccessibilityHeading = true
            }
        }

    protected fun rounded(primary: Boolean = false) =
        GradientDrawable().apply {
            cornerRadius = dp(23).toFloat()
            setColor(
                if (primary) this@PanelActivity.colors.accent else this@PanelActivity.colors.card
            )
            if (!primary)
                setStroke(dp(1), (this@PanelActivity.colors.fg and 0xffffff) or 0x19000000)
        }

    protected fun button(text: String, primary: Boolean = false, action: () -> Unit) =
        label(text, 16, if (primary) colors.onAccent else colors.fg, true).apply {
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = rounded(primary)
            minHeight = dp(54)
            gravity = Gravity.CENTER
            isFocusable = true
            setOnClickListener { action() }
        }

    protected fun reveal(view: View, index: Int) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        view.alpha = 0f
        view.translationY = dp(13).toFloat()
        view
            .animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(390)
            .setStartDelay(index.coerceAtMost(6) * 64L)
            .setInterpolator(android.view.animation.PathInterpolator(.17f, 1f, .33f, 1f))
            .start()
    }
}
