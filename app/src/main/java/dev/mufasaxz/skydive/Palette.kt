package dev.mufasaxz.skydive

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

enum class Palette(
    val dark: Boolean,
    surface: Long,
    panel: Long,
    text: Long,
    secondary: Long,
    primary: Long,
    on: Long,
    tint: Long,
    highlight: Long,
    shadow: Long,
) {
    LIGHT(
        false,
        0xfffafcf9,
        0xffffffff,
        0xff11241a,
        0xff435a4e,
        0xff145b39,
        0xffffffff,
        0xffe0f4df,
        0xff087241,
        0xff07331e,
    ),
    DARK(
        true,
        0xff0e1411,
        0xff1c2821,
        0xffeff8ef,
        0xffb3c8ba,
        0xffa0edb1,
        0xff08391e,
        0xff173324,
        0xff58dc94,
        0xffefffe5,
    ),
    GEMINI(
        true,
        0xff080e23,
        0xff1b294c,
        0xfff8f7ff,
        0xffc4cee9,
        0xffa8d9ff,
        0xff102247,
        0xff283e7a,
        0xff69baff,
        0xfffff3ce,
    );

    val base = surface.toInt()
    val card = panel.toInt()
    val fg = text.toInt()
    val muted = secondary.toInt()
    val accent = primary.toInt()
    val onAccent = on.toInt()
    val halo = tint.toInt()
    val dots =
        IntArray(6) { i ->
            val color = Color.valueOf(highlight.toInt())
            val end = Color.valueOf(shadow.toInt())
            val f = i / 5f
            Color.argb(
                .55f + f * .45f,
                color.red() * (1 - f) + end.red() * f,
                color.green() * (1 - f) + end.green() * f,
                color.blue() * (1 - f) + end.blue() * f,
            )
        }
    val edge =
        when (name) {
            "GEMINI" ->
                intArrayOf(
                    0xff72caff.toInt(),
                    0xff5482ff.toInt(),
                    0xffbbeaff.toInt(),
                    0xff7c95ff.toInt(),
                    0xff72caff.toInt(),
                )
            "DARK" ->
                intArrayOf(
                    0xff60efaf.toInt(),
                    0xffcbff92.toInt(),
                    0xff42d8b2.toInt(),
                    0xff9affcc.toInt(),
                    0xff60efaf.toInt(),
                )
            else ->
                intArrayOf(
                    0xff0e9c6c.toInt(),
                    0xff88eb9b.toInt(),
                    0xff1f936b.toInt(),
                    0xff60e3b7.toInt(),
                    0xff0e9c6c.toInt(),
                )
        }
}

fun Context.palette(): Palette {
    val theme = getSharedPreferences("setup", Context.MODE_PRIVATE).getString("theme", "System")
    return when (theme) {
        "Light" -> Palette.LIGHT
        "Dark" -> Palette.DARK
        "Gemini" -> Palette.GEMINI
        else ->
            if (
                resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                    Configuration.UI_MODE_NIGHT_YES
            )
                Palette.DARK
            else Palette.LIGHT
    }
}
