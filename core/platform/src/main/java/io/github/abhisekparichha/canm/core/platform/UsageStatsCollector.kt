package io.github.abhisekparichha.canm.core.platform

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abhisekparichha.canm.core.model.PairedUsageSummary
import io.github.abhisekparichha.canm.core.model.RawUsageEvent
import io.github.abhisekparichha.canm.core.model.RawUsageEventType
import io.github.abhisekparichha.canm.core.model.UsageSessionPairer
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pulls raw foreground/background/unlock events from UsageStatsManager and delegates
 * pairing & cross-midnight splitting to pure-JVM UsageSessionPairer (PLAN.md §4.4).
 */
@Singleton
class UsageStatsCollector @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionStatusProvider: PermissionStatusProvider
) {
    fun collect(startMillis: Long, endMillis: Long): PairedUsageSummary? {
        if (!permissionStatusProvider.isUsageAccessGranted()) return null
        if (endMillis <= startMillis) return null

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null

        val rawEvents = mutableListOf<RawUsageEvent>()
        val usageEvents = runCatching { usm.queryEvents(startMillis, endMillis) }.getOrNull()
            ?: return null
        val event = UsageEvents.Event()

        while (usageEvents.hasNextEvent() && rawEvents.size < MAX_RAW_EVENTS) {
            usageEvents.getNextEvent(event)
            val mappedType = mapEventType(event.eventType) ?: continue
            val pkg = event.packageName ?: continue
            rawEvents += RawUsageEvent(
                packageName = pkg,
                type = mappedType,
                timestampMillis = event.timeStamp
            )
        }

        return UsageSessionPairer.pair(rawEvents, ZoneId.systemDefault())
    }

    private companion object {
        const val MAX_RAW_EVENTS = 50_000
    }

    private fun mapEventType(eventType: Int): RawUsageEventType? {
        val resumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }
        val paused = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_PAUSED
        } else {
            @Suppress("DEPRECATION")
            UsageEvents.Event.MOVE_TO_BACKGROUND
        }
        return when (eventType) {
            resumed -> RawUsageEventType.ACTIVITY_RESUMED
            paused -> RawUsageEventType.ACTIVITY_PAUSED
            UsageEvents.Event.SCREEN_INTERACTIVE -> RawUsageEventType.SCREEN_INTERACTIVE
            UsageEvents.Event.SCREEN_NON_INTERACTIVE -> RawUsageEventType.SCREEN_NON_INTERACTIVE
            UsageEvents.Event.KEYGUARD_HIDDEN -> RawUsageEventType.KEYGUARD_HIDDEN
            else -> null
        }
    }
}
