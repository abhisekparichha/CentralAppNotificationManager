package io.github.abhisekparichha.canm.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.model.MasterMode
import java.util.concurrent.TimeUnit

/**
 * Automatically lifts Focus Pause (BLOCK_ALL -> ALLOW) after a user-selected duration
 * (30m, 1h, or Until morning) so users never forget to re-enable notifications.
 */
@HiltWorker
class FocusPauseResumeWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val settingsRepository: SettingsRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        settingsRepository.setMasterMode(MasterMode.ALLOW)
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "canm_focus_pause_resume"

        fun schedule(context: Context, delayMillis: Long) {
            val safeDelay = delayMillis.coerceAtLeast(60_000L)
            val request = OneTimeWorkRequestBuilder<FocusPauseResumeWorker>()
                .setInitialDelay(safeDelay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
