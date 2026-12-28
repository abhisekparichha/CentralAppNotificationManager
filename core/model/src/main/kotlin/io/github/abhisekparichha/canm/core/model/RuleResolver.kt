package io.github.abhisekparichha.canm.core.model

/**
 * Input metadata for a posted notification. Never requires notification text (Android 15+ safe).
 */
data class IncomingNotificationContext(
    val packageName: String,
    val notificationCategory: String? = null,
    val isOngoing: Boolean = false,
    val isForegroundService: Boolean = false,
    val isStarredContact: Boolean = false,
    val isBankingOtpOrAlert: Boolean = false
)

data class RuleDecision(
    val action: RuleMode,
    val reason: String,
    val skipped: Boolean = false
)

/**
 * Deterministic notification rule resolver (PLAN.md §4.2):
 * Precedence: App > Noisy Apps > Category > Global.
 * Exceptions:
 *  - Ongoing, foreground-service, and our own notifications are always skipped.
 *  - Calls and alarms are always allowed (cannot be blocked even during block-all or quiet time).
 *  - Global block-all overrides explicit App/Category ALLOW except for the Always Allow list.
 */
object RuleResolver {

    private val ALWAYS_ALLOWED_CATEGORIES: Set<String> = setOf(
        "call",
        "alarm"
    )

    fun resolve(
        notification: IncomingNotificationContext,
        globalState: GlobalState,
        app: AppEntry?,
        category: AppCategory?,
        isNoisyMember: Boolean,
        activeQuietSchedule: QuietSchedule? = null
    ): RuleDecision {
        // 1. Never intercept our own, ongoing, or foreground-service notifications.
        if (notification.packageName == globalState.selfPackageName) {
            return RuleDecision(RuleMode.ALLOW, "Own app notification", skipped = true)
        }
        if (notification.isOngoing || notification.isForegroundService) {
            return RuleDecision(RuleMode.ALLOW, "Ongoing or foreground service", skipped = true)
        }

        // 2. Hard safety guarantee: calls and alarms always get through.
        val isCallOrAlarm = notification.notificationCategory in ALWAYS_ALLOWED_CATEGORIES ||
            category?.id == DefaultCategories.PEOPLE_CALLS && notification.notificationCategory == "call"
        if (isCallOrAlarm) {
            return RuleDecision(RuleMode.ALLOW, "Calls and alarms are always allowed")
        }

        // 3. Always-allow list protection (banking OTPs, starred contacts, SMS/messengers,
        // protected categories like People & calls / Money & security, and user always-allow apps).
        val isProtectedEntity = category?.isProtected == true ||
            app?.protection == ProtectionMode.PROTECTED
        val isMessageAlert = notification.notificationCategory == "msg" &&
            app?.protection != ProtectionMode.UNPROTECTED &&
            app?.notifMode != RuleMode.BLOCK
        val isAlwaysAllowed = notification.packageName in globalState.alwaysAllowPackages ||
            notification.isStarredContact ||
            notification.isBankingOtpOrAlert ||
            isProtectedEntity ||
            isMessageAlert

        if (isAlwaysAllowed) {
            return RuleDecision(RuleMode.ALLOW, "Always allow list")
        }

        // 4. Global block-all overrides everything except the always-allow list above.
        if (globalState.masterMode == MasterMode.BLOCK_ALL) {
            return RuleDecision(RuleMode.BLOCK, "Global block-all active")
        }

        // 5. Quiet-time overlay silences/blocks non-allowed categories & apps.
        if (activeQuietSchedule != null && activeQuietSchedule.enabled) {
            val allowedBySchedule = notification.packageName in activeQuietSchedule.allowedPackages ||
                (category != null && category.id in activeQuietSchedule.allowedCategoryIds)
            if (!allowedBySchedule) {
                return RuleDecision(RuleMode.BLOCK, "Quiet time: ${activeQuietSchedule.name}")
            }
        }

        // 6. Most specific explicit rule wins: App > Noisy Apps > Category > Global ALLOW.
        val appMode = app?.notifMode ?: RuleMode.INHERIT
        if (appMode != RuleMode.INHERIT) {
            return RuleDecision(appMode, "App rule")
        }

        if (isNoisyMember && globalState.noisyMode != RuleMode.INHERIT) {
            return RuleDecision(globalState.noisyMode, "Noisy apps rule")
        }

        val categoryMode = category?.notifMode ?: RuleMode.INHERIT
        if (categoryMode != RuleMode.INHERIT) {
            return RuleDecision(categoryMode, "Category rule")
        }

        return RuleDecision(RuleMode.ALLOW, "Default allow")
    }

    /**
     * Metadata-only policy (PLAN.md §8b b): title and text are dropped unless user opted in.
     */
    fun buildHeldNotification(
        notificationKey: String,
        packageName: String,
        title: String?,
        text: String?,
        postedAtMillis: Long,
        storeHeldText: Boolean
    ): HeldNotification = HeldNotification(
        notificationKey = notificationKey,
        packageName = packageName,
        title = if (storeHeldText) title else null,
        text = if (storeHeldText) text else null,
        postedAtMillis = postedAtMillis
    )
}
