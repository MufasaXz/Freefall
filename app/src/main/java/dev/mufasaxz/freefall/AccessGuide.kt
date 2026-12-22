package dev.mufasaxz.freefall

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*

class AccessGuide : PanelActivity() {
    companion object {
        fun open(activity: Activity, floating: Boolean = false) {
            activity.startActivity(
                Intent(activity, AccessGuide::class.java).putExtra("float", floating)
            )
        }
    }

    private lateinit var demo: VideoView
    private lateinit var replay: TextView
    private var paused = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val floating = intent.getBooleanExtra("float", false)
        val name = if (floating) "Blu Control" else "Freefall screen assistance"
        val clip = if (floating) R.raw.guide_float else R.raw.guide_screen
        add(label(if (floating) "Float Blu" else "Screen assistance", 28, colors.fg, true))
        add(label("Android 14 demo  ·  Your phone may look different", 13, colors.muted), 6)
        val frame =
            FrameLayout(this).apply {
                background = rounded()
                clipToOutline = true
            }
        demo =
            VideoView(this).apply {
                contentDescription =
                    "Video showing $name under Downloaded apps, then the Use switch."
                setOnPreparedListener { player ->
                    player.setVolume(0f, 0f)
                    if (!paused && !isFinishing) start()
                }
                setOnCompletionListener { replay.text = "Replay guide" }
                setOnErrorListener { _, _, _ ->
                    replay.text = "Video unavailable. Follow the steps below."
                    true
                }
            }
        frame.addView(demo, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        add(frame, 16)
        frame.layoutParams.height =
            minOf(dp(335), (resources.displayMetrics.widthPixels - dp(42)) * 2 / 3)
        replay =
            add(
                label("Pause video", 14, colors.accent, true).apply {
                    minHeight = dp(48)
                    gravity = Gravity.CENTER
                    setOnClickListener {
                        if (demo.isPlaying) {
                            demo.pause()
                            text = "Play video"
                        } else {
                            if (demo.currentPosition >= demo.duration - 150) demo.seekTo(0)
                            demo.start()
                            text = "Pause video"
                        }
                    }
                },
                0,
            )
        demo.setVideoURI(Uri.parse("android.resource://$packageName/$clip"))
        val steps =
            listOf(
                "Find Downloaded apps or Installed apps.",
                "Choose $name.",
                "Tap Use $name. Review Android’s warning and allow only if you agree.",
            )
        for ((i, step) in steps.withIndex()) {
            val row = LinearLayout(this)
            row.addView(
                label((i + 1).toString(), 15, colors.accent, true).apply {
                    gravity = Gravity.CENTER
                    background = rounded()
                },
                dp(32),
                dp(32),
            )
            row.addView(label(step, 15).apply { setPadding(dp(12), dp(4), 0, 0) })
            add(row, if (i == 0) 0 else 10)
            reveal(row, i)
        }
        val detail =
            if (floating)
                "Blu can read private text and act in apps. Agent mode can share controls with your model. Screenshots are optional."
            else
                "Blu can read private screen text and tap or type for you. You can turn this off at any time."
        add(label(detail, 14, colors.muted), 18)
        add(
            button("Continue", true) {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onSuccess { finish() }
                    .onFailure {
                        Toast.makeText(
                                this,
                                "Open Accessibility in Android Settings.",
                                Toast.LENGTH_LONG,
                            )
                            .show()
                    }
            },
            20,
        )
    }

    override fun onPause() {
        paused = true
        if (demo.isPlaying) {
            demo.pause()
            replay.text = "Play video"
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        paused = false
    }

    override fun onDestroy() {
        demo.stopPlayback()
        super.onDestroy()
    }
}
