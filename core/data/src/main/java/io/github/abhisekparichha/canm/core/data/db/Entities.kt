package io.github.abhisekparichha.canm.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.abhisekparichha.canm.core.model.AppCategory
import io.github.abhisekparichha.canm.core.model.AppEntry
import io.github.abhisekparichha.canm.core.model.AppNoiseStats
import io.github.abhisekparichha.canm.core.model.CategorySource
import io.github.abhisekparichha.canm.core.model.ChannelNoiseStats
import io.github.abhisekparichha.canm.core.model.HeldNotification
import io.github.abhisekparichha.canm.core.model.NoisyOverride
import io.github.abhisekparichha.canm.core.model.NotificationEvent
import io.github.abhisekparichha.canm.core.model.NudgeEvent
import io.github.abhisekparichha.canm.core.model.NudgeResponse
import io.github.abhisekparichha.canm.core.model.NudgeType
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogEntry
import io.github.abhisekparichha.canm.core.model.ProtectionMode
import io.github.abhisekparichha.canm.core.model.QuietSchedule
import io.github.abhisekparichha.canm.core.model.RemovalReason
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.model.TrackingGap
import io.github.abhisekparichha.canm.core.model.UsageSession

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: Long,
    val notifMode: String,
    val sortOrder: Int,
    val isFeed: Boolean,
    val isProtected: Boolean,
    val isSmart: Boolean
) {
    fun toDomain(): AppCategory = AppCategory(
        id = id,
        name = name,
        colorHex = colorHex,
        notifMode = RuleMode.valueOf(notifMode),
        sortOrder = sortOrder,
        isFeed = isFeed,
        isProtected = isProtected,
        isSmart = isSmart
    )

    companion object {
        fun fromDomain(c: AppCategory): CategoryEntity = CategoryEntity(
            id = c.id,
            name = c.name,
            colorHex = c.colorHex,
            notifMode = c.notifMode.name,
            sortOrder = c.sortOrder,
            isFeed = c.isFeed,
            isProtected = c.isProtected,
            isSmart = c.isSmart
        )
    }
}

@Entity(tableName = "apps")
data class AppEntity(
    @PrimaryKey val packageName: String,
    val label: String,
    val categoryId: String,
    val source: String,
    val notifMode: String,
    val dailyLimitMin: Int?,
    val protection: String,
    val noisyOverride: String,
    val curatedNotificationDriven: Boolean
) {
    fun toDomain(): AppEntry = AppEntry(
        packageName = packageName,
        label = label,
        categoryId = categoryId,
        source = CategorySource.valueOf(source),
        notifMode = RuleMode.valueOf(notifMode),
        dailyLimitMin = dailyLimitMin,
        protection = ProtectionMode.valueOf(protection),
        noisyOverride = NoisyOverride.valueOf(noisyOverride),
        curatedNotificationDriven = curatedNotificationDriven
    )

    companion object {
        fun fromDomain(a: AppEntry): AppEntity = AppEntity(
            packageName = a.packageName,
            label = a.label,
            categoryId = a.categoryId,
            source = a.source.name,
            notifMode = a.notifMode.name,
            dailyLimitMin = a.dailyLimitMin,
            protection = a.protection.name,
            noisyOverride = a.noisyOverride.name,
            curatedNotificationDriven = a.curatedNotificationDriven
        )
    }
}

@Entity(
    tableName = "notification_events",
    indices = [Index("packageName"), Index("postedAtMillis"), Index("notificationKey")]
)
data class NotificationEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val notificationKey: String,
    val packageName: String,
    val channelId: String?,
    val category: String?,
    val isConversation: Boolean,
    val isMessagingOrCallStyle: Boolean,
    val isExempt: Boolean,
    val isStarredContact: Boolean,
    val isOngoing: Boolean,
    val isGroupSummary: Boolean,
    val isOnlyAlertOnceUpdate: Boolean,
    val postedAtMillis: Long,
    val removedAtMillis: Long?,
    val removalReason: String?,
    val offHours: Boolean
) {
    fun toDomain(): NotificationEvent = NotificationEvent(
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
        removalReason = removalReason?.let { RemovalReason.valueOf(it) },
        offHours = offHours
    )
}

