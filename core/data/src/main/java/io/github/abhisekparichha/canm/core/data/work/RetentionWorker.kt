package io.github.abhisekparichha.canm.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import java.time.Instant
import java.time.ZoneOffset

/**
 * Enforces retention limits with real deletion (PLAN.md §8b b):
 *  - Held notification text: 7 days
 *  - Notification events: 30 days
 *  - Usage sessions: 90 days
 *  - Daily totals: 365 days
 */
@HiltWorker
class RetentionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: CanmDatabase
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val now = System.currentTimeMillis()
        val heldTextDeleted = database.heldNotificationDao().purgeTextOlderThan(now - 7 * DAY_MILLIS)
        database.heldNotificationDao().deleteOlderThan(now - 30 * DAY_MILLIS)
        val eventsDeleted = database.notificationEventDao().deleteOlderThan(now - 30 * DAY_MILLIS)
        val sessionsDeleted = database.usageSessionDao().deleteOlderThan(now - 90 * DAY_MILLIS)
        val todayEpochDay = Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
        database.dailyStatDao().deleteOlderThan(todayEpochDay - 365)
        database.privacyLogDao().deleteOlderThan(now - 90 * DAY_MILLIS)

        database.privacyLogDao().insert(
            PrivacyLogEntity(
                timestampMillis = now,
                action = PrivacyAction.RETENTION_DELETE.name,
                appLabel = null,
                detail = PrivacyLogFormatter.retentionDeleteDetail(eventsDeleted, sessionsDeleted, heldTextDeleted)
            )
        )
        return Result.success()
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
