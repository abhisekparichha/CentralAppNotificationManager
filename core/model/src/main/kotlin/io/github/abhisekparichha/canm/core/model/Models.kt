package io.github.abhisekparichha.canm.core.model

import kotlinx.serialization.Serializable

/**
 * Notification control mode at global, category, smart-group, or app level.
 */
@Serializable
enum class RuleMode {
    ALLOW,
    BLOCK,
    DIGEST,
    INHERIT
}

@Serializable
enum class MasterMode {
    ALLOW,
    BLOCK_ALL
}

@Serializable
enum class CategorySource {
    USER,
    CURATED,
    CAPABILITY,
    SYSTEM,
    KEYWORD,
    FALLBACK
}

@Serializable
enum class ProtectionMode {
    AUTO,
    PROTECTED,
    UNPROTECTED
}

@Serializable
enum class NoisyOverride {
    AUTO,
    NEVER,
    ALWAYS
}

@Serializable
enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK,
    BLACK
}

@Serializable
enum class RemovalReason {
    OPENED,
    DISMISSED,
    APP_CANCELED,
    TIMEOUT,
    BLOCKED,
    OTHER
}

@Serializable
data class AppCategory(
    val id: String,
    val name: String,
    val colorHex: Long,
    val notifMode: RuleMode = RuleMode.INHERIT,
    val sortOrder: Int = 0,
    val isFeed: Boolean = false,
    val isProtected: Boolean = false,
    val isSmart: Boolean = false
)

/**
 * Capped 7 behavior-based heuristic categories (+ hidden-unless-needed Other & smart Noisy Apps).
 * Grouped by how apps interrupt the user rather than Play Store storefront genre.
 */
object DefaultCategories {
    const val MAX_CORE_CATEGORIES = 7

    const val PEOPLE_CALLS = "people_calls"
    const val MONEY_SECURITY = "money_security"
    const val EMAIL_WORK = "email_work"
    const val SHOPPING_ORDERS = "shopping_orders"
    const val SOCIAL_MEDIA = "social_media"
    const val GAMES = "games"
    const val NEWS_TOOLS = "news_tools"

    const val OTHER = "other"
    const val NOISY_APPS = "noisy_apps"

    val PROTECTED_CATEGORY_IDS: Set<String> = setOf(
        PEOPLE_CALLS,
        MONEY_SECURITY
    )

    val all: List<AppCategory> = listOf(
        AppCategory(PEOPLE_CALLS, "People & calls", 0xFF1F6E8C, notifMode = RuleMode.ALLOW, sortOrder = 1, isProtected = true),
        AppCategory(MONEY_SECURITY, "Money & security", 0xFF2E6F40, notifMode = RuleMode.ALLOW, sortOrder = 2, isProtected = true),
        AppCategory(EMAIL_WORK, "Email & work", 0xFF3A5A8C, notifMode = RuleMode.ALLOW, sortOrder = 3),
        AppCategory(SHOPPING_ORDERS, "Shopping & orders", 0xFFB06D00, sortOrder = 4),
        AppCategory(SOCIAL_MEDIA, "Social & media", 0xFF6B4FA2, sortOrder = 5, isFeed = true),
        AppCategory(GAMES, "Games", 0xFF7A5195, sortOrder = 6),
        AppCategory(NEWS_TOOLS, "News & daily tools", 0xFF4F6D7A, sortOrder = 7),
        AppCategory(OTHER, "Other", 0xFF7D8590, sortOrder = 99),
        AppCategory(NOISY_APPS, "Noisy apps", 0xFFB54708, sortOrder = 100, isSmart = true)
    )
}

@Serializable
data class AppEntry(
    val packageName: String,
    val label: String,
    val categoryId: String,
    val source: CategorySource,
    val notifMode: RuleMode = RuleMode.INHERIT,
    val dailyLimitMin: Int? = null,
    val protection: ProtectionMode = ProtectionMode.AUTO,
    val noisyOverride: NoisyOverride = NoisyOverride.AUTO,
    val curatedNotificationDriven: Boolean = false
)

@Serializable
data class GlobalState(
    val masterMode: MasterMode = MasterMode.ALLOW,
    val alwaysAllowPackages: Set<String> = emptySet(),
    val noisyMode: RuleMode = RuleMode.INHERIT,
    val autoDigestNoisy: Boolean = false,
    val storeHeldText: Boolean = false,
    val digestEnabled: Boolean = true,
    val digestTimesMinutes: List<Int> = DigestSummaryFormatter.DEFAULT_DIGEST_TIMES_MINUTES,
    val weeklyInsightEnabled: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val onboardingDismissed: Boolean = false,
    val quietSnoozedUntilMillis: Long = 0L,
    val allowChatsDuringFocusPause: Boolean = true,
    val selfPackageName: String = "io.github.abhisekparichha.canm"
)

