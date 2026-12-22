package dev.mufasaxz.freefall

import android.content.Context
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
    DAY(
        false,
        0xfff5f6fc,
        0xffffffff,
        0xff19162b,
        0xff57566d,
        0xff5639a7,
        0xffffffff,
        0xffe6e4fb,
        0xff6338c3,
        0xff9948a4,
    ),
    NIGHT(
        true,
        0xff090a10,
        0xff1a1a24,
        0xfff8f7ff,
        0xffb7b5ca,
        0xffd0baff,
        0xff26143d,
        0xff282445,
        0xffa696ff,
        0xfffaedff,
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
        intArrayOf(
            0xffcfadff.toInt(),
            0xff8074f8.toInt(),
            0xffedc5ff.toInt(),
            0xff928bff.toInt(),
            0xffcfadff.toInt(),
        )
}

fun Context.palette(): Palette =
    if (
        getSharedPreferences("setup", Context.MODE_PRIVATE).getString("theme", null) in
            setOf("Day", "Light")
    )
        Palette.DAY
    else Palette.NIGHT
