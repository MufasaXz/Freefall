package dev.mufasaxz.freefall

import android.app.Activity
import android.content.Intent

/**
 * Android's assistant gesture only invokes an already consented voice session. External intents
 * never supply commands, targets, or screen context.
 */
class Assist : Activity() {
    override fun onResume() {
        super.onResume()
        val sky = application as Sky
        if (intent.action == Intent.ACTION_ASSIST && sky.unlocked) {
            val session = sky.session
            if (session?.ready == true && sky.prefs.getBoolean("handsFree", false)) {
                session.invokeVoice()
            } else {
                sky.bringUp(if (sky.prefs.getBoolean("handsFree", false)) "home" else "access")
            }
        }
        finish()
    }
}

/** A user-added Quick Settings tile can recover voice after Android stops the process. */
class VoiceTile : android.service.quicksettings.TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            icon =
                android.graphics.drawable.Icon.createWithResource(
                    this@VoiceTile,
                    R.drawable.blu_tile,
                )
            label = "Freefall"
            contentDescription = "Talk to Blu"
            state =
                if ((application as Sky).session?.ready == true)
                    android.service.quicksettings.Tile.STATE_ACTIVE
                else android.service.quicksettings.Tile.STATE_INACTIVE
            updateTile()
        }
    }

    // The PendingIntent overload was introduced in API 34.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        unlockAndRun {
            val open =
                Intent(this, TileInvocation::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (android.os.Build.VERSION.SDK_INT >= 34)
                startActivityAndCollapse(
                    android.app.PendingIntent.getActivity(
                        this,
                        0,
                        open,
                        android.app.PendingIntent.FLAG_IMMUTABLE,
                    )
                )
            else startActivityAndCollapse(open)
        }
    }
}

class TileInvocation : Activity() {
    override fun onResume() {
        super.onResume()
        val sky = application as Sky
        if (sky.unlocked) {
            if (
                sky.prefs.getBoolean("handsFree", false) &&
                    checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                startForegroundService(Intent(this, Session::class.java).setAction("invoke"))
                if (sky.screen == null) sky.bringUp()
            } else sky.bringUp("access")
        }
        finish()
    }
}