@Serializable
data class QuietSchedule(
    val id: String,
    val name: String,
    val daysOfWeek: Set<Int>, // ISO 1=Mon .. 7=Sun
    val startMinutesOfDay: Int,
    val endMinutesOfDay: Int,
    val allowedCategoryIds: Set<String> = setOf(
        DefaultCategories.PEOPLE_CALLS,
        DefaultCategories.MONEY_SECURITY
    ),
    val allowedPackages: Set<String> = emptySet(),
    val enabled: Boolean = true,
    val grayscaleEnabled: Boolean = false,
    val dimWallpaperEnabled: Boolean = false,
    val zenRuleId: String? = null
)

@Serializable
data class NotificationEvent(
    val id: Long = 0L,
    val packageName: String,
    val channelId: String? = null,
    val category: String? = null,
    val isConversation: Boolean = false,
    val isMessagingOrCallStyle: Boolean = false,
    val isExempt: Boolean = false,
    val isStarredContact: Boolean = false,
    val isOngoing: Boolean = false,
    val isGroupSummary: Boolean = false,
    val isOnlyAlertOnceUpdate: Boolean = false,
    val postedAtMillis: Long,
    val removedAtMillis: Long? = null,
    val removalReason: RemovalReason? = null,
    val offHours: Boolean = false
)

@Serializable
data class AppNoiseStats(
    val packageName: String,
    val windowEndMillis: Long,
    val observedDays: Int,
    val perDay: Double,
    val openRate: Double,
    val promoShare: Double,
    val offHoursShare: Double,
    val burstiness: Double,
    val score: Double,
    val isNoisy: Boolean,
    val isProtected: Boolean,
    val protectionReason: String? = null,
    val noisySinceMillis: Long? = null,
    val belowExitThresholdDays: Int = 0
)

@Serializable
data class ChannelNoiseStats(
    val packageName: String,
    val channelId: String,
    val perDay: Double,
    val openRate: Double,
    val promoShare: Double,
    val score: Double,
    val recommendMute: Boolean
)

@Serializable
data class HeldNotification(
    val id: Long = 0L,
    val notificationKey: String,
    val packageName: String,
    val title: String? = null,
    val text: String? = null,
    val postedAtMillis: Long,
    val released: Boolean = false
)

@Serializable
data class UsageSession(
    val id: Long = 0L,
    val packageName: String,
    val startMillis: Long,
    val endMillis: Long
) {
    val durationMillis: Long get() = (endMillis - startMillis).coerceAtLeast(0L)
}

@Serializable
enum class NudgeType {
    GENTLE_NOTIFICATION,
    FIRM_OVERLAY,
    MINDFUL_PAUSE
}

@Serializable
enum class NudgeResponse {
    DONE,
    SNOOZED_5_MIN,
    NOT_NOW,
    CONTINUED
}

@Serializable
data class NudgeEvent(
    val id: Long = 0L,
    val packageName: String,
    val type: NudgeType,
    val shownAtMillis: Long,
    val response: NudgeResponse? = null,
    val sessionLengthSec: Long
)

@Serializable
data class TrackingGap(
    val startMillis: Long,
    val endMillis: Long,
    val reason: String
)

@Serializable
enum class PrivacyAction {
    MUTED_NOTIFICATION,
    HELD_NOTIFICATION_METADATA,
    HELD_NOTIFICATION_TEXT,
    ALLOWED_NOTIFICATION,
    NOISE_CALCULATION,
    RETENTION_DELETE,
    DATA_EXPORTED,
    DATA_DELETED,
    NETWORK_CHECK
}

@Serializable
data class PrivacyLogEntry(
    val id: Long = 0L,
    val timestampMillis: Long,
    val action: PrivacyAction,
    val appLabel: String? = null,
    val detail: String
)

@Serializable
enum class PermissionKind {
    POST_NOTIFICATIONS,
    NOTIFICATION_ACCESS,
    USAGE_ACCESS,
    DND_ACCESS,
    OVERLAY,
    BATTERY_EXEMPTION
}

@Serializable
data class PermissionHealth(
    val kind: PermissionKind,
    val granted: Boolean,
    val listenerBound: Boolean? = null,
    val lastHealthyMillis: Long? = null
)
