package dev.mufasaxz.freefall.control

import android.view.MotionEvent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HideTargetTest {
    @Test
    fun onlyAReleasedDragCanHideTheHandle() {
        val handle = PipButton(RuntimeEnvironment.getApplication())
        val finishes = mutableListOf<Boolean>()
        var taps = 0
        handle.endDrag = { finishes.add(it) }
        handle.setOnClickListener { taps++ }
        fun event(action: Int, y: Float) {
            val event = MotionEvent.obtain(0, 16, action, 48f, y, 0)
            handle.onTouchEvent(event)
            event.recycle()
        }
        event(MotionEvent.ACTION_DOWN, 10f)
        event(MotionEvent.ACTION_UP, 10f)
        for (end in listOf(MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP)) {
            event(MotionEvent.ACTION_DOWN, 10f)
            event(MotionEvent.ACTION_MOVE, 240f)
            event(end, 240f)
        }
        assertEquals(1, taps)
        assertEquals(listOf(false, true), finishes)
        assertTrue(HideTarget.inside(20, -30, 48))
        assertFalse(HideTarget.inside(43, 43, 48))
    }
}
