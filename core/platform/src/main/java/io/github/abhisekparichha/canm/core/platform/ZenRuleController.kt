package io.github.abhisekparichha.canm.core.platform

import android.app.AutomaticZenRule
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.service.notification.Condition
import android.service.notification.ZenPolicy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Owns a single named AutomaticZenRule for sound-bleed mitigation during Block-All
 * or quiet hours (PLAN.md §2, §4.2, §4.3). Never calls global setInterruptionFilter(),
 * keeping Android 15+ implicit-rule behavior clean.
 *
 * Also exposes Android's per-app system notification settings deep link for permanent hard muting.
 */
@Singleton
class ZenRuleController @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val nm: NotificationManager?
        get() = context.getSystemService(NotificationManager::class.java)

    /**
     * Activates or deactivates our named quiet rule if DND policy access is granted.
     * Returns true if state was applied, false if DND access is missing or unsupported.
     */
    fun setQuietRuleActive(active: Boolean, ruleName: String = RULE_NAME): Boolean {
        val manager = nm ?: return false
        if (!manager.isNotificationPolicyAccessGranted) return false

        return runCatching {
            val ruleId = ensureRule(manager, ruleName) ?: return false
            val condition = Condition(
                RULE_CONDITION_URI,
                if (active) "Quiet active" else "Quiet inactive",
                if (active) Condition.STATE_TRUE else Condition.STATE_FALSE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                manager.setAutomaticZenRuleState(ruleId, condition)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    /**
     * Removes our owned rule cleanly when deleting all app data or disabling quiet control.
     */
    fun removeOwnedRule() {
        val manager = nm ?: return
        if (!manager.isNotificationPolicyAccessGranted) return
        runCatching {
            findOwnedRuleId(manager)?.let { manager.removeAutomaticZenRule(it) }
        }
    }

    /**
     * Opens Android's own per-app notification settings screen for permanent OS-level muting.
     */
    fun openAppNotificationSettings(targetPackageName: String) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, targetPackageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    private fun ensureRule(manager: NotificationManager, ruleName: String): String? {
        findOwnedRuleId(manager)?.let { return it }

        val ownerComponent = ComponentName(context, CanmNotificationListener::class.java)
        val rule = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val policy = buildQuietZenPolicy()
            AutomaticZenRule(
                ruleName,
                ownerComponent,
                null,
                RULE_CONDITION_URI,
                policy,
                NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                true
            )
        } else {
            @Suppress("DEPRECATION")
            AutomaticZenRule(
                ruleName,
                ownerComponent,
                RULE_CONDITION_URI,
                NotificationManager.INTERRUPTION_FILTER_PRIORITY,
                true
            )
        }
        return manager.addAutomaticZenRule(rule)
    }

    private fun findOwnedRuleId(manager: NotificationManager): String? {
        val rules = manager.automaticZenRules ?: return null
        return rules.entries.firstOrNull { (_, rule) ->
            rule.conditionId == RULE_CONDITION_URI
        }?.key
    }

    /**
     * Allows calls, alarms, SMS/messages, and conversations through — everything else is silenced
     * so blocked/digested notifications never cause sound bleed.
     */
    private fun buildQuietZenPolicy(): ZenPolicy {
        val builder = ZenPolicy.Builder()
            .allowCalls(ZenPolicy.PEOPLE_TYPE_ANYONE)
            .allowAlarms(true)
            .allowEvents(true)
            .allowReminders(true)
            .allowRepeatCallers(true)
            .allowMessages(ZenPolicy.PEOPLE_TYPE_ANYONE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.allowConversations(ZenPolicy.CONVERSATION_SENDERS_ANYONE)
        }
        return builder.build()
    }

    companion object {
        const val RULE_NAME = "Notification Manager quiet"
        private val RULE_CONDITION_URI: Uri =
            Uri.parse("condition://io.github.abhisekparichha.canm/quiet_rule")
    }
}
