package dev.mufasaxz.freefall

import android.app.AlertDialog
import android.graphics.Rect
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/** Simulated store only. No network, installed store or actual account. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShopFlowTest {
    private fun node(label: String, y: Int = 0, click: (() -> Unit)? = null): Node {
        val n =
            Node.obtain().apply {
                packageName = Shop.FLIPKART.pkg
                text = label
                isVisibleToUser = true
                isEnabled = true
                isClickable = click != null
                setBoundsInScreen(Rect(4, y + 4, 400, y + 80))
            }
        shadowOf(n).setRefreshReturnValue(true)
        if (click != null)
            shadowOf(n).setOnPerformActionListener { action, _ ->
                if (action == Node.ACTION_CLICK) click()
                action == Node.ACTION_CLICK
            }
        return n
    }

    private fun flow(changePrice: Boolean, preview: Boolean = true) {
        val host = Robolectric.buildService(Screen::class.java).create()
        val screen = host.get()
        val sky = screen.application as Sky
        sky.screen = screen
        val clock = shadowOf(Looper.getMainLooper())
        fun page(vararg rows: Node) {
            val content = node("")
            for (row in rows) shadowOf(content).addChild(row)
            // The platform seals accessibility snapshots before delivering them to services.
            val seal = Node::class.java.getMethod("setSealed", Boolean::class.javaPrimitiveType)
            for (row in rows) seal.invoke(row, true)
            seal.invoke(content, true)
            shadowOf(screen).setRootInActiveWindow(content)
        }
        var opened = 0
        var added = 0
        var wrong = 0
        fun details(price: String) {
            page(
                node("Cotton shirt $price", 100),
                node("Buy now", 200) { wrong++ },
                node("Add to bag", 300) {
                    added++
                    page(node("Added to bag", 100))
                },
            )
        }
        try {
            page(
                node("Linen shirt ₹1,299", 100) { wrong++ },
                node("Sponsored shirt ₹1", 200) { wrong++ },
                node("Cotton shirt ₹750", 300) {
                    opened++
                    sky.prefs.edit().putBoolean("review", preview).commit()
                    details("₹750")
                },
            )
            sky.engine.run("Show me the lowest price")
            clock.idleFor(Duration.ofSeconds(2))
            assertEquals(sky.status, "₹750", screen.visiblePrices()?.items?.firstOrNull()?.display)
            assertEquals(0, opened)
            sky.engine.run(
                if (changePrice) "Add the cheapest one to my cart"
                else "Add the 750 rupee one to my bag"
            )
            clock.idleFor(Duration.ofSeconds(3))
            assertEquals(sky.status, 1, opened)
            if (!preview) {
                clock.idleFor(Duration.ofSeconds(7))
                assertFalse(screen.reviewing)
                assertEquals(sky.status, 1, added)
                return
            }
            assertTrue(sky.status, screen.reviewing)
            assertEquals(0, added)
            if (changePrice) details("₹899")
            ShadowAlertDialog.getLatestAlertDialog()
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .performClick()
            clock.idleFor(Duration.ofSeconds(10))
            assertEquals(sky.status, if (changePrice) 0 else 1, added)
            assertEquals(0, wrong)
            assertTrue(sky.status, sky.status.contains(if (changePrice) "changed" else "Added"))
        } finally {
            host.destroy()
        }
    }

    @Test fun confirmedPriceGoesToTheBagOnce() = flow(false)

    @Test fun withPreviewsOffItGoesStraightToTheBag() = flow(false, preview = false)

    @Test fun changedPriceAfterReviewStopsBeforeTheBag() = flow(true)
}