@Entity(tableName = "app_noise_stats")
data class AppNoiseStatsEntity(
    @PrimaryKey val packageName: String,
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
    val protectionReason: String?,
    val noisySinceMillis: Long?,
    val belowExitThresholdDays: Int
) {
    fun toDomain(): AppNoiseStats = AppNoiseStats(
        packageName = packageName,
        windowEndMillis = windowEndMillis,
        observedDays = observedDays,
        perDay = perDay,
        openRate = openRate,
        promoShare = promoShare,
        offHoursShare = offHoursShare,
        burstiness = burstiness,
        score = score,
        isNoisy = isNoisy,
        isProtected = isProtected,
        protectionReason = protectionReason,
        noisySinceMillis = noisySinceMillis,
        belowExitThresholdDays = belowExitThresholdDays
    )

    companion object {
        fun fromDomain(s: AppNoiseStats): AppNoiseStatsEntity = AppNoiseStatsEntity(
            packageName = s.packageName,
            windowEndMillis = s.windowEndMillis,
            observedDays = s.observedDays,
            perDay = s.perDay,
            openRate = s.openRate,
            promoShare = s.promoShare,
            offHoursShare = s.offHoursShare,
            burstiness = s.burstiness,
            score = s.score,
            isNoisy = s.isNoisy,
            isProtected = s.isProtected,
            protectionReason = s.protectionReason,
            noisySinceMillis = s.noisySinceMillis,
            belowExitThresholdDays = s.belowExitThresholdDays
        )
    }
}

@Entity(
    tableName = "channel_noise_stats",
    primaryKeys = ["packageName", "channelId"]
)
data class ChannelNoiseStatsEntity(
    val packageName: String,
    val channelId: String,
    val perDay: Double,
    val openRate: Double,
    val promoShare: Double,
    val score: Double,
    val recommendMute: Boolean
) {
    fun toDomain(): ChannelNoiseStats = ChannelNoiseStats(
        packageName = packageName,
        channelId = channelId,
        perDay = perDay,
        openRate = openRate,
        promoShare = promoShare,
        score = score,
        recommendMute = recommendMute
    )
}

@Entity(tableName = "quiet_schedules")
data class QuietScheduleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val daysCsv: String,
    val startMinutesOfDay: Int,
    val endMinutesOfDay: Int,
    val allowedCategoriesCsv: String,
    val allowedPackagesCsv: String,
    val enabled: Boolean,
    val grayscaleEnabled: Boolean,
    val dimWallpaperEnabled: Boolean,
    val zenRuleId: String?
) {
    fun toDomain(): QuietSchedule = QuietSchedule(
        id = id,
        name = name,
        daysOfWeek = daysCsv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet(),
        startMinutesOfDay = startMinutesOfDay,
        endMinutesOfDay = endMinutesOfDay,
        allowedCategoryIds = allowedCategoriesCsv.split(",").filter { it.isNotBlank() }.toSet(),
        allowedPackages = allowedPackagesCsv.split(",").filter { it.isNotBlank() }.toSet(),
        enabled = enabled,
        grayscaleEnabled = grayscaleEnabled,
        dimWallpaperEnabled = dimWallpaperEnabled,
        zenRuleId = zenRuleId
    )
}

@Entity(
    tableName = "held_notifications",
    indices = [Index("postedAtMillis"), Index("packageName")]
)
data class HeldNotificationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val notificationKey: String,
    val packageName: String,
    val title: String?,
    val text: String?,
    val postedAtMillis: Long,
    val released: Boolean
) {
    fun toDomain(): HeldNotification = HeldNotification(
        id = id,
        notificationKey = notificationKey,
        packageName = packageName,
        title = title,
        text = text,
        postedAtMillis = postedAtMillis,
        released = released
    )
}

@Entity(
    tableName = "notification_daily_stats",
    primaryKeys = ["packageName", "epochDay"]
)
data class NotificationDailyStatEntity(
    val packageName: String,
    val epochDay: Long,
    val postedCount: Int,
    val blockedCount: Int
)

@Entity(
    tableName = "usage_sessions",
    indices = [Index("packageName"), Index("startMillis")]
)
data class UsageSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val startMillis: Long,
    val endMillis: Long
) {
    fun toDomain(): UsageSession = UsageSession(
        id = id,
        packageName = packageName,
        startMillis = startMillis,
        endMillis = endMillis
    )
}

@Entity(
    tableName = "nudge_events",
    indices = [Index("shownAtMillis")]
)
data class NudgeEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val packageName: String,
    val type: String,
    val shownAtMillis: Long,
    val response: String?,
    val sessionLengthSec: Long
) {
    fun toDomain(): NudgeEvent = NudgeEvent(
        id = id,
        packageName = packageName,
        type = NudgeType.valueOf(type),
        shownAtMillis = shownAtMillis,
        response = response?.let { NudgeResponse.valueOf(it) },
        sessionLengthSec = sessionLengthSec
    )
}

@Entity(
    tableName = "privacy_log",
    indices = [Index("timestampMillis")]
)
data class PrivacyLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestampMillis: Long,
    val action: String,
    val appLabel: String?,
    val detail: String
) {
    fun toDomain(): PrivacyLogEntry = PrivacyLogEntry(
        id = id,
        timestampMillis = timestampMillis,
        action = PrivacyAction.valueOf(action),
        appLabel = appLabel,
        detail = detail
    )
}

@Entity(tableName = "tracking_gaps")
data class TrackingGapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startMillis: Long,
    val endMillis: Long,
    val reason: String
) {
    fun toDomain(): TrackingGap = TrackingGap(
        startMillis = startMillis,
        endMillis = endMillis,
        reason = reason
    )
}
