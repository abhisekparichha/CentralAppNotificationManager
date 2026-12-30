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
    val isBankingOtpOrAlert: Boolean = false,
    /**
     * True when the posting app is trusted to self-report sensitive categories ("call", "alarm", "msg").
     * Callers inspecting untrusted third-party StatusBarNotifications should set this to false unless
     * the app holds a verified role, is curated/protected, or is explicitly allow-listed.
     */
    val isTrustedCategorySource: Boolean = true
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
 *  - Calls and alarms from trusted sources are always allowed (cannot be blocked even during block-all or quiet time).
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

        val appMode = app?.notifMode ?: RuleMode.INHERIT
        val explicitAppBlock = appMode == RuleMode.BLOCK && app?.protection != ProtectionMode.PROTECTED

        // 2. Hard safety guarantee: calls and alarms from trusted sources always get through.
        // Untrusted apps cannot spoof CATEGORY_CALL / CATEGORY_ALARM to bypass mute or block-all rules.
        val isTrustedCallOrAlarm = notification.isTrustedCategorySource &&
            notification.notificationCategory in ALWAYS_ALLOWED_CATEGORIES &&
            !explicitAppBlock
        if (isTrustedCallOrAlarm) {
            return RuleDecision(RuleMode.ALLOW, "Calls and alarms are always allowed")
        }

        // 3. Always-allow list protection (banking OTPs, starred contacts, SMS/messengers,
        // protected categories like People & calls / Money & security, and user always-allow apps).
        // Explicit per-app BLOCK overrides category-level protection (unless the app itself is role/user PROTECTED).
        // When Focus Pause is active and the user explicitly turns OFF "Direct chats during Focus pause",
        // hold trusted "msg" alerts even from protected messaging apps (calls, alarms & OTPs stay allowed).
        val focusPauseActive = globalState.masterMode == MasterMode.BLOCK_ALL ||
            (activeQuietSchedule != null && activeQuietSchedule.enabled)
        val isTrustedMsg = notification.isTrustedCategorySource &&
            notification.notificationCategory == "msg"
        val holdChatForFocusPause = focusPauseActive &&
            !globalState.allowChatsDuringFocusPause &&
            isTrustedMsg &&
            !notification.isBankingOtpOrAlert &&
            !notification.isStarredContact &&
            notification.packageName !in globalState.alwaysAllowPackages
        if (holdChatForFocusPause) {
            return RuleDecision(RuleMode.BLOCK, "Focus pause exception: direct chats held")
        }

        val isProtectedEntity = app?.protection == ProtectionMode.PROTECTED ||
            (category?.isProtected == true && !explicitAppBlock && app?.protection != ProtectionMode.UNPROTECTED)
        val isMessageAlert = isTrustedMsg &&
            app?.protection != ProtectionMode.UNPROTECTED &&
            !explicitAppBlock
        val isAlwaysAllowed = notification.packageName in globalState.alwaysAllowPackages ||
            notification.isStarredContact ||
            (notification.isBankingOtpOrAlert && !explicitAppBlock) ||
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
                (category != null && category.id in activeQuietSchedule.allowedCategoryIds && !explicitAppBlock)
            if (!allowedBySchedule) {
                return RuleDecision(RuleMode.BLOCK, "Quiet time: ${activeQuietSchedule.name}")
            }
        }

        // 6. Most specific explicit rule wins: App > Noisy Apps > Category > Global ALLOW.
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
     * Opt-in text and notification keys are bounded and stripped of bidi/control chars.
     */
    fun buildHeldNotification(
        notificationKey: String,
        packageName: String,
        title: String?,
        text: String?,
        postedAtMillis: Long,
        storeHeldText: Boolean
    ): HeldNotification = HeldNotification(
        notificationKey = NotificationTextSanitizer.sanitizeKey(notificationKey),
        packageName = packageName,
        title = if (storeHeldText) NotificationTextSanitizer.sanitizeSingleLine(title, NotificationTextSanitizer.MAX_TITLE_LENGTH) else null,
        text = if (storeHeldText) NotificationTextSanitizer.sanitizeText(text, NotificationTextSanitizer.MAX_TEXT_LENGTH) else null,
        postedAtMillis = postedAtMillis
    )
}
