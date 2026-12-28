package io.github.abhisekparichha.canm.core.model

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Formats plain-language, deliberately unstyled Privacy Log lines (UX.md J10 / PLAN.md §6b d).
 */
object PrivacyLogFormatter {
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun formatLine(entry: PrivacyLogEntry, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val time = Instant.ofEpochMilli(entry.timestampMillis).atZone(zoneId).format(timeFormatter)
        return "$time · ${entry.detail}"
    }

    fun blockedNotificationDetail(appLabel: String, storedText: Boolean): String {
        val stored = if (storedText) "app name, time, text (opt-in)" else "app name, time"
        return "Muted a $appLabel notification · Kept: $stored"
    }

    fun heldForDigestDetail(appLabel: String, storedText: Boolean): String {
        val stored = if (storedText) "app name, time, text (opt-in)" else "app name, time"
        return "Held a $appLabel notification for digest · Kept: $stored"
    }

    fun retentionDeleteDetail(eventsDeleted: Int, sessionsDeleted: Int, heldTextDeleted: Int): String {
        return "Auto cleanup · Removed $eventsDeleted alert logs, $sessionsDeleted usage sessions, $heldTextDeleted saved texts"
    }

    fun networkAuditDetail(): String {
        return "Tried to reach the internet — never. There is no internet permission to use."
    }

    fun digestDeliveredDetail(totalHeld: Int): String {
        val noun = if (totalHeld == 1) "notification" else "notifications"
        return "Delivered digest summary · $totalHeld held $noun"
    }

    fun noiseCalculationDetail(appsScored: Int, noisyCount: Int): String {
        return "Nightly noise check · Scored $appsScored apps, $noisyCount noisy"
    }
}
