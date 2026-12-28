package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoiseEngineTest {

    private val engine = NoiseEngine()
    private val now = 10 * NoiseEngine.DAY_MILLIS

    private fun promoEvents(pkg: String, count: Int, channel: String = "promotions", offHours: Boolean = true): List<NotificationEvent> =
        (0 until count).map { idx ->
            NotificationEvent(
                packageName = pkg,
                channelId = channel,
                category = "promo",
                postedAtMillis = now - (idx * 5 * 60_000L),
                removalReason = RemovalReason.DISMISSED,
                offHours = offHours
            )
        }

    @Test
    fun `updates group summaries ongoing and self notifications are ignored`() {
        val selfPkg = "io.github.abhisekparichha.canm"
        assertFalse(engine.shouldCountEvent(NotificationEvent(packageName = selfPkg, postedAtMillis = now), selfPkg))
        assertFalse(engine.shouldCountEvent(NotificationEvent(packageName = "a", isOngoing = true, postedAtMillis = now), selfPkg))
        assertFalse(engine.shouldCountEvent(NotificationEvent(packageName = "a", isGroupSummary = true, postedAtMillis = now), selfPkg))
        assertFalse(engine.shouldCountEvent(NotificationEvent(packageName = "a", isOnlyAlertOnceUpdate = true, postedAtMillis = now), selfPkg))
        assertTrue(engine.shouldCountEvent(NotificationEvent(packageName = "a", postedAtMillis = now), selfPkg))
    }

    @Test
    fun `whatsapp-like conversation stream is protected and never noisy`() {
        val whatsapp = AppEntry("com.whatsapp", "WhatsApp", DefaultCategories.PEOPLE_CALLS, CategorySource.CURATED, curatedNotificationDriven = true)
        val events = (0 until 100).map { idx ->
            NotificationEvent(
                packageName = whatsapp.packageName,
                category = "msg",
                isConversation = true,
                postedAtMillis = now - idx * 60_000L,
                removalReason = RemovalReason.DISMISSED
            )
        }
        val stats = engine.calculateAppStats(
            apps = listOf(whatsapp),
            allEvents = events,
            roleProtectedPackages = emptySet(),
            previousStats = emptyMap(),
            observedDaysByPackage = mapOf(whatsapp.packageName to 7),
            windowEndMillis = now
        ).single()

        assertTrue(stats.isProtected)
        assertFalse(stats.isNoisy)
    }

    @Test
    fun `learned 60 percent conversation threshold protects unknown app`() {
        val mystery = AppEntry("com.example.team", "Team", DefaultCategories.OTHER, CategorySource.FALLBACK)
        val convs = (0 until 6).map {
            NotificationEvent(packageName = mystery.packageName, isConversation = true, postedAtMillis = now - it * 1000L)
        }
        val others = (0 until 4).map {
            NotificationEvent(packageName = mystery.packageName, category = "promo", postedAtMillis = now - it * 1000L)
        }
        assertTrue(engine.evaluateProtection(mystery, convs + others, hasProtectedRole = false).first)
        assertFalse(engine.evaluateProtection(mystery, convs.drop(1) + others, hasProtectedRole = false).first)
    }

    @Test
    fun `promo-heavy shopping app becomes noisy after 3 observed days`() {
        val shop = AppEntry("com.myntra.android", "Myntra", DefaultCategories.SHOPPING_ORDERS, CategorySource.CURATED)
        val quiet = AppEntry("com.example.notes", "Notes", DefaultCategories.EMAIL_WORK, CategorySource.SYSTEM)
        val events = promoEvents(shop.packageName, count = 40)

        val tooEarly = engine.calculateAppStats(
            apps = listOf(shop, quiet),
            allEvents = events,
            roleProtectedPackages = emptySet(),
            previousStats = emptyMap(),
            observedDaysByPackage = mapOf(shop.packageName to 2, quiet.packageName to 2),
            windowEndMillis = now
        ).first { it.packageName == shop.packageName }
        assertFalse(tooEarly.isNoisy)

        val qualified = engine.calculateAppStats(
            apps = listOf(shop, quiet),
            allEvents = events,
            roleProtectedPackages = emptySet(),
            previousStats = emptyMap(),
            observedDaysByPackage = mapOf(shop.packageName to 7, quiet.packageName to 7),
            windowEndMillis = now
        ).first { it.packageName == shop.packageName }
        assertTrue(qualified.score >= 0.60)
        assertTrue(qualified.isNoisy)
    }

    @Test
    fun `hysteresis requires 7 consecutive days below 0_45 to exit noisy`() {
        val shop = AppEntry("com.myntra.android", "Myntra", DefaultCategories.SHOPPING_ORDERS, CategorySource.CURATED)
        val prev = AppNoiseStats(
            packageName = shop.packageName,
            windowEndMillis = now - NoiseEngine.DAY_MILLIS,
            observedDays = 7,
            perDay = 10.0,
            openRate = 0.0,
            promoShare = 1.0,
            offHoursShare = 0.5,
            burstiness = 0.5,
            score = 0.75,
            isNoisy = true,
            isProtected = false,
            noisySinceMillis = now - 8 * NoiseEngine.DAY_MILLIS,
            belowExitThresholdDays = 6
        )

        val day7 = engine.calculateAppStats(
            apps = listOf(shop),
            allEvents = emptyList(),
            roleProtectedPackages = emptySet(),
            previousStats = mapOf(shop.packageName to prev),
            observedDaysByPackage = mapOf(shop.packageName to 7),
            windowEndMillis = now
        ).single()

        assertFalse(day7.isNoisy)
        assertEquals(0, day7.belowExitThresholdDays)

        val day6Stay = engine.calculateAppStats(
            apps = listOf(shop),
            allEvents = emptyList(),
            roleProtectedPackages = emptySet(),
            previousStats = mapOf(shop.packageName to prev.copy(belowExitThresholdDays = 5)),
            observedDaysByPackage = mapOf(shop.packageName to 7),
            windowEndMillis = now
        ).single()
        assertTrue(day6Stay.isNoisy)
        assertEquals(6, day6Stay.belowExitThresholdDays)
    }

    @Test
    fun `permanent keep-not-noisy override removes app immediately`() {
        val kept = AppEntry(
            "com.myntra.android",
            "Myntra",
            DefaultCategories.SHOPPING_ORDERS,
            CategorySource.CURATED,
            noisyOverride = NoisyOverride.NEVER
        )
        val stats = engine.calculateAppStats(
            apps = listOf(kept),
            allEvents = promoEvents(kept.packageName, 50),
            roleProtectedPackages = emptySet(),
            previousStats = emptyMap(),
            observedDaysByPackage = mapOf(kept.packageName to 7),
            windowEndMillis = now
        ).single()
        assertFalse(stats.isNoisy)
    }

    @Test
    fun `channel-level stats recommend muting promo channel while keeping order updates`() {
        val pkg = "in.swiggy.android"
        val promo = promoEvents(pkg, count = 35, channel = "promotions", offHours = true)
        val orders = (0 until 14).map { idx ->
            NotificationEvent(
                packageName = pkg,
                channelId = "order_updates",
                category = "status",
                postedAtMillis = now - idx * 3 * 3600_000L,
                removalReason = RemovalReason.OPENED,
                offHours = false
            )
        }
        val stats = engine.calculateChannelStats(pkg, promo + orders, windowDays = 7)
        val promoStat = stats.first { it.channelId == "promotions" }
        val orderStat = stats.first { it.channelId == "order_updates" }
        assertTrue(promoStat.recommendMute)
        assertFalse(orderStat.recommendMute)
    }
}
