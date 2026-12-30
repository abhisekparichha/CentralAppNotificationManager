package io.github.abhisekparichha.canm.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleResolverTest {

    private val shopping = AppCategory(DefaultCategories.SHOPPING_ORDERS, "Shopping & orders", 0xFFB06D00, notifMode = RuleMode.BLOCK)
    private val people = AppCategory(DefaultCategories.PEOPLE_CALLS, "People & calls", 0xFF1F6E8C, isProtected = true)
    private val myntra = AppEntry("com.myntra.android", "Myntra", shopping.id, CategorySource.CURATED, notifMode = RuleMode.INHERIT)

    @Test
    fun `app rule overrides noisy and category rules`() {
        val allowedApp = myntra.copy(notifMode = RuleMode.ALLOW)
        val decision = RuleResolver.resolve(
            notification = IncomingNotificationContext(allowedApp.packageName),
            globalState = GlobalState(noisyMode = RuleMode.BLOCK),
            app = allowedApp,
            category = shopping,
            isNoisyMember = true
        )
        assertEquals(RuleMode.ALLOW, decision.action)
    }

    @Test
    fun `noisy rule overrides category rule for noisy members`() {
        val catAllow = shopping.copy(notifMode = RuleMode.ALLOW)
        val decision = RuleResolver.resolve(
            notification = IncomingNotificationContext(myntra.packageName),
            globalState = GlobalState(noisyMode = RuleMode.DIGEST),
            app = myntra,
            category = catAllow,
            isNoisyMember = true
        )
        assertEquals(RuleMode.DIGEST, decision.action)
    }

    @Test
    fun `category rule applies when app inherits and not noisy`() {
        val decision = RuleResolver.resolve(
            notification = IncomingNotificationContext(myntra.packageName),
            globalState = GlobalState(),
            app = myntra,
            category = shopping,
            isNoisyMember = false
        )
        assertEquals(RuleMode.BLOCK, decision.action)
    }

    @Test
    fun `global block-all overrides app allow except always-allow items`() {
        val allowedApp = myntra.copy(notifMode = RuleMode.ALLOW)
        val blocked = RuleResolver.resolve(
            notification = IncomingNotificationContext(allowedApp.packageName),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = allowedApp,
            category = shopping,
            isNoisyMember = false
        )
        assertEquals(RuleMode.BLOCK, blocked.action)

        val otpAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext("com.sbi.lotusintouch", isBankingOtpOrAlert = true),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = null,
            category = null,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, otpAllowed.action)

        val callAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext("com.google.android.dialer", notificationCategory = "call"),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = null,
            category = people,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, callAllowed.action)

        val alarmAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext("com.google.android.deskclock", notificationCategory = "alarm"),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = null,
            category = null,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, alarmAllowed.action)

        val smsApp = AppEntry("com.google.android.apps.messaging", "Messages", people.id, CategorySource.CURATED, protection = ProtectionMode.PROTECTED)
        val smsAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext(smsApp.packageName, notificationCategory = "msg"),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = smsApp,
            category = people,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, smsAllowed.action)

        val whatsappApp = AppEntry("com.whatsapp", "WhatsApp", people.id, CategorySource.CURATED)
        val whatsappAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext(whatsappApp.packageName),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = whatsappApp,
            category = people,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, whatsappAllowed.action)

        val telegramApp = AppEntry("org.telegram.messenger", "Telegram", people.id, CategorySource.CURATED)
        val telegramAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext(telegramApp.packageName),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = telegramApp,
            category = people,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, telegramAllowed.action)

        // Even before app inventory scan runs (app == null, category == null), msg alerts stay allowed.
        val unscannedMsgAllowed = RuleResolver.resolve(
            notification = IncomingNotificationContext("com.microsoft.android.smsorganizer", notificationCategory = "msg"),
            globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
            app = null,
            category = null,
            isNoisyMember = false
        )
        assertEquals(RuleMode.ALLOW, unscannedMsgAllowed.action)
    }

    @Test
    fun `ongoing foreground and self notifications are skipped`() {
        val global = GlobalState(masterMode = MasterMode.BLOCK_ALL)
        assertTrue(RuleResolver.resolve(IncomingNotificationContext(global.selfPackageName), global, null, null, false).skipped)
        assertTrue(RuleResolver.resolve(IncomingNotificationContext("com.spotify.music", isOngoing = true), global, null, null, false).skipped)
        assertTrue(RuleResolver.resolve(IncomingNotificationContext("com.google.android.apps.maps", isForegroundService = true), global, null, null, false).skipped)
    }

    @Test
    fun `quiet schedule blocks disallowed categories while keeping calls allowed`() {
        val bedtime = QuietSchedule(
            id = "bedtime",
            name = "Bedtime",
            daysOfWeek = (1..7).toSet(),
            startMinutesOfDay = 23 * 60,
            endMinutesOfDay = 7 * 60
        )
        val shopDecision = RuleResolver.resolve(
            notification = IncomingNotificationContext(myntra.packageName),
            globalState = GlobalState(),
            app = myntra.copy(notifMode = RuleMode.ALLOW),
            category = shopping.copy(notifMode = RuleMode.ALLOW),
            isNoisyMember = false,
            activeQuietSchedule = bedtime
        )
        assertEquals(RuleMode.BLOCK, shopDecision.action)

        val callDecision = RuleResolver.resolve(
            notification = IncomingNotificationContext("com.google.android.dialer", notificationCategory = "call"),
            globalState = GlobalState(),
            app = null,
            category = people,
            isNoisyMember = false,
            activeQuietSchedule = bedtime
        )
        assertEquals(RuleMode.ALLOW, callDecision.action)
    }

    @Test
    fun `metadata-only policy drops notification title and text by default`() {
        val heldDefault = RuleResolver.buildHeldNotification("k1", "com.myntra.android", "50% off", "Sale ends soon", 1000L, storeHeldText = false)
        assertNull(heldDefault.title)
        assertNull(heldDefault.text)

        val heldOptIn = RuleResolver.buildHeldNotification("k2", "com.myntra.android", "50% off", "Sale ends soon", 1000L, storeHeldText = true)
        assertEquals("50% off", heldOptIn.title)
        assertEquals("Sale ends soon", heldOptIn.text)
    }

    @Test
    fun `untrusted app cannot spoof call, alarm, or message categories to bypass BLOCK_ALL`() {
        val promoApp = myntra.copy(notifMode = RuleMode.ALLOW)
        val globalBlock = GlobalState(masterMode = MasterMode.BLOCK_ALL)

        for (spoofed in listOf("call", "alarm", "msg")) {
            val decision = RuleResolver.resolve(
                notification = IncomingNotificationContext(
                    packageName = promoApp.packageName,
                    notificationCategory = spoofed,
                    isTrustedCategorySource = false
                ),
                globalState = globalBlock,
                app = promoApp,
                category = shopping,
                isNoisyMember = false
            )
            assertEquals("Expected BLOCK for spoofed category=$spoofed", RuleMode.BLOCK, decision.action)
        }
    }

    @Test
    fun `explicit app block overrides protected category unless app itself is role protected`() {
        val money = AppCategory(DefaultCategories.MONEY_SECURITY, "Money & security", 0xFF1F6E8C, isProtected = true)
        val noisyFinApp = AppEntry("com.example.loans", "Loans", money.id, CategorySource.CURATED, notifMode = RuleMode.BLOCK)
        assertEquals(
            RuleMode.BLOCK,
            RuleResolver.resolve(
                notification = IncomingNotificationContext(noisyFinApp.packageName, isBankingOtpOrAlert = true),
                globalState = GlobalState(),
                app = noisyFinApp,
                category = money,
                isNoisyMember = false
            ).action
        )

        val roleProtectedSms = AppEntry(
            "com.google.android.apps.messaging", "Messages", people.id, CategorySource.CURATED,
            notifMode = RuleMode.BLOCK, protection = ProtectionMode.PROTECTED
        )
        assertEquals(
            RuleMode.ALLOW,
            RuleResolver.resolve(
                notification = IncomingNotificationContext(roleProtectedSms.packageName, notificationCategory = "msg"),
                globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL),
                app = roleProtectedSms,
                category = people,
                isNoisyMember = false
            ).action
        )
    }

    @Test
    fun `buildHeldNotification strips bidi overrides and truncates oversized text`() {
        val held = RuleResolver.buildHeldNotification(
            notificationKey = "k".repeat(400),
            packageName = "com.myntra.android",
            title = "Sale\u202E",
            text = "x".repeat(1200),
            postedAtMillis = 1000L,
            storeHeldText = true
        )
        assertEquals("Sale", held.title)
        assertEquals(NotificationTextSanitizer.MAX_TEXT_LENGTH, held.text!!.length)
        assertEquals(NotificationTextSanitizer.MAX_KEY_LENGTH, held.notificationKey.length)
    }

    @Test
    fun `allowChatsDuringFocusPause toggles trusted msg alerts during BLOCK_ALL`() {
        val chatApp = AppEntry(
            packageName = "com.example.chat",
            label = "Chat",
            categoryId = DefaultCategories.SOCIAL_MEDIA,
            source = CategorySource.CURATED,
            protection = ProtectionMode.AUTO
        )
        val msgContext = IncomingNotificationContext(
            packageName = chatApp.packageName,
            notificationCategory = "msg",
            isTrustedCategorySource = true
        )
        assertEquals(
            RuleMode.ALLOW,
            RuleResolver.resolve(
                notification = msgContext,
                globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL, allowChatsDuringFocusPause = true),
                app = chatApp,
                category = null,
                isNoisyMember = false
            ).action
        )
        assertEquals(
            RuleMode.BLOCK,
            RuleResolver.resolve(
                notification = msgContext,
                globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL, allowChatsDuringFocusPause = false),
                app = chatApp,
                category = null,
                isNoisyMember = false
            ).action
        )

        // Security audit fix #1: PROTECTED PEOPLE_CALLS messenger respects allowChatsDuringFocusPause=false,
        // while calls remain always allowed.
        val whatsapp = AppEntry(
            packageName = "com.whatsapp",
            label = "WhatsApp",
            categoryId = DefaultCategories.PEOPLE_CALLS,
            source = CategorySource.CURATED,
            protection = ProtectionMode.PROTECTED
        )
        assertEquals(
            RuleMode.BLOCK,
            RuleResolver.resolve(
                notification = IncomingNotificationContext(whatsapp.packageName, notificationCategory = "msg", isTrustedCategorySource = true),
                globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL, allowChatsDuringFocusPause = false),
                app = whatsapp,
                category = people,
                isNoisyMember = false
            ).action
        )
        assertEquals(
            RuleMode.ALLOW,
            RuleResolver.resolve(
                notification = IncomingNotificationContext(whatsapp.packageName, notificationCategory = "call", isTrustedCategorySource = true),
                globalState = GlobalState(masterMode = MasterMode.BLOCK_ALL, allowChatsDuringFocusPause = false),
                app = whatsapp,
                category = people,
                isNoisyMember = false
            ).action
        )
    }
}
