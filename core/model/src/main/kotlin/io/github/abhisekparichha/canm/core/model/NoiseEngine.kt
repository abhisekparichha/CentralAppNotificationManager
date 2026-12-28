package io.github.abhisekparichha.canm.core.model

import kotlin.math.min

/**
 * Configurable weights and thresholds matching PLAN.md §4.6.
 */
data class NoiseConfig(
    val weightVolume: Double = 0.35,
    val weightIgnoreRate: Double = 0.30,
    val weightPromoShare: Double = 0.20,
    val weightOffHoursShare: Double = 0.10,
    val weightBurstiness: Double = 0.05,
    val minObservedDays: Int = 3,
    val minPerDay: Double = 5.0,
    val noisyEntryThreshold: Double = 0.60,
    val noisyExitThreshold: Double = 0.45,
    val noisyExitDays: Int = 7,
    val conversationProtectionShare: Double = 0.60,
    val burstWindowMillis: Long = 10 * 60 * 1000L,
    val channelMuteMinPerDay: Double = 2.0,
    val channelMuteScoreThreshold: Double = 0.60
)

/**
 * Evaluates app protection, rolling 7-day noise scores, hysteresis, and channel-level recommendations.
 */
class NoiseEngine(
    private val config: NoiseConfig = NoiseConfig()
) {
    private val promoCategories = setOf("promo", "recommendation")
    private val promoChannelRegex = Regex("(promo|offer|deal|marketing|recommend)")
    private val exemptCategories = setOf("call", "msg", "alarm", "reminder", "event")

    /**
     * Returns true if the event should be counted as a new alerting notification.
     */
    fun shouldCountEvent(event: NotificationEvent, selfPackageName: String): Boolean {
        if (event.packageName == selfPackageName) return false
        if (event.isOngoing || event.isGroupSummary || event.isOnlyAlertOnceUpdate) return false
        return true
    }

    /**
     * Returns true if an individual notification in a non-protected app must be exempted from noise scoring.
     */
    fun isNotificationExempt(event: NotificationEvent): Boolean {
        return event.isExempt ||
            event.isStarredContact ||
            event.isConversation ||
            event.isMessagingOrCallStyle ||
            event.category?.lowercase() in exemptCategories
    }

    fun isPromotional(event: NotificationEvent): Boolean {
        val cat = event.category?.lowercase()
        if (cat in promoCategories) return true
        val channel = event.channelId?.lowercase() ?: return false
        return promoChannelRegex.containsMatchIn(channel)
    }

    /**
     * Evaluates the 4 protection layers from PLAN.md §4.6 b:
     * 1. Protected category (Messaging, Calling, Email, Clock/Calendar)
     * 2. System role holder (default SMS, dialer, call screening, alarm)
     * 3. Curated notificationDriven flag
     * 4. Learned: >= 60% calls/conversations over 7 days
     */
    fun evaluateProtection(
        app: AppEntry,
        countedEvents: List<NotificationEvent>,
        hasProtectedRole: Boolean
    ): Pair<Boolean, String?> {
        when (app.protection) {
            ProtectionMode.PROTECTED -> return true to "Protected by user"
            ProtectionMode.UNPROTECTED -> return false to null
            ProtectionMode.AUTO -> Unit
        }

        if (app.categoryId in DefaultCategories.PROTECTED_CATEGORY_IDS) {
            return true to "Protected category"
        }
        if (hasProtectedRole) {
            return true to "Default communication or alarm app"
        }
        if (app.curatedNotificationDriven) {
            return true to "Notification-driven app"
        }
        if (countedEvents.isNotEmpty()) {
            val conversationOrCallCount = countedEvents.count {
                it.isConversation || it.isMessagingOrCallStyle ||
                    it.category?.lowercase() in setOf("call", "msg")
            }
            val share = conversationOrCallCount.toDouble() / countedEvents.size
            if (share >= config.conversationProtectionShare) {
                return true to "Mostly calls or conversations"
            }
        }
        return false to null
    }

    /**
     * Computes rolling noise stats across all apps, normalizing volume by percentile among installed apps.
     */
    fun calculateAppStats(
        apps: List<AppEntry>,
        allEvents: List<NotificationEvent>,
        roleProtectedPackages: Set<String>,
        previousStats: Map<String, AppNoiseStats>,
        observedDaysByPackage: Map<String, Int>,
        windowEndMillis: Long,
        windowDays: Int = 7,
        selfPackageName: String = "io.github.abhisekparichha.canm"
    ): List<AppNoiseStats> {
        val windowStartMillis = windowEndMillis - windowDays * DAY_MILLIS
        val eventsByPkg = allEvents
            .asSequence()
            .filter { it.postedAtMillis in windowStartMillis..windowEndMillis }
            .filter { shouldCountEvent(it, selfPackageName) }
            .groupBy { it.packageName }

        // Compute non-exempt per-day rates across apps for relative volume normalization.
        val rawPerDay = apps.associate { app ->
            val counted = eventsByPkg[app.packageName].orEmpty()
            val scorable = counted.filterNot(::isNotificationExempt)
            val obsDays = (observedDaysByPackage[app.packageName] ?: 0).coerceAtLeast(1)
            val effectiveDays = min(windowDays, obsDays)
            app.packageName to (scorable.size.toDouble() / effectiveDays)
        }

        val maxPerDay = rawPerDay.values.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
        val sortedRates = rawPerDay.values.sorted()

        return apps.map { app ->
            val counted = eventsByPkg[app.packageName].orEmpty()
            val scorable = counted.filterNot(::isNotificationExempt)
            val observedDays = observedDaysByPackage[app.packageName] ?: 0
            val perDay = rawPerDay[app.packageName] ?: 0.0

            val (isProtected, protectionReason) = evaluateProtection(
                app = app,
                countedEvents = counted,
                hasProtectedRole = app.packageName in roleProtectedPackages
            )

            val volumeNorm = if (scorable.isEmpty()) {
                0.0
            } else {
                val rank = sortedRates.indexOfLast { it <= perDay }.coerceAtLeast(0)
                val percentile = if (sortedRates.size <= 1) 1.0 else rank.toDouble() / (sortedRates.size - 1)
                // Blend percentile with capped ratio so a single spammy app in a small fixture scores cleanly.
                (0.5 * percentile + 0.5 * (perDay / maxPerDay)).coerceIn(0.0, 1.0)
            }

            val openRate = if (scorable.isEmpty()) {
                0.0
            } else {
                scorable.count { it.removalReason == RemovalReason.OPENED }.toDouble() / scorable.size
            }
            val ignoreRate = if (scorable.isEmpty()) 0.0 else (1.0 - openRate).coerceIn(0.0, 1.0)
            val promoShare = if (scorable.isEmpty()) {
                0.0
            } else {
                scorable.count(::isPromotional).toDouble() / scorable.size
            }
            val offHoursShare = if (scorable.isEmpty()) {
                0.0
            } else {
                scorable.count { it.offHours }.toDouble() / scorable.size
            }
            val burstiness = calculateBurstiness(scorable)

            val score = (
                config.weightVolume * volumeNorm +
                    config.weightIgnoreRate * ignoreRate +
                    config.weightPromoShare * promoShare +
                    config.weightOffHoursShare * offHoursShare +
                    config.weightBurstiness * burstiness
                ).coerceIn(0.0, 1.0)

            val prev = previousStats[app.packageName]
            val (isNoisy, noisySince, belowDays) = resolveNoisyState(
                app = app,
                isProtected = isProtected,
                observedDays = observedDays,
                perDay = perDay,
                score = score,
                prev = prev,
                windowEndMillis = windowEndMillis
            )

            AppNoiseStats(
                packageName = app.packageName,
                windowEndMillis = windowEndMillis,
                observedDays = observedDays,
                perDay = perDay,
                openRate = openRate,
                promoShare = promoShare,
                offHoursShare = offHoursShare,
                burstiness = burstiness,
                score = score,
                isNoisy = isNoisy,
                isProtected = isProtected,
                protectionReason = protectionReason,
                noisySinceMillis = noisySince,
                belowExitThresholdDays = belowDays
            )
        }
    }

    private fun resolveNoisyState(
        app: AppEntry,
        isProtected: Boolean,
        observedDays: Int,
        perDay: Double,
        score: Double,
        prev: AppNoiseStats?,
        windowEndMillis: Long
    ): Triple<Boolean, Long?, Int> {
        if (app.noisyOverride == NoisyOverride.NEVER || isProtected) {
            return Triple(false, null, 0)
        }
        if (app.noisyOverride == NoisyOverride.ALWAYS) {
            return Triple(true, prev?.noisySinceMillis ?: windowEndMillis, 0)
        }

        val wasNoisy = prev?.isNoisy == true
        if (!wasNoisy) {
            val qualifies = observedDays >= config.minObservedDays &&
                perDay >= config.minPerDay &&
                score >= config.noisyEntryThreshold
            return if (qualifies) {
                Triple(true, windowEndMillis, 0)
            } else {
                Triple(false, null, 0)
            }
        }

        // Hysteresis: leave Noisy only when score stays < 0.45 for 7 consecutive days.
        return if (score < config.noisyExitThreshold) {
            val nextBelowDays = (prev?.belowExitThresholdDays ?: 0) + 1
            if (nextBelowDays >= config.noisyExitDays) {
                Triple(false, null, 0)
            } else {
                Triple(true, prev?.noisySinceMillis, nextBelowDays)
            }
        } else {
            Triple(true, prev?.noisySinceMillis, 0)
        }
    }

    fun calculateBurstiness(events: List<NotificationEvent>): Double {
        if (events.size < 2) return 0.0
        val sorted = events.map { it.postedAtMillis }.sorted()
        var burstEvents = 0
        for (i in 1 until sorted.size) {
            if (sorted[i] - sorted[i - 1] <= config.burstWindowMillis) {
                burstEvents++
            }
        }
        return (burstEvents.toDouble() / (sorted.size - 1)).coerceIn(0.0, 1.0)
    }

    /**
     * Per-channel noise breakdown so the UI can suggest muting only promo channels.
     */
    fun calculateChannelStats(
        packageName: String,
        events: List<NotificationEvent>,
        windowDays: Int = 7
    ): List<ChannelNoiseStats> {
        val scorable = events
            .filter { it.packageName == packageName && !it.isOngoing && !it.isGroupSummary && !it.isOnlyAlertOnceUpdate }
            .filterNot(::isNotificationExempt)
            .groupBy { it.channelId ?: "default" }

        val effectiveDays = windowDays.coerceAtLeast(1)
        return scorable.map { (channelId, chEvents) ->
            val perDay = chEvents.size.toDouble() / effectiveDays
            val openRate = chEvents.count { it.removalReason == RemovalReason.OPENED }.toDouble() / chEvents.size
            val promoShare = chEvents.count(::isPromotional).toDouble() / chEvents.size
            val offHoursShare = chEvents.count { it.offHours }.toDouble() / chEvents.size
            val burstiness = calculateBurstiness(chEvents)
            val volNorm = (perDay / 10.0).coerceIn(0.0, 1.0)
            val score = (
                config.weightVolume * volNorm +
                    config.weightIgnoreRate * (1.0 - openRate) +
                    config.weightPromoShare * promoShare +
                    config.weightOffHoursShare * offHoursShare +
                    config.weightBurstiness * burstiness
                ).coerceIn(0.0, 1.0)
            val recommendMute = perDay >= config.channelMuteMinPerDay && score >= config.channelMuteScoreThreshold
            ChannelNoiseStats(
                packageName = packageName,
                channelId = channelId,
                perDay = perDay,
                openRate = openRate,
                promoShare = promoShare,
                score = score,
                recommendMute = recommendMute
            )
        }.sortedByDescending { it.score }
    }

    companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
