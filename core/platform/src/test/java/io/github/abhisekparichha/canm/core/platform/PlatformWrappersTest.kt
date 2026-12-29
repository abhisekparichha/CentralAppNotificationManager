package io.github.abhisekparichha.canm.core.platform

import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import android.service.notification.ZenPolicy
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abhisekparichha.canm.core.model.PermissionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PlatformWrappersTest {

    @Test
    fun `ZenRuleController returns false safely without DND access and creates message-safe rule when granted`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nm = context.getSystemService(NotificationManager::class.java)
        val shadowNm = shadowOf(nm)
        val controller = ZenRuleController(context)

        shadowNm.setNotificationPolicyAccessGranted(false)
        assertFalse(controller.setQuietRuleActive(true))

        shadowNm.setNotificationPolicyAccessGranted(true)
        assertTrue(controller.setQuietRuleActive(true))

        val ownedRule = nm.automaticZenRules.values.firstOrNull { it.name == ZenRuleController.RULE_NAME }
        assertNotNull(ownedRule)
        val policy = ownedRule!!.zenPolicy!!
        assertEquals(ZenPolicy.STATE_ALLOW, policy.priorityCallSenders.let { if (it == ZenPolicy.PEOPLE_TYPE_ANYONE) ZenPolicy.STATE_ALLOW else ZenPolicy.STATE_DISALLOW })
        assertEquals(ZenPolicy.PEOPLE_TYPE_ANYONE, policy.priorityMessageSenders)
        assertEquals(ZenPolicy.CONVERSATION_SENDERS_ANYONE, policy.priorityConversationSenders)
        assertEquals(ZenPolicy.STATE_ALLOW, policy.priorityCategoryAlarms)

        controller.removeOwnedRule()
        assertTrue(nm.automaticZenRules.values.none { it.name == ZenRuleController.RULE_NAME })
    }

    @Test
    fun `ZenRuleController opens per-app Android notification settings intent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val controller = ZenRuleController(context)
        controller.openAppNotificationSettings("com.myntra.android")

        val started = shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(started)
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, started.action)
        assertEquals("com.myntra.android", started.getStringExtra(Settings.EXTRA_APP_PACKAGE))
    }

    @Test
    fun `PermissionStatusProvider reports all 6 permission kinds with valid settings intents`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val provider = PermissionStatusProvider(context)
        val health = provider.getAllHealth()

        assertEquals(PermissionKind.entries.size, health.size)
        assertEquals(PermissionKind.entries.toSet(), health.map { it.kind }.toSet())

        for (kind in PermissionKind.entries) {
            val intent = provider.settingsIntentFor(kind)
            assertNotNull("Missing action for $kind", intent.action)
        }
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, provider.settingsIntentFor(PermissionKind.NOTIFICATION_ACCESS).action)
        assertEquals(Settings.ACTION_USAGE_ACCESS_SETTINGS, provider.settingsIntentFor(PermissionKind.USAGE_ACCESS).action)
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, provider.settingsIntentFor(PermissionKind.DND_ACCESS).action)
    }

    @Test
    fun `CanmNotificationListener resolves MessagingStyle and CallStyle templates without reading text`() {
        assertEquals(
            android.app.Notification.CATEGORY_CALL,
            CanmNotificationListener.resolveEffectiveCategory(
                category = null,
                isConversation = false,
                template = CanmNotificationListener.CALL_STYLE_TEMPLATE
            )
        )
        assertEquals(
            android.app.Notification.CATEGORY_MESSAGE,
            CanmNotificationListener.resolveEffectiveCategory(
                category = null,
                isConversation = false,
                template = CanmNotificationListener.MESSAGING_STYLE_TEMPLATE
            )
        )
        assertEquals(
            android.app.Notification.CATEGORY_MESSAGE,
            CanmNotificationListener.resolveEffectiveCategory(
                category = null,
                isConversation = true,
                template = null
            )
        )
        assertEquals(
            android.app.Notification.CATEGORY_PROMO,
            CanmNotificationListener.resolveEffectiveCategory(
                category = android.app.Notification.CATEGORY_PROMO,
                isConversation = false,
                template = null
            )
        )
        assertEquals(
            null,
            CanmNotificationListener.resolveEffectiveCategory(
                category = null,
                isConversation = false,
                template = null
            )
        )
    }

    @Test
    fun `CanmNotificationListener restricts sensitive category trust and banking OTP bypass`() {
        assertFalse(
            CanmNotificationListener.isTrustedForSensitiveCategory(
                packageName = "com.myntra.android",
                appProtection = io.github.abhisekparichha.canm.core.model.ProtectionMode.AUTO,
                categoryIsProtected = false,
                curatedNotificationDriven = false,
                alwaysAllowPackages = emptySet()
            )
        )
        assertTrue(
            CanmNotificationListener.isTrustedForSensitiveCategory(
                packageName = "com.whatsapp",
                appProtection = io.github.abhisekparichha.canm.core.model.ProtectionMode.AUTO,
                categoryIsProtected = true,
                curatedNotificationDriven = true,
                alwaysAllowPackages = emptySet()
            )
        )
        assertFalse(
            CanmNotificationListener.isBankingOtpEligible(
                categoryId = io.github.abhisekparichha.canm.core.model.DefaultCategories.MONEY_SECURITY,
                appSource = io.github.abhisekparichha.canm.core.model.CategorySource.CURATED,
                appProtection = io.github.abhisekparichha.canm.core.model.ProtectionMode.AUTO,
                appMode = io.github.abhisekparichha.canm.core.model.RuleMode.INHERIT,
                channelId = "loan_offers_promo",
                category = null
            )
        )
        assertFalse(
            CanmNotificationListener.isBankingOtpEligible(
                categoryId = io.github.abhisekparichha.canm.core.model.DefaultCategories.MONEY_SECURITY,
                appSource = io.github.abhisekparichha.canm.core.model.CategorySource.KEYWORD,
                appProtection = io.github.abhisekparichha.canm.core.model.ProtectionMode.AUTO,
                appMode = io.github.abhisekparichha.canm.core.model.RuleMode.INHERIT,
                channelId = "alerts",
                category = null
            )
        )
        assertTrue(
            CanmNotificationListener.isBankingOtpEligible(
                categoryId = io.github.abhisekparichha.canm.core.model.DefaultCategories.MONEY_SECURITY,
                appSource = io.github.abhisekparichha.canm.core.model.CategorySource.CURATED,
                appProtection = io.github.abhisekparichha.canm.core.model.ProtectionMode.AUTO,
                appMode = io.github.abhisekparichha.canm.core.model.RuleMode.INHERIT,
                channelId = "otp_alerts",
                category = null
            )
        )
    }

    @Test
    fun `UsageStatsCollector returns null safely when usage access is missing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as android.app.AppOpsManager
        shadowOf(appOps).setMode(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
            android.os.Process.myUid(),
            context.packageName,
            android.app.AppOpsManager.MODE_IGNORED
        )
        val collector = UsageStatsCollector(context, PermissionStatusProvider(context))
        assertEquals(null, collector.collect(0L, System.currentTimeMillis()))
    }
}
