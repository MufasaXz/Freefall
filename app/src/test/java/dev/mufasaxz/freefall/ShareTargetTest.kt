package dev.mufasaxz.freefall

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareTargetTest {
    @Test
    fun exactShareTargetsCanBeFoundWithoutLauncherIcons() {
        val context = RuntimeEnvironment.getApplication()
        val pm = shadowOf(context.packageManager)
        fun install(pkg: String, label: String, exported: Boolean = true) {
            val component = ComponentName(pkg, "Receive")
            pm.addActivityIfNotPresent(component).apply {
                this.exported = exported
                applicationInfo.nonLocalizedLabel = label
            }
            pm.addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_SEND).apply {
                    addCategory(Intent.CATEGORY_DEFAULT)
                    addDataType("text/csv")
                },
            )
        }
        val request =
            requireNotNull(
                NamedDownload.parse("send Travel Budget.csv via Relay Desk to Dev Malik")
            )
        val other = Launcher("example.unrelated", "Relay Desk")
        install("example.private", "Relay Desk", false)
        install("example.other", "Relay Desk Plus")
        assertNull(request.resolve(context, listOf(other)))
        install("example.relay", "Relay Desk")
        val target = requireNotNull(request.resolve(context, listOf(other)))
        assertEquals("Travel Budget.csv", target.filename)
        assertEquals("Dev Malik", target.destination.to)
        assertEquals("example.relay", target.destination.app)
        install("example.duplicate", "Relay Desk")
        assertNull(request.resolve(context, emptyList()))
    }
}
