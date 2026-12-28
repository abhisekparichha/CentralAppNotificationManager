package io.github.abhisekparichha.canm.core.testing

import io.github.abhisekparichha.canm.core.model.AppCategory
import io.github.abhisekparichha.canm.core.model.AppEntry
import io.github.abhisekparichha.canm.core.model.AppNoiseStats
import io.github.abhisekparichha.canm.core.model.CategorySource
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.GlobalState
import io.github.abhisekparichha.canm.core.model.HeldNotification
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.NoisyOverride
import io.github.abhisekparichha.canm.core.model.NotificationEvent
import io.github.abhisekparichha.canm.core.model.PermissionHealth
import io.github.abhisekparichha.canm.core.model.PermissionKind
import io.github.abhisekparichha.canm.core.model.ProtectionMode
import io.github.abhisekparichha.canm.core.model.QuietSchedule
import io.github.abhisekparichha.canm.core.model.RemovalReason
import io.github.abhisekparichha.canm.core.model.RuleMode

/**
 * Shared deterministic test fixtures covering all CANM requirements (PLAN.md §4.1–§4.6, §8b).
 */
object TestFixtures {
    const val BASE_TIME_MILLIS: Long = 1_766_940_000_000L // Fixed UTC timestamp for deterministic tests
    const val DAY_MILLIS: Long = 24 * 60 * 60 * 1000L
    const val HOUR_MILLIS: Long = 60 * 60 * 1000L

    val shoppingCategory = AppCategory(
        id = DefaultCategories.SHOPPING_ORDERS,
        name = "Shopping & orders",
        colorHex = 0xFFB06D00,
        notifMode = RuleMode.INHERIT,
        sortOrder = 4
    )

    val socialCategory = AppCategory(
        id = DefaultCategories.SOCIAL_MEDIA,
        name = "Social & media",
        colorHex = 0xFF6B4FA2,
        notifMode = RuleMode.INHERIT,
        sortOrder = 5,
        isFeed = true
    )

    val peopleCategory = AppCategory(
        id = DefaultCategories.PEOPLE_CALLS,
        name = "People & calls",
        colorHex = 0xFF1F6E8C,
        notifMode = RuleMode.ALLOW,
        sortOrder = 1,
        isProtected = true
    )

    val moneyCategory = AppCategory(
        id = DefaultCategories.MONEY_SECURITY,
        name = "Money & security",
        colorHex = 0xFF2E6F40,
        notifMode = RuleMode.ALLOW,
        sortOrder = 2,
        isProtected = true
    )

    fun app(
        packageName: String = "com.myntra.android",
        label: String = "Myntra",
        categoryId: String = DefaultCategories.SHOPPING_ORDERS,
        source: CategorySource = CategorySource.CURATED,
        notifMode: RuleMode = RuleMode.INHERIT,
        protection: ProtectionMode = ProtectionMode.AUTO,
        noisyOverride: NoisyOverride = NoisyOverride.AUTO,
        curatedNotificationDriven: Boolean = false
    ): AppEntry = AppEntry(
        packageName = packageName,
        label = label,
        categoryId = categoryId,
        source = source,
        notifMode = notifMode,
        protection = protection,
        noisyOverride = noisyOverride,
        curatedNotificationDriven = curatedNotificationDriven
    )

    fun notificationEvent(
        id: Long = 0L,
        packageName: String = "com.myntra.android",
        channelId: String? = "promotions",
        category: String? = "promo",
        isConversation: Boolean = false,
        isMessagingOrCallStyle: Boolean = false,
        isExempt: Boolean = false,
        isStarredContact: Boolean = false,
        isOngoing: Boolean = false,
        isGroupSummary: Boolean = false,
        isOnlyAlertOnceUpdate: Boolean = false,
        postedAtMillis: Long = BASE_TIME_MILLIS,
        removedAtMillis: Long? = null,
        removalReason: RemovalReason? = RemovalReason.DISMISSED,
        offHours: Boolean = false
    ): NotificationEvent = NotificationEvent(
        id = id,
        packageName = packageName,
        channelId = channelId,
        category = category,
        isConversation = isConversation,
        isMessagingOrCallStyle = isMessagingOrCallStyle,
        isExempt = isExempt,
        isStarredContact = isStarredContact,
        isOngoing = isOngoing,
        isGroupSummary = isGroupSummary,
        isOnlyAlertOnceUpdate = isOnlyAlertOnceUpdate,
        postedAtMillis = postedAtMillis,
        removedAtMillis = removedAtMillis,
        removalReason = removalReason,
        offHours = offHours
    )

