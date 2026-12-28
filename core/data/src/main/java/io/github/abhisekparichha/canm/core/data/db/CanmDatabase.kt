package io.github.abhisekparichha.canm.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CategoryEntity::class,
        AppEntity::class,
        NotificationEventEntity::class,
        AppNoiseStatsEntity::class,
        ChannelNoiseStatsEntity::class,
        QuietScheduleEntity::class,
        HeldNotificationEntity::class,
        NotificationDailyStatEntity::class,
        UsageSessionEntity::class,
        NudgeEventEntity::class,
        PrivacyLogEntity::class,
        TrackingGapEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class CanmDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun appDao(): AppDao
    abstract fun notificationEventDao(): NotificationEventDao
    abstract fun noiseStatsDao(): NoiseStatsDao
    abstract fun quietScheduleDao(): QuietScheduleDao
    abstract fun heldNotificationDao(): HeldNotificationDao
    abstract fun dailyStatDao(): DailyStatDao
    abstract fun usageSessionDao(): UsageSessionDao
    abstract fun nudgeEventDao(): NudgeEventDao
    abstract fun privacyLogDao(): PrivacyLogDao
    abstract fun trackingGapDao(): TrackingGapDao
}
