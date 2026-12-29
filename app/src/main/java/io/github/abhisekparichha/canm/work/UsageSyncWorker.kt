package io.github.abhisekparichha.canm.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.room.withTransaction
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.UsageSessionEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.platform.UsageStatsCollector
import java.time.Instant
import java.time.ZoneId

/**
 * Periodic 15-minute WorkManager job syncing UsageStatsManager events into Room
 * cleanly without duplicating sessions (PLAN.md §4.4).
 * Silently no-ops if Usage access has not been granted.
 */
@HiltWorker
class UsageSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: CanmDatabase,
    private val settingsRepository: SettingsRepository,
    private val usageStatsCollector: UsageStatsCollector
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val startOfToday = Instant.ofEpochMilli(now)
            .atZone(zone)
            .toLocalDate()
            .atStartOfDay(zone)
            .toInstant()
            .toEpochMilli()

        val lastSync = settingsRepository.getLastUsageSyncAtMillis()
        val earliestAllowed = now - MAX_LOOKBACK_MILLIS
        val windowStart = if (lastSync > 0L) {
            maxOf(earliestAllowed, minOf(startOfToday, lastSync - OVERLAP_MILLIS))
        } else {
            now - INITIAL_LOOKBACK_MILLIS
        }

        val summary = usageStatsCollector.collect(windowStart, now) ?: return Result.success()
        database.withTransaction {
            database.usageSessionDao().deleteStartingFrom(windowStart)
            if (summary.sessions.isNotEmpty()) {
                database.usageSessionDao().insertAll(
                    summary.sessions.map { s ->
                        UsageSessionEntity(
                            packageName = s.packageName,
                            startMillis = s.startMillis,
                            endMillis = s.endMillis
                        )
                    }
                )
            }
        }
        settingsRepository.setLastUsageSyncAtMillis(now)
        return Result.success()
    }

    private companion object {
        const val OVERLAP_MILLIS = 5 * 60 * 1000L
        const val INITIAL_LOOKBACK_MILLIS = 24 * 60 * 60 * 1000L
        const val MAX_LOOKBACK_MILLIS = 7 * 24 * 60 * 60 * 1000L
    }
}
