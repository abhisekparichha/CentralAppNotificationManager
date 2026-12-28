package io.github.abhisekparichha.canm.core.model

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

data class DigestSummary(
    val totalHeld: Int,
    val title: String,
    val body: String
)

/**
 * Pure-JVM helpers for batched digest summaries and next-delivery scheduling (PLAN.md §4.2, §4.6 d).
 */
object DigestSummaryFormatter {

    val DEFAULT_DIGEST_TIMES_MINUTES: List<Int> = listOf(13 * 60, 20 * 60)

    /**
     * Builds a concise, honest summary line such as:
     * Title: "12 held"
     * Body:  "Shopping & orders 7, Social & media 5"
     * Returns null when there is nothing new to summarize (zero unrequested notifications).
     */
    fun buildSummary(
        heldItems: List<HeldNotification>,
        categoryIdByPackage: Map<String, String>,
        categoryNameById: Map<String, String>,
        maxCategoriesInBody: Int = 4
    ): DigestSummary? {
        if (heldItems.isEmpty()) return null

        val countsByCategory = heldItems
            .groupingBy { item ->
                val catId = categoryIdByPackage[item.packageName] ?: DefaultCategories.OTHER
                categoryNameById[catId] ?: catId
            }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })

        val shown = countsByCategory.take(maxCategoriesInBody)
        val remaining = countsByCategory.drop(maxCategoriesInBody).sumOf { it.value }

        val parts = shown.map { (name, count) -> "$name $count" }.toMutableList()
        if (remaining > 0) {
            parts += "Other $remaining"
        }

        val total = heldItems.size
        val noun = if (total == 1) "notification" else "notifications"
        return DigestSummary(
            totalHeld = total,
            title = "$total $noun held",
            body = parts.joinToString(", ")
        )
    }

    /**
     * Computes milliseconds from [nowMillis] until the next scheduled digest time-of-day
     * (e.g., 13:00 or 20:00 in [zoneId]). Strictly > 0 ms.
     */
    fun nextDelayMillis(
        nowMillis: Long,
        timesMinutesOfDay: List<Int> = DEFAULT_DIGEST_TIMES_MINUTES,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val validTimes = timesMinutesOfDay
            .filter { it in 0 until 24 * 60 }
            .distinct()
            .sorted()
            .ifEmpty { DEFAULT_DIGEST_TIMES_MINUTES }

        val now: ZonedDateTime = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val candidates = mutableListOf<ZonedDateTime>()

        for (minutes in validTimes) {
            val time = LocalTime.of(minutes / 60, minutes % 60)
            val todayCandidate = now.with(time).truncatedTo(ChronoUnit.MINUTES)
            if (todayCandidate.isAfter(now)) {
                candidates += todayCandidate
            } else {
                candidates += todayCandidate.plusDays(1)
            }
        }

        val next = candidates.minByOrNull { it.toInstant().toEpochMilli() }
            ?: now.plusHours(12)
        return (next.toInstant().toEpochMilli() - nowMillis).coerceAtLeast(60_000L)
    }

    fun formatTimesLabel(timesMinutesOfDay: List<Int>): String =
        timesMinutesOfDay
            .filter { it in 0 until 24 * 60 }
            .distinct()
            .sorted()
            .joinToString(" & ") { minutes ->
                "%02d:%02d".format(minutes / 60, minutes % 60)
            }
}
