package dev.mufasaxz.freefall.control

import android.app.Activity
import android.content.Context
import android.view.WindowInsetsController

internal class Appearance(context: Context) {
    val day =
        context.getSharedPreferences("setup", Context.MODE_PRIVATE).getString("theme", null) ==
            "Day"
    val base = if (day) 0xfff8f7fc.toInt() else 0xff090a10.toInt()
    val text = if (day) 0xff19162b.toInt() else 0xfff8f7ff.toInt()
    val panel = if (day) 0xffffffff.toInt() else 0xff1a1a24.toInt()
    val accent = if (day) 0xff5b419a.toInt() else 0xffd0baff.toInt()
    val muted = if (day) 0xff605c72.toInt() else 0xffb7b5ca.toInt()
    val stroke = if (day) 0xffdedbe8.toInt() else 0xff383645.toInt()
    val halo = if (day) 0xffeeeafb.toInt() else 0xff201f37.toInt()
    val rose = if (day) 0xff963156.toInt() else 0xffffb3c5.toInt()

    fun apply(activity: Activity) {
        val flags =
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        activity.window.decorView.windowInsetsController?.setSystemBarsAppearance(
            if (day) flags else 0,
            flags,
        )
        activity.window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(base))
    }
}
