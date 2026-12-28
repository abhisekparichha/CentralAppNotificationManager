package io.github.abhisekparichha.canm.core.model

data class DoomScrollConfig(
    val baseThresholdMinutes: Int = 15,
    val lateNightStartHour: Int = 23,
    val lateNightMultiplier: Double = 0.67,
    val reopenLoopCount: Int = 5,
    val reopenLoopMultiplier: Double = 0.75,
    val nearLimitMultiplier: Double = 0.75,
    val firmEscalationExtraMinutes: Int = 5,
    val mindfulPauseReopenWindowMillis: Long = 5 * 60 * 1000L
)

data class DoomScrollInput(
    val packageName: String,
    val isFeedCategory: Boolean,
    val continuousSessionMillis: Long,
    val currentHourOfDay: Int,
    val opensInLast30Min: Int,
    val nearDailyLimit: Boolean,
    val overlayOptedIn: Boolean,
    val previousNudgeType: NudgeType? = null,
    val previousNudgeShownAtMillis: Long? = null,
    val reopenedSinceLastNudge: Boolean = false,
    val snoozedUntilMillis: Long? = null,
    val nowMillis: Long
)

data class DoomScrollDecision(
    val nudgeType: NudgeType?,
    val effectiveThresholdMinutes: Int,
    val message: String? = null
)

/**
 * Tier-1 doom-scroll detector without AccessibilityService (PLAN.md §4.5).
 * Tone rule (UX.md J8): ask a question, never scold or gamify.
 */
class DoomScrollDetector(
    private val config: DoomScrollConfig = DoomScrollConfig()
) {
    fun evaluate(input: DoomScrollInput): DoomScrollDecision {
        if (!input.isFeedCategory) {
            return DoomScrollDecision(null, config.baseThresholdMinutes)
        }
        if (input.snoozedUntilMillis != null && input.nowMillis < input.snoozedUntilMillis) {
            return DoomScrollDecision(null, config.baseThresholdMinutes)
        }

        val effectiveMinutes = computeEffectiveThresholdMinutes(input)
        val effectiveMillis = effectiveMinutes * 60_000L
        val sessionMinutes = input.continuousSessionMillis / 60_000L

        // Step 3: Mindful pause on quick reopen after a nudge.
        if (
            input.reopenedSinceLastNudge &&
            input.previousNudgeType != null &&
            input.previousNudgeShownAtMillis != null &&
            input.nowMillis - input.previousNudgeShownAtMillis <= config.mindfulPauseReopenWindowMillis
        ) {
            return DoomScrollDecision(
                nudgeType = NudgeType.MINDFUL_PAUSE,
                effectiveThresholdMinutes = effectiveMinutes,
                message = "Take a 5-second pause before reopening."
            )
        }

        if (input.continuousSessionMillis < effectiveMillis) {
            return DoomScrollDecision(null, effectiveMinutes)
        }

        // Step 2: Firm overlay if opted in and session continued past gentle nudge.
        val firmMillis = effectiveMillis + config.firmEscalationExtraMinutes * 60_000L
        if (
            input.overlayOptedIn &&
            input.previousNudgeType == NudgeType.GENTLE_NOTIFICATION &&
            input.continuousSessionMillis >= firmMillis
        ) {
            return DoomScrollDecision(
                nudgeType = NudgeType.FIRM_OVERLAY,
                effectiveThresholdMinutes = effectiveMinutes,
                message = "$sessionMinutes minutes here. Still what you meant to be doing?"
            )
        }

        // Step 1: Gentle notification.
        if (input.previousNudgeType == null) {
            return DoomScrollDecision(
                nudgeType = NudgeType.GENTLE_NOTIFICATION,
                effectiveThresholdMinutes = effectiveMinutes,
                message = "$sessionMinutes minutes here. Still what you meant to be doing?"
            )
        }

        return DoomScrollDecision(null, effectiveMinutes)
    }

    private fun computeEffectiveThresholdMinutes(input: DoomScrollInput): Int {
        var multiplier = 1.0
        if (input.currentHourOfDay >= config.lateNightStartHour || input.currentHourOfDay < 5) {
            multiplier *= config.lateNightMultiplier
        }
        if (input.opensInLast30Min > config.reopenLoopCount) {
            multiplier *= config.reopenLoopMultiplier
        }
        if (input.nearDailyLimit) {
            multiplier *= config.nearLimitMultiplier
        }
        return (config.baseThresholdMinutes * multiplier).toInt().coerceAtLeast(3)
    }
}
