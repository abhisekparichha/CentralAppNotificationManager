package io.github.abhisekparichha.canm

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import io.github.abhisekparichha.canm.core.data.work.DigestScheduler
import io.github.abhisekparichha.canm.core.data.work.NoiseScoringWorker
import io.github.abhisekparichha.canm.core.data.work.RetentionWorker
import io.github.abhisekparichha.canm.core.platform.PermissionStatusProvider
import io.github.abhisekparichha.canm.work.UsageSyncWorker
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class CanmApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var permissionStatusProvider: PermissionStatusProvider

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        permissionStatusProvider.requestListenerRebind()
        schedulePeriodicWork()
        DigestScheduler.scheduleNext(this)
    }

    private fun schedulePeriodicWork() {
        val wm = WorkManager.getInstance(this)
        wm.enqueueUniquePeriodicWork(
            "canm_retention_cleanup",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RetentionWorker>(1, TimeUnit.DAYS).build()
        )
        wm.enqueueUniquePeriodicWork(
            "canm_noise_scoring",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NoiseScoringWorker>(1, TimeUnit.DAYS).build()
        )
        wm.enqueueUniquePeriodicWork(
            "canm_usage_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES).build()
        )
    }
}
