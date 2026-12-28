package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

/**
 * End-to-end acceptance matrix mapping every PLAN.md §4 / §8b requirement to deterministic assertions.
 */
class RequirementsAcceptanceTest {

    @Test
    fun `R1 core categories are capped at 7 with protected People and Money buckets`() {
        val core = DefaultCategories.all.filterNot { it.isSmart || it.id == DefaultCategories.OTHER }
        assertEquals(DefaultCategories.MAX_CORE_CATEGORIES, core.size)
        assertTrue(DefaultCategories.PEOPLE_CALLS in DefaultCategories.PROTECTED_CATEGORY_IDS)
        assertTrue(DefaultCategories.MONEY_SECURITY in DefaultCategories.PROTECTED_CATEGORY_IDS)
        assertTrue(DefaultCategories.all.first { it.id == DefaultCategories.PEOPLE_CALLS }.isProtected)
        assertTrue(DefaultCategories.all.first { it.id == DefaultCategories.MONEY_SECURITY }.isProtected)
        assertTrue(DefaultCategories.all.first { it.id == DefaultCategories.NOISY_APPS }.isSmart)
        assertTrue(DefaultCategories.all.first { it.id == DefaultCategories.SOCIAL_MEDIA }.isFeed)
    }

    @Test
    fun `R2 quiet schedule allows SMS, WhatsApp, Telegram, and banks while blocking shopping`() {
        val bedtime = QuietSchedule(
            id = "bedtime",
            name = "Bedtime",
            daysOfWeek = (1..7).toSet(),
            startMinutesOfDay = 23 * 60,
            endMinutesOfDay = 7 * 60
        )
        val people = DefaultCategories.all.first { it.id == DefaultCategories.PEOPLE_CALLS }
        val money = DefaultCategories.all.first { it.id == DefaultCategories.MONEY_SECURITY }
        val shopping = DefaultCategories.all.first { it.id == DefaultCategories.SHOPPING_ORDERS }

        val sms = AppEntry("com.google.android.apps.messaging", "Messages", people.id, CategorySource.CURATED, protection = ProtectionMode.PROTECTED)
        val whatsapp = AppEntry("com.whatsapp", "WhatsApp", people.id, CategorySource.CURATED)
        val bank = AppEntry("com.sbi.lotusintouch", "YONO SBI", money.id, CategorySource.CURATED)
        val myntra = AppEntry("com.myntra.android", "Myntra", shopping.id, CategorySource.CURATED)

        assertEquals(RuleMode.ALLOW, RuleResolver.resolve(IncomingNotificationContext(sms.packageName, "msg"), GlobalState(), sms, people, false, bedtime).action)
        assertEquals(RuleMode.ALLOW, RuleResolver.resolve(IncomingNotificationContext(whatsapp.packageName), GlobalState(), whatsapp, people, false, bedtime).action)
        assertEquals(RuleMode.ALLOW, RuleResolver.resolve(IncomingNotificationContext(bank.packageName), GlobalState(), bank, money, false, bedtime).action)
        assertEquals(RuleMode.BLOCK, RuleResolver.resolve(IncomingNotificationContext(myntra.packageName), GlobalState(), myntra, shopping, false, bedtime).action)
    }

    @Test
    fun `R2 explicit app block on non-protected app overrides message fallback during BLOCK_ALL`() {
        val shopping = DefaultCategories.all.first { it.id == DefaultCategories.SHOPPING_ORDERS }
        val blockedApp = AppEntry("com.example.shop", "Shop", shopping.id, CategorySource.CURATED, notifMode = RuleMode.BLOCK)
        val decision = RuleResolver.resolve(
            notification = IncomingNotificationContext(blockedApp.packageName, notificationCategory = "msg"),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = blockedApp,
            category = shopping,
            isNoisyMember = false
        )
        assertEquals(RuleMode.BLOCK, decision.action)
    }

