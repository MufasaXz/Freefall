package dev.mufasaxz.freefall

import android.app.Notification
import androidx.core.app.NotificationCompat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiveStatusTest {
    @Test
    fun onlyUnlockedLocalControlTasksAreEligible() {
        val task = TaskState("open a chat", emptyList())
        val peer = TaskState("open a chat", emptyList(), "Other phone")
        assertSame(task, LiveStatus.eligible(task, true, true, false))
        assertNull(LiveStatus.eligible(null, true, true, false))
        assertNull(LiveStatus.eligible(peer, true, true, false))
        assertNull(LiveStatus.eligible(task, false, true, false))
        assertNull(LiveStatus.eligible(task, true, false, false))
        assertNull(LiveStatus.eligible(task, true, true, true))
        task.phase = TaskState.Phase.STOPPED
        assertNull(LiveStatus.eligible(task, true, true, false))
    }

    @Test
    fun notificationRequestsPromotionWithNoTaskDetailsAndADistinctStopForEachTask() {
        val app = RuntimeEnvironment.getApplication()
        val first = LiveStatus.notification(app, "first")
        val next = LiveStatus.notification(app, "next")
        assertTrue(NotificationCompat.getOngoing(first))
        assertTrue(NotificationCompat.isRequestPromotedOngoing(first))
        assertEquals("Blu", NotificationCompat.getShortCriticalText(first))
        assertEquals(Notification.VISIBILITY_SECRET, first.visibility)
        assertTrue(NotificationCompat.getLocalOnly(first))
        assertEquals(
            "Blu is controlling this phone",
            first.extras.getCharSequence(Notification.EXTRA_TITLE),
        )
        assertTrue(first.timeoutAfter > 0)
        val action = first.actions.single()
        assertEquals("Stop", action.title)
        assertNotEquals(action.actionIntent, next.actions.single().actionIntent)
        val intent = shadowOf(action.actionIntent).savedIntent
        assertEquals(StopLiveTask::class.java.name, intent.component?.className)
        assertEquals("first", intent.action)
    }
}
