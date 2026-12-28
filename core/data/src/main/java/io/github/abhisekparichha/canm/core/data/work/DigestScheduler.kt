package io.github.abhisekparichha.canm.core.data.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import io.github.abhisekparichha.canm.core.model.DigestSummaryFormatter
import java.util.concurrent.TimeUnit

/**
 * Schedules the next exact-ish WorkManager digest summary delivery (default 13:00 & 20:00).
 * Keeps zero unnecessary wakeups and cancels cleanly when disabled.
 */
object DigestScheduler {
    const val UNIQUE_WORK_NAME = "canm_digest_summary"
    const val EXTRA_OPEN_ROUTE = "open_route"
    const val ROUTE_HELD = "held"

    fun scheduleNext(
        context: Context,
        timesMinutesOfDay: List<Int> = DigestSummaryFormatter.DEFAULT_DIGEST_TIMES_MINUTES,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val delayMillis = DigestSummaryFormatter.nextDelayMillis(nowMillis, timesMinutesOfDay)
        val request = OneTimeWorkRequestBuilder<DigestSummaryWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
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
