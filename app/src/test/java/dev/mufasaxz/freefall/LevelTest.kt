package dev.mufasaxz.freefall

import android.media.AudioManager
import android.provider.Settings
import dev.mufasaxz.freefall.DeviceControls.Adjust
import dev.mufasaxz.freefall.DeviceControls.Percent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class LevelTest {
    @Test
    fun spokenStepsAndTargets() {
        for (text in
            listOf(
                "increase volume",
                "turn the volume up",
                "a little louder",
                "raise my volume",
                "volume up",
            )) {
            assertEquals(text, Adjust("auto volume", 10), DeviceControls.parse(text))
        }
        for (text in
            listOf(
                "decrease volume",
                "turn down the volume",
                "reduce phone volume",
                "make it quieter",
            )) {
            assertEquals(text, Adjust("auto volume", -10), DeviceControls.parse(text))
        }
        assertEquals(
            Adjust("brightness", 20),
            DeviceControls.parse("increase brightness by 20 percent"),
        )
        assertEquals(Adjust("brightness", 10), DeviceControls.parse("brightness up"))
        assertEquals(Adjust("brightness", -10), DeviceControls.parse("lower brightness"))
        assertEquals(
            Adjust("brightness", -15),
            DeviceControls.parse("turn screen brightness down by fifteen percent"),
        )
        assertEquals(
            Percent("brightness", 80),
            DeviceControls.parse("increase brightness to eighty percent"),
        )
        assertEquals(Percent("brightness", 0), DeviceControls.parse("set brightness to zero"))
        assertEquals(
            Percent("volume", 50),
            DeviceControls.parse("set media volume to fifty percent"),
        )
        assertEquals(
            Percent("auto volume", 55),
            DeviceControls.parse("set volume to fifty five percent"),
        )
        assertEquals(Adjust("call volume", -5), DeviceControls.parse("lower the call volume by 5%"))
        assertEquals(Percent("call volume", 80), DeviceControls.parse("call volume 80%"))
        assertEquals(Percent("brightness", 100), DeviceControls.parse("set brightness to maximum"))
    }

    @Test
    fun ignoreAmbiguousInstructions() {
        for (text in
            listOf(
                "don't turn the volume down",
                "volume up by",
                "raise volume down",
                "increase volume by 0",
                "brightness -5",
                "lower brightness by 200%",
                "increase brightness to",
                "set the volume by twenty",
                "decrease volume by -10",
                "tell me my volume",
                "lower brightness and open Maps",
                "what does brightness mean",
                "text mum turn volume down",
            )) {
            assertNull(text, DeviceControls.parse(text))
        }
    }

    @Test
    fun respectStreamAndDisplayLimits() {
        assertEquals(5, Adjust("brightness", -10).target(8, 5, 255))
        assertEquals(255, Adjust("brightness", 10).target(252, 5, 255))
        assertEquals(3, Adjust("call volume", 1).target(2, 1, 5))
        assertEquals(1, Percent("call volume", 0).target(5, 1, 5))
        assertEquals(128, Percent("brightness", 50).target(30, 5, 255))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LevelDispatchTest {
    @Test
    fun applyBrightnessOnReturnOnlyForAnUncancelledRequest() {
        val sky = org.robolectric.RuntimeEnvironment.getApplication() as Sky
        sky.prefs
            .edit()
            .putBoolean("setup", true)
            .putBoolean("metBlu9", true)
            .putBoolean("handsFree", false)
            .apply()
        val host = Robolectric.buildActivity(Main::class.java).setup()
        val activity = shadowOf(host.get())
        val permission = android.Manifest.permission.WRITE_SETTINGS
        val ops = shadowOf(sky.getSystemService(android.app.AppOpsManager::class.java))
        val key = Settings.System.SCREEN_BRIGHTNESS
        try {
            Settings.System.putInt(sky.contentResolver, key, 150)
            for (cancel in listOf(true, false)) {
                ops.setMode(
                    android.app.AppOpsManager.OPSTR_WRITE_SETTINGS,
                    android.os.Process.myUid(),
                    sky.packageName,
                    android.app.AppOpsManager.MODE_IGNORED,
                )
                sky.engine.run("lower brightness by 20 percent")
                val intent = activity.nextStartedActivityForResult.intent
                assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, intent.action)
                assertEquals("package:${sky.packageName}", intent.dataString)
                if (cancel) sky.engine.cancel()
                shadowOf(sky).grantPermissions(permission)
                ops.setMode(
                    android.app.AppOpsManager.OPSTR_WRITE_SETTINGS,
                    android.os.Process.myUid(),
                    sky.packageName,
                    android.app.AppOpsManager.MODE_ALLOWED,
                )
                activity.receiveResult(intent, android.app.Activity.RESULT_CANCELED, null)
                assertEquals(
                    if (cancel) 150 else 100,
                    Settings.System.getInt(sky.contentResolver, key),
                )
            }
        } finally {
            host.pause().stop().destroy()
        }
    }

    @Test
    fun changeOnlyRequestedStreamAndUseActualBrightness() {
        val session = Robolectric.buildService(Session::class.java).create()
        val sky = session.get().sky
        val audio = sky.getSystemService(AudioManager::class.java)
        try {
            audio.setStreamVolume(AudioManager.STREAM_VOICE_CALL, 2, 0)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, 3, 0)
            audio.mode = AudioManager.MODE_IN_CALL
            sky.engine.run("Hey Blu, increase volume")
            assertTrue(audio.getStreamVolume(AudioManager.STREAM_VOICE_CALL) > 2)
            assertEquals(3, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
            sky.engine.run("turn down the media volume")
            assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC) < 3)
            audio.mode = AudioManager.MODE_NORMAL
            val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            sky.engine.run("volume up")
            assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC) > before)
            shadowOf(sky).grantPermissions(android.Manifest.permission.WRITE_SETTINGS)
            shadowOf(sky.getSystemService(android.app.AppOpsManager::class.java))
                .setMode(
                    android.app.AppOpsManager.OPSTR_WRITE_SETTINGS,
                    android.os.Process.myUid(),
                    sky.packageName,
                    android.app.AppOpsManager.MODE_ALLOWED,
                )
            assertTrue(Settings.System.canWrite(sky))
            val key = Settings.System.SCREEN_BRIGHTNESS
            Settings.System.putInt(sky.contentResolver, key, 150)
            sky.engine.run("please lower my brightness by 20 percent")
            assertEquals(100, Settings.System.getInt(sky.contentResolver, key))
            sky.engine.run("set brightness to 75%")
            assertEquals(191, Settings.System.getInt(sky.contentResolver, key))
        } finally {
            session.destroy()
        }
    }
}
