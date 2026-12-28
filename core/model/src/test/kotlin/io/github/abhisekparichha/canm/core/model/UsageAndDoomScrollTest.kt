package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class UsageAndDoomScrollTest {

    @Test
    fun `usage pairer handles cross-midnight split and unlock counting`() {
        val day1 = LocalDate.of(2026, 12, 27)
        val start = day1.atTime(23, 50).toInstant(ZoneOffset.UTC).toEpochMilli()
        val end = day1.plusDays(1).atTime(0, 15).toInstant(ZoneOffset.UTC).toEpochMilli()

        val result = UsageSessionPairer.pair(
            events = listOf(
                RawUsageEvent("android", RawUsageEventType.KEYGUARD_HIDDEN, start - 5_000L),
                RawUsageEvent("com.instagram.android", RawUsageEventType.ACTIVITY_RESUMED, start),
                RawUsageEvent("com.instagram.android", RawUsageEventType.ACTIVITY_RESUMED, start + 1_000L), // duplicate
                RawUsageEvent("com.other.app", RawUsageEventType.ACTIVITY_PAUSED, start + 2_000L), // orphan
                RawUsageEvent("com.instagram.android", RawUsageEventType.ACTIVITY_PAUSED, end)
            ),
            zoneId = ZoneOffset.UTC
        )

        assertEquals(1, result.unlockCount)
        assertEquals(2, result.sessions.size)
        assertEquals(10 * 60_000L, result.sessions[0].durationMillis)
        assertEquals(15 * 60_000L, result.sessions[1].durationMillis)
    }

    @Test
    fun `daily limit alerts trigger at 80 and 100 percent`() {
        assertEquals(LimitAlertLevel.NONE, UsageSessionPairer.evaluateDailyLimit(47 * 60_000L, 60))
        assertEquals(LimitAlertLevel.SOFT_80_PERCENT, UsageSessionPairer.evaluateDailyLimit(48 * 60_000L, 60))
        assertEquals(LimitAlertLevel.FIRM_100_PERCENT, UsageSessionPairer.evaluateDailyLimit(60 * 60_000L, 60))
        assertEquals(LimitAlertLevel.NONE, UsageSessionPairer.evaluateDailyLimit(120 * 60_000L, null))
    }

    @Test
    fun `doom-scroll escalates gentle to firm to mindful pause only on feed apps`() {
        val detector = DoomScrollDetector()
        val baseTime = 1_000_000L

        val nonFeed = detector.evaluate(
            DoomScrollInput("com.google.android.gm", false, 30 * 60_000L, 14, 0, false, true, nowMillis = baseTime)
        )
        assertNull(nonFeed.nudgeType)

        val gentle = detector.evaluate(
            DoomScrollInput("com.instagram.android", true, 15 * 60_000L, 14, 1, false, true, nowMillis = baseTime)
        )
        assertEquals(NudgeType.GENTLE_NOTIFICATION, gentle.nudgeType)
        assertTrue(gentle.message!!.contains("?"))

        val firm = detector.evaluate(
            DoomScrollInput(
                "com.instagram.android", true, 20 * 60_000L, 14, 1, false, true,
                previousNudgeType = NudgeType.GENTLE_NOTIFICATION,
                previousNudgeShownAtMillis = baseTime,
                nowMillis = baseTime + 5 * 60_000L
            )
        )
        assertEquals(NudgeType.FIRM_OVERLAY, firm.nudgeType)

        val pause = detector.evaluate(
            DoomScrollInput(
                "com.instagram.android", true, 60_000L, 14, 1, false, true,
                previousNudgeType = NudgeType.FIRM_OVERLAY,
                previousNudgeShownAtMillis = baseTime,
                reopenedSinceLastNudge = true,
                nowMillis = baseTime + 60_000L
            )
        )
        assertEquals(NudgeType.MINDFUL_PAUSE, pause.nudgeType)

        // Late-night multiplier shortens 15-min base threshold.
        val lateNight = detector.evaluate(
            DoomScrollInput("com.instagram.android", true, 11 * 60_000L, 23, 1, false, true, nowMillis = baseTime)
        )
        assertEquals(NudgeType.GENTLE_NOTIFICATION, lateNight.nudgeType)
        assertTrue(lateNight.effectiveThresholdMinutes < 15)
    }

    @Test
    fun `privacy log formatter produces plain language without text leaks`() {
        val muted = PrivacyLogFormatter.blockedNotificationDetail("Myntra", storedText = false)
        assertEquals("Muted a Myntra notification · Kept: app name, time", muted)
        val digest = PrivacyLogFormatter.heldForDigestDetail("Swiggy", storedText = false)
        assertEquals("Held a Swiggy notification for digest · Kept: app name, time", digest)
    }
}
