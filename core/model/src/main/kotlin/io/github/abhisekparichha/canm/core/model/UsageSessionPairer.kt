package io.github.abhisekparichha.canm.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class RawUsageEventType {
    ACTIVITY_RESUMED,
    ACTIVITY_PAUSED,
    SCREEN_INTERACTIVE,
    SCREEN_NON_INTERACTIVE,
    KEYGUARD_HIDDEN
}

data class RawUsageEvent(
    val packageName: String,
    val type: RawUsageEventType,
    val timestampMillis: Long
)

data class PairedUsageSummary(
    val sessions: List<UsageSession>,
    val unlockCount: Int,
    val firstPickupMillis: Long?
)

enum class LimitAlertLevel {
    NONE,
    SOFT_80_PERCENT,
    FIRM_100_PERCENT
}

/**
 * Pure-JVM UsageStats event pairer (PLAN.md §4.4).
 * Handles duplicate resumes, orphan pauses, screen-off closure, and cross-midnight splits.
 */
object UsageSessionPairer {

    fun pair(
        events: List<RawUsageEvent>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): PairedUsageSummary {
        val sorted = events.sortedBy { it.timestampMillis }
        val activeStartByPkg = mutableMapOf<String, Long>()
        val sessions = mutableListOf<UsageSession>()
        var unlockCount = 0
        var firstPickupMillis: Long? = null

        for (event in sorted) {
            when (event.type) {
                RawUsageEventType.ACTIVITY_RESUMED -> {
                    if (event.packageName !in activeStartByPkg) {
                        activeStartByPkg[event.packageName] = event.timestampMillis
                    }
                }
                RawUsageEventType.ACTIVITY_PAUSED -> {
                    val start = activeStartByPkg.remove(event.packageName) ?: continue
                    if (event.timestampMillis > start) {
                        sessions += splitAcrossMidnight(event.packageName, start, event.timestampMillis, zoneId)
                    }
                }
                RawUsageEventType.SCREEN_NON_INTERACTIVE -> {
                    activeStartByPkg.forEach { (pkg, start) ->
                        if (event.timestampMillis > start) {
                            sessions += splitAcrossMidnight(pkg, start, event.timestampMillis, zoneId)
                        }
                    }
                    activeStartByPkg.clear()
                }
                RawUsageEventType.KEYGUARD_HIDDEN -> {
                    unlockCount++
                    if (firstPickupMillis == null) {
                        firstPickupMillis = event.timestampMillis
                    }
                }
                RawUsageEventType.SCREEN_INTERACTIVE -> Unit
            }
        }

        return PairedUsageSummary(
            sessions = sessions,
            unlockCount = unlockCount,
            firstPickupMillis = firstPickupMillis
        )
    }

    private fun splitAcrossMidnight(
        packageName: String,
        startMillis: Long,
        endMillis: Long,
        zoneId: ZoneId
    ): List<UsageSession> {
        val result = mutableListOf<UsageSession>()
        var cursor = startMillis
        while (cursor < endMillis) {
            val date: LocalDate = Instant.ofEpochMilli(cursor).atZone(zoneId).toLocalDate()
            val nextMidnight = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            val segmentEnd = minOf(endMillis, nextMidnight)
            if (segmentEnd > cursor) {
                result += UsageSession(
                    packageName = packageName,
                    startMillis = cursor,
                    endMillis = segmentEnd
                )
            }
            cursor = nextMidnight
        }
        return result
    }

    fun evaluateDailyLimit(usedMillis: Long, dailyLimitMin: Int?): LimitAlertLevel {
        if (dailyLimitMin == null || dailyLimitMin <= 0) return LimitAlertLevel.NONE
        val limitMillis = dailyLimitMin * 60_000L
        return when {
            usedMillis >= limitMillis -> LimitAlertLevel.FIRM_100_PERCENT
            usedMillis >= (limitMillis * 0.80).toLong() -> LimitAlertLevel.SOFT_80_PERCENT
            else -> LimitAlertLevel.NONE
        }
    }
}
