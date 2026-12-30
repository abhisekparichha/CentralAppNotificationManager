package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class QuietScheduleHelperTest {

    private val zone = ZoneId.of("Asia/Kolkata")

    @Test
    fun `isActiveAt handles same-day and overnight windows`() {
        val overnight = QuietSchedule(
            id = QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_ID,
            name = QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_NAME,
            daysOfWeek = QuietScheduleHelper.ALL_DAYS,
            startMinutesOfDay = 21 * 60,
            endMinutesOfDay = 7 * 60,
            enabled = true
        )
        val at2230 = LocalDateTime.of(2026, 12, 30, 22, 30).atZone(zone).toInstant().toEpochMilli()
        val at0615 = LocalDateTime.of(2026, 12, 31, 6, 15).atZone(zone).toInstant().toEpochMilli()
        val at1400 = LocalDateTime.of(2026, 12, 30, 14, 0).atZone(zone).toInstant().toEpochMilli()

        assertTrue(QuietScheduleHelper.isActiveAt(overnight, at2230, zone))
        assertTrue(QuietScheduleHelper.isActiveAt(overnight, at0615, zone))
        assertFalse(QuietScheduleHelper.isActiveAt(overnight, at1400, zone))

        val sameDay = overnight.copy(startMinutesOfDay = 9 * 60, endMinutesOfDay = 17 * 60)
        assertTrue(QuietScheduleHelper.isActiveAt(sameDay, at1400, zone))
        assertFalse(QuietScheduleHelper.isActiveAt(sameDay, at2230, zone))
    }

    @Test
    fun `currentWindowEndMillis returns end of active window or null outside`() {
        val overnight = QuietSchedule(
            id = QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_ID,
            name = QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_NAME,
            daysOfWeek = QuietScheduleHelper.ALL_DAYS,
            startMinutesOfDay = 21 * 60,
            endMinutesOfDay = 7 * 60,
            enabled = true
        )
        val at2230 = LocalDateTime.of(2026, 12, 30, 22, 30).atZone(zone).toInstant().toEpochMilli()
        val expectedEnd = LocalDateTime.of(2026, 12, 31, 7, 0).atZone(zone).toInstant().toEpochMilli()
        val at1400 = LocalDateTime.of(2026, 12, 30, 14, 0).atZone(zone).toInstant().toEpochMilli()

        val activeEnd = QuietScheduleHelper.currentWindowEndMillis(overnight, at2230, zone)
        assertNotNull(activeEnd)
        assertEquals(expectedEnd, activeEnd)
        assertNull(QuietScheduleHelper.currentWindowEndMillis(overnight, at1400, zone))
    }

    @Test
    fun `formatWindow formats HHmm range`() {
        assertEquals("21:00–07:00", QuietScheduleHelper.formatWindow(21 * 60, 7 * 60))
        assertEquals("09:00–17:00", QuietScheduleHelper.formatWindow(9 * 60, 17 * 60))
    }
}
