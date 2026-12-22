package dev.mufasaxz.freefall

import android.provider.AlarmClock
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Calendar
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlarmTest {
    private fun alarm(text: String) = DeviceControls.parse(Commands.request(text)) as AlarmRequest

    @Test
    fun phrasesAndAndroidExtras() {
        val intent = alarm("Set an alarm for 7:30 a.m. on weekdays called School").intent()
        assertEquals(AlarmClock.ACTION_SET_ALARM, intent.action)
        assertEquals(
            (Calendar.MONDAY..Calendar.FRIDAY).toList(),
            intent.getIntegerArrayListExtra(AlarmClock.EXTRA_DAYS),
        )
        assertEquals("School", intent.getStringExtra(AlarmClock.EXTRA_MESSAGE))
        assertEquals(7, intent.getIntExtra(AlarmClock.EXTRA_HOUR, 0))
        assertEquals(30, intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0))
        assertTrue(intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false))
        assertEquals(LocalTime.of(7, 30), alarm("wake me up at seven thirty tomorrow morning").time)
        assertEquals(LocalTime.of(7, 0), alarm("subah 7 baje alarm lagao").time)
        assertEquals(LocalTime.of(21, 5), alarm("set alram 9:05pm").time)
        assertEquals(LocalTime.of(7, 5), alarm("set alarm for seven oh five every morning").time)
        assertEquals(LocalTime.of(22, 30), alarm("set an alarm for 22:30").time)
        assertEquals(LocalTime.MIDNIGHT, alarm("wake me up at 12 AM").time)
        assertEquals(LocalTime.NOON, alarm("alarm at noon").time)
    }

    @Test
    fun noGuessingDatesOrPeriods() {
        val morning = LocalDateTime.of(2026, 12, 22, 6, 0)
        val next = alarm("set alarm for tomorrow 7 am")
        assertNotNull(next.problem(morning))
        assertNull(next.problem(morning.plusHours(2)))
        for (value in
            listOf(
                "7",
                "25:10",
                "11:60 pm",
                "7 am and 8 am",
                "7 pm next Tuesday",
                "12:30 am tomorrow afternoon",
            )) assertNotNull(value, alarm("set alarm for $value").problem())
        assertNull(DeviceControls.parse("don't set an alarm for 7 am"))
        assertEquals(DeviceControls.Timer(90), DeviceControls.parse("set a timer for 90 seconds"))
    }
}