    fun heldNotification(
        id: Long = 0L,
        key: String = "key-$id",
        packageName: String = "com.myntra.android",
        title: String? = null,
        text: String? = null,
        postedAtMillis: Long = BASE_TIME_MILLIS,
        released: Boolean = false
    ): HeldNotification = HeldNotification(
        id = id,
        notificationKey = key,
        packageName = packageName,
        title = title,
        text = text,
        postedAtMillis = postedAtMillis,
        released = released
    )

    fun noiseStats(
        packageName: String = "com.myntra.android",
        perDay: Double = 38.0,
        openRate: Double = 0.04,
        promoShare: Double = 0.91,
        offHoursShare: Double = 0.34,
        score: Double = 0.85,
        isNoisy: Boolean = true,
        isProtected: Boolean = false,
        protectionReason: String? = null,
        windowEndMillis: Long = BASE_TIME_MILLIS
    ): AppNoiseStats = AppNoiseStats(
        packageName = packageName,
        windowEndMillis = windowEndMillis,
        observedDays = 7,
        perDay = perDay,
        openRate = openRate,
        promoShare = promoShare,
        offHoursShare = offHoursShare,
        burstiness = 0.5,
        score = score,
        isNoisy = isNoisy,
        isProtected = isProtected,
        protectionReason = protectionReason
    )

    fun bedtimeSchedule(
        enabled: Boolean = true,
        allowedCategoryIds: Set<String> = setOf(
            DefaultCategories.PEOPLE_CALLS,
            DefaultCategories.MONEY_SECURITY
        ),
        allowedPackages: Set<String> = emptySet()
    ): QuietSchedule = QuietSchedule(
        id = "bedtime",
        name = "Bedtime",
        daysOfWeek = (1..7).toSet(),
        startMinutesOfDay = 23 * 60,
        endMinutesOfDay = 7 * 60,
        allowedCategoryIds = allowedCategoryIds,
        allowedPackages = allowedPackages,
        enabled = enabled
    )

    fun globalState(
        masterMode: MasterMode = MasterMode.ALLOW,
        noisyMode: RuleMode = RuleMode.INHERIT,
        storeHeldText: Boolean = false,
        digestEnabled: Boolean = true,
        onboardingDismissed: Boolean = true
    ): GlobalState = GlobalState(
        masterMode = masterMode,
        noisyMode = noisyMode,
        storeHeldText = storeHeldText,
        digestEnabled = digestEnabled,
        onboardingDismissed = onboardingDismissed
    )

    fun allPermissions(
        notificationAccess: Boolean = true,
        listenerBound: Boolean = true,
        usageAccess: Boolean = true,
        postNotifications: Boolean = true,
        dndAccess: Boolean = true,
        overlay: Boolean = false,
        batteryExempt: Boolean = false
    ): List<PermissionHealth> = listOf(
        PermissionHealth(PermissionKind.NOTIFICATION_ACCESS, notificationAccess, listenerBound),
        PermissionHealth(PermissionKind.USAGE_ACCESS, usageAccess),
        PermissionHealth(PermissionKind.DND_ACCESS, dndAccess),
        PermissionHealth(PermissionKind.POST_NOTIFICATIONS, postNotifications),
        PermissionHealth(PermissionKind.OVERLAY, overlay),
        PermissionHealth(PermissionKind.BATTERY_EXEMPTION, batteryExempt)
    )
}
