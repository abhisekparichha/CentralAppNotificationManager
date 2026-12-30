package io.github.abhisekparichha.canm.core.model

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * Pure time-window helper for the Daily Focus Pause scheduler (REQ-3).
 * Handles both same-day windows (e.g., 09:00–17:00) and overnight windows (e.g., 21:00–07:00).
 */
object QuietScheduleHelper {
    const val DEFAULT_FOCUS_SCHEDULE_ID = "daily_focus_pause"
    const val DEFAULT_FOCUS_SCHEDULE_NAME = "Daily Focus Pause"
    const val DEFAULT_START_MINUTES = 21 * 60 // 21:00
    const val DEFAULT_END_MINUTES = 7 * 60    // 07:00

    val ALL_DAYS: Set<Int> = (1..7).toSet() // ISO 1=Mon .. 7=Sun

    fun formatMinutes(minutesOfDay: Int): String {
        val clamped = minutesOfDay.coerceIn(0, 24 * 60 - 1)
        return String.format(Locale.ROOT, "%02d:%02d", clamped / 60, clamped % 60)
    }

    fun formatWindow(startMinutesOfDay: Int, endMinutesOfDay: Int): String =
        "${formatMinutes(startMinutesOfDay)}–${formatMinutes(endMinutesOfDay)}"

    fun isActiveAt(
        schedule: QuietSchedule,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (!schedule.enabled || schedule.daysOfWeek.isEmpty()) return false
        val start = schedule.startMinutesOfDay.coerceIn(0, 24 * 60 - 1)
        val end = schedule.endMinutesOfDay.coerceIn(0, 24 * 60 - 1)
        if (start == end) return false

        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val minuteOfDay = zdt.hour * 60 + zdt.minute
        val todayIso = zdt.dayOfWeek.value

        return if (start < end) {
            todayIso in schedule.daysOfWeek && minuteOfDay in start until end
        } else {
            val inEveningPart = minuteOfDay >= start && todayIso in schedule.daysOfWeek
            val yesterdayIso = zdt.minusDays(1).dayOfWeek.value
            val inMorningPart = minuteOfDay < end && yesterdayIso in schedule.daysOfWeek
            inEveningPart || inMorningPart
        }
    }

    /**
     * Returns the epoch millis when the currently active scheduled window ends,
     * or null if [schedule] is not active at [nowMillis].
     */
    fun currentWindowEndMillis(
        schedule: QuietSchedule,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!isActiveAt(schedule, nowMillis, zoneId)) return null
        val start = schedule.startMinutesOfDay.coerceIn(0, 24 * 60 - 1)
        val end = schedule.endMinutesOfDay.coerceIn(0, 24 * 60 - 1)
        val zdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val minuteOfDay = zdt.hour * 60 + zdt.minute

        val endDate = if (start < end || minuteOfDay < end) {
            zdt.toLocalDate()
        } else {
            zdt.toLocalDate().plusDays(1)
        }
        return endDate.atTime(end / 60, end % 60).atZone(zoneId).toInstant().toEpochMilli()
    }
}