    @Test
    fun `R2 always-allow packages and starred contacts bypass BLOCK_ALL`() {
        val shopping = DefaultCategories.all.first { it.id == DefaultCategories.SHOPPING_ORDERS }
        val app = AppEntry("com.custom.critical", "Critical", shopping.id, CategorySource.USER)

        val pkgAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext(app.packageName),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL, alwaysAllowPackages = setOf(app.packageName)),
            app = app,
            category = shopping,
            isNoisyMember = true
        )
        assertEquals(RuleMode.ALLOW, pkgAllowed.action)

        val starredAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext(app.packageName, isStarredContact = true),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = app,
            category = shopping,
            isNoisyMember = true
        )
        assertEquals(RuleMode.ALLOW, starredAllowed.action)
    }

    @Test
    fun `R2 classifier prioritizes user override over curated, capability, system, and keyword`() {
        val classifier = AppClassifier(
            curatedApps = listOf(CuratedAppMetadata("com.myntra.android", DefaultCategories.SHOPPING_ORDERS))
        )
        val userMove = classifier.classify(
            AppSignals("com.myntra.android", "Myntra", systemCategory = SystemAppCategory.SOCIAL),
            userOverrideCategoryId = DefaultCategories.NEWS_TOOLS
        )
        assertEquals(DefaultCategories.NEWS_TOOLS, userMove.categoryId)
        assertEquals(CategorySource.USER, userMove.source)

        val fallback = classifier.classify(AppSignals("com.zzz.unknownxyz", "Mystery"))
        assertEquals(DefaultCategories.OTHER, fallback.categoryId)
        assertEquals(CategorySource.FALLBACK, fallback.source)
    }

    @Test
    fun `R3 noise engine flags bursty ignored promo app and recommends promo channel mute only`() {
        val engine = NoiseEngine()
        val now = 1_766_940_000_000L
        val swiggy = AppEntry("in.swiggy.android", "Swiggy", DefaultCategories.SHOPPING_ORDERS, CategorySource.CURATED)
        val promoEvents = (0 until 35).map { i ->
            NotificationEvent(
                id = i.toLong(),
                packageName = swiggy.packageName,
                channelId = "promotions",
                category = "promo",
                postedAtMillis = now - i * 60_000L,
                removalReason = RemovalReason.DISMISSED,
                offHours = i % 2 == 0
            )
        }
        val orderEvents = (35 until 45).map { i ->
            NotificationEvent(
                id = i.toLong(),
                packageName = swiggy.packageName,
                channelId = "order_updates",
                category = "status",
                postedAtMillis = now - i * 3600_000L,
                removalReason = RemovalReason.OPENED
            )
        }
        val allEvents = promoEvents + orderEvents
        val channels = engine.calculateChannelStats(swiggy.packageName, allEvents, windowDays = 7)
        val promo = channels.first { it.channelId == "promotions" }
        val orders = channels.first { it.channelId == "order_updates" }
        assertTrue(promo.recommendMute)
        assertFalse(orders.recommendMute)
    }

    @Test
    fun `R4 digest summary truncates excess categories into Other and formats labels cleanly`() {
        val held = listOf(
            HeldNotification(1, "k1", "a", null, null, 1L),
            HeldNotification(2, "k2", "b", null, null, 2L),
            HeldNotification(3, "k3", "c", null, null, 3L),
            HeldNotification(4, "k4", "d", null, null, 4L),
            HeldNotification(5, "k5", "e", null, null, 5L)
        )
        val catByPkg = mapOf("a" to "c1", "b" to "c2", "c" to "c3", "d" to "c4", "e" to "c5")
        val nameByCat = mapOf("c1" to "Cat 1", "c2" to "Cat 2", "c3" to "Cat 3", "c4" to "Cat 4", "c5" to "Cat 5")
        val summary = DigestSummaryFormatter.buildSummary(held, catByPkg, nameByCat, maxCategoriesInBody = 3)
        assertNotNull(summary)
        assertEquals("5 notifications held", summary!!.title)
        assertTrue(summary.body.endsWith("Other 2"))
        assertNull(DigestSummaryFormatter.buildSummary(emptyList(), catByPkg, nameByCat))
        assertEquals("13:00 & 20:00", DigestSummaryFormatter.formatTimesLabel(listOf(20 * 60, 13 * 60)))
    }

    @Test
    fun `R5 snoozed doom-scroll nudge suppresses escalation until snooze expires`() {
        val detector = DoomScrollDetector()
        val now = 1_000_000L
        val snoozed = detector.evaluate(
            DoomScrollInput(
                packageName = "com.instagram.android",
                isFeedCategory = true,
                continuousSessionMillis = 25 * 60_000L,
                currentHourOfDay = 14,
                opensInLast30Min = 2,
                nearDailyLimit = false,
                overlayOptedIn = true,
                snoozedUntilMillis = now + 5 * 60_000L,
                nowMillis = now
            )
        )
        assertNull(snoozed.nudgeType)
    }

    @Test
    fun `R6 privacy log distinguishes muted, digest, retention cleanup, and zero-network audit`() {
        val mutedLine = PrivacyLogFormatter.formatLine(
            PrivacyLogEntry(1, 0L, PrivacyAction.MUTED_NOTIFICATION, "Myntra", PrivacyLogFormatter.blockedNotificationDetail("Myntra", false)),
            zoneId = ZoneOffset.UTC
        )
        val digestLine = PrivacyLogFormatter.formatLine(
            PrivacyLogEntry(2, 0L, PrivacyAction.HELD_NOTIFICATION_METADATA, "Swiggy", PrivacyLogFormatter.heldForDigestDetail("Swiggy", false)),
            zoneId = ZoneOffset.UTC
        )
        assertEquals("00:00 · Muted a Myntra notification · Kept: app name, time", mutedLine)
        assertEquals("00:00 · Held a Swiggy notification for digest · Kept: app name, time", digestLine)
        assertTrue(PrivacyLogFormatter.retentionDeleteDetail(4, 2, 1).contains("Auto cleanup"))
        assertTrue(PrivacyLogFormatter.networkAuditDetail().contains("no internet permission"))
    }
}
