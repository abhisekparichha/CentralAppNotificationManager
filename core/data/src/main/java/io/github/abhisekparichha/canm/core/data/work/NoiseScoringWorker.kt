package io.github.abhisekparichha.canm.core.data.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.github.abhisekparichha.canm.core.data.db.AppNoiseStatsEntity
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.ChannelNoiseStatsEntity
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.model.NoiseEngine
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

/**
 * Nightly WorkManager job recalculating rolling 7-day app & channel noise stats
 * with hysteresis and 4-layer protected-app exclusions (PLAN.md §4.6).
 * Logs every run in the plain Privacy Log for transparency (UX.md J10).
 */
@HiltWorker
class NoiseScoringWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val database: CanmDatabase,
    private val settingsRepository: SettingsRepository,
    private val noiseEngine: NoiseEngine
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val now = System.currentTimeMillis()
        val windowStart = now - 7 * NoiseEngine.DAY_MILLIS
        val zone = ZoneId.systemDefault()

        val apps = database.appDao().getAll().map { it.toDomain() }
        if (apps.isEmpty()) return Result.success()

        val events = database.notificationEventDao().getSince(windowStart).map { it.toDomain() }
        val prevStats = database.noiseStatsDao().getAllAppStats()
            .associate { it.packageName to it.toDomain() }

        val observedDaysByPkg = events
            .groupBy { it.packageName }
            .mapValues { (_, pkgEvents) ->
                pkgEvents.map {
                    Instant.ofEpochMilli(it.postedAtMillis).atZone(zone).toLocalDate()
                }.distinct().size
            }

        val roleProtected = apps
            .filter { it.protection == io.github.abhisekparichha.canm.core.model.ProtectionMode.PROTECTED }
            .map { it.packageName }
            .toSet()

        val global = settingsRepository.globalState.first()
        val appStats = noiseEngine.calculateAppStats(
            apps = apps,
            allEvents = events,
            roleProtectedPackages = roleProtected,
            previousStats = prevStats,
            observedDaysByPackage = observedDaysByPkg,
            windowEndMillis = now,
            windowDays = 7,
            selfPackageName = global.selfPackageName
        )

        database.noiseStatsDao().upsertAppStats(appStats.map(AppNoiseStatsEntity::fromDomain))

        val channelStats = apps.flatMap { app ->
            noiseEngine.calculateChannelStats(app.packageName, events, windowDays = 7)
                .map { ch ->
                    ChannelNoiseStatsEntity(
                        packageName = ch.packageName,
                        channelId = ch.channelId,
                        perDay = ch.perDay,
                        openRate = ch.openRate,
                        promoShare = ch.promoShare,
                        score = ch.score,
                        recommendMute = ch.recommendMute
                    )
                }
        }
        if (channelStats.isNotEmpty()) {
            database.noiseStatsDao().upsertChannelStats(channelStats)
        }

        val noisyCount = appStats.count { it.isNoisy }
        database.privacyLogDao().insert(
            PrivacyLogEntity(
                timestampMillis = now,
                action = PrivacyAction.NOISE_CALCULATION.name,
                appLabel = null,
                detail = PrivacyLogFormatter.noiseCalculationDetail(appStats.size, noisyCount)
            )
        )
        return Result.success()
    }
}
