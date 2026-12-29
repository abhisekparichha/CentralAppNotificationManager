package io.github.abhisekparichha.canm.core.data.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.DigestSummaryFormatter
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import kotlinx.coroutines.flow.first

/**
 * Posts one quiet batched digest summary notification (e.g., "12 notifications held",
 * "Shopping & orders 7, Social & media 5") and reschedules the next run.
 * Posts nothing if no new notifications were held since the last digest.
 */
@HiltWorker
class DigestSummaryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: CanmDatabase,
    private val settingsRepository: SettingsRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val state = settingsRepository.globalState.first()
        if (!state.digestEnabled) {
            return Result.success()
        }

        val now = System.currentTimeMillis()
        val lastDigestAt = settingsRepository.getLastDigestAtMillis()
            .takeIf { it > 0L }
            ?: (now - 12 * 60 * 60 * 1000L)

        val newlyHeld = database.heldNotificationDao().getAfter(lastDigestAt).map { it.toDomain() }
        var shouldAdvanceCursor = newlyHeld.isEmpty()
        if (newlyHeld.isNotEmpty() && canPostNotifications()) {
            val apps = database.appDao().observeAll().first()
            val categories = database.categoryDao().observeAll().first()
                .map { it.toDomain() }
                .ifEmpty { DefaultCategories.all }

            val catByPkg = apps.associate { it.packageName to it.categoryId }
            val nameByCat = categories.associate { it.id to it.name }
            val summary = DigestSummaryFormatter.buildSummary(newlyHeld, catByPkg, nameByCat)

            if (summary != null) {
                ensureChannel()
                val posted = postSummaryNotification(summary.title, summary.body)
                if (posted) {
                    shouldAdvanceCursor = true
                    database.privacyLogDao().insert(
                        PrivacyLogEntity(
                            timestampMillis = now,
                            action = PrivacyAction.ALLOWED_NOTIFICATION.name,
                            appLabel = "Digest",
                            detail = PrivacyLogFormatter.digestDeliveredDetail(summary.totalHeld)
                        )
                    )
                }
            }
        }

        if (shouldAdvanceCursor) {
            settingsRepository.setLastDigestAtMillis(now)
        }
        DigestScheduler.scheduleNext(applicationContext, state.digestTimesMinutes, now)
        return Result.success()
    }

    private fun canPostNotifications(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()
        }

    private fun ensureChannel() {
        val nm = applicationContext.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Notification digests",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Quiet batched summaries of notifications held since your last digest."
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun postSummaryNotification(title: String, body: String): Boolean {
        val launchIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(DigestScheduler.EXTRA_OPEN_ROUTE, DigestScheduler.ROUTE_HELD)
            }

        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                applicationContext,
                NOTIFICATION_ID,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()

        return if (canPostNotifications()) {
            runCatching {
                NotificationManagerCompat.from(applicationContext).notify(NOTIFICATION_ID, notification)
            }.isSuccess
        } else {
            false
        }
    }

    private companion object {
        const val CHANNEL_ID = "canm_digest_summaries"
        const val NOTIFICATION_ID = 4100
    }
}
