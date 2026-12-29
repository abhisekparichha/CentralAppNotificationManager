package io.github.abhisekparichha.canm.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getById(id: String): CategoryEntity?

    @Upsert
    suspend fun upsertAll(categories: List<CategoryEntity>)

    @Query("UPDATE categories SET notifMode = :mode WHERE id = :id")
    suspend fun updateMode(id: String, mode: String)

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int
}

@Dao
interface AppDao {
    @Query("SELECT * FROM apps ORDER BY label COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps ORDER BY label COLLATE NOCASE ASC")
    suspend fun getAll(): List<AppEntity>

    @Query("SELECT * FROM apps WHERE categoryId = :categoryId ORDER BY label COLLATE NOCASE ASC")
    fun observeByCategory(categoryId: String): Flow<List<AppEntity>>

    @Query("SELECT * FROM apps WHERE packageName = :pkg")
    suspend fun getByPackage(pkg: String): AppEntity?

    @Upsert
    suspend fun upsertAll(apps: List<AppEntity>)

    @Query("UPDATE apps SET notifMode = :mode WHERE packageName = :pkg")
    suspend fun updateMode(pkg: String, mode: String)

    @Query("UPDATE apps SET categoryId = :categoryId, source = 'USER' WHERE packageName = :pkg")
    suspend fun setUserCategory(pkg: String, categoryId: String)

    @Query("UPDATE apps SET noisyOverride = :override WHERE packageName = :pkg")
    suspend fun setNoisyOverride(pkg: String, override: String)

    @Query("DELETE FROM apps WHERE packageName = :pkg")
    suspend fun deleteByPackage(pkg: String)

    @Query("SELECT COUNT(*) FROM apps")
    suspend fun count(): Int
}

@Dao
interface NotificationEventDao {
    @Insert
    suspend fun insert(event: NotificationEventEntity): Long

    @Query("UPDATE notification_events SET removedAtMillis = :removedAt, removalReason = :reason WHERE notificationKey = :key AND removedAtMillis IS NULL")
    suspend fun markRemoved(key: String, removedAt: Long, reason: String)

    @Query("SELECT * FROM notification_events WHERE postedAtMillis >= :sinceMillis ORDER BY postedAtMillis DESC LIMIT 5000")
    suspend fun getSince(sinceMillis: Long): List<NotificationEventEntity>

    @Query("SELECT COUNT(*) FROM notification_events WHERE postedAtMillis >= :sinceMillis")
    fun observeCountSince(sinceMillis: Long): Flow<Int>

    @Query("DELETE FROM notification_events WHERE postedAtMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("SELECT COUNT(*) FROM notification_events")
    suspend fun count(): Int

    @Query("DELETE FROM notification_events")
    suspend fun deleteAll()
}

@Dao
interface NoiseStatsDao {
    @Query("SELECT * FROM app_noise_stats ORDER BY score DESC")
    fun observeAll(): Flow<List<AppNoiseStatsEntity>>

    @Query("SELECT * FROM app_noise_stats")
    suspend fun getAllAppStats(): List<AppNoiseStatsEntity>

    @Query("SELECT * FROM app_noise_stats WHERE isNoisy = 1 ORDER BY score DESC")
    fun observeNoisy(): Flow<List<AppNoiseStatsEntity>>

    @Query("SELECT * FROM app_noise_stats WHERE isProtected = 1 ORDER BY perDay DESC")
    fun observeProtected(): Flow<List<AppNoiseStatsEntity>>

    @Upsert
    suspend fun upsertAppStats(stats: List<AppNoiseStatsEntity>)

    @Upsert
    suspend fun upsertChannelStats(stats: List<ChannelNoiseStatsEntity>)

    @Query("SELECT * FROM channel_noise_stats WHERE packageName = :pkg ORDER BY score DESC")
    fun observeChannels(pkg: String): Flow<List<ChannelNoiseStatsEntity>>

    @Query("DELETE FROM app_noise_stats")
    suspend fun deleteAllAppStats()

    @Query("DELETE FROM channel_noise_stats")
    suspend fun deleteAllChannelStats()
}

@Dao
interface QuietScheduleDao {
    @Query("SELECT * FROM quiet_schedules ORDER BY name ASC")
    fun observeAll(): Flow<List<QuietScheduleEntity>>

    @Query("SELECT * FROM quiet_schedules WHERE enabled = 1")
    suspend fun getEnabled(): List<QuietScheduleEntity>

    @Upsert
    suspend fun upsert(schedule: QuietScheduleEntity)

    @Query("DELETE FROM quiet_schedules WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM quiet_schedules")
    suspend fun deleteAll()
}

@Dao
interface HeldNotificationDao {
    @Insert
    suspend fun insert(entity: HeldNotificationEntity): Long

    @Query("SELECT * FROM held_notifications WHERE postedAtMillis >= :sinceMillis ORDER BY postedAtMillis DESC LIMIT 500")
    fun observeSince(sinceMillis: Long): Flow<List<HeldNotificationEntity>>

    @Query("SELECT * FROM held_notifications WHERE postedAtMillis > :afterMillis ORDER BY postedAtMillis DESC")
    suspend fun getAfter(afterMillis: Long): List<HeldNotificationEntity>

    @Query("SELECT COUNT(*) FROM held_notifications WHERE postedAtMillis >= :sinceMillis")
    fun observeCountSince(sinceMillis: Long): Flow<Int>

    @Query("UPDATE held_notifications SET title = NULL, text = NULL, released = 1 WHERE id = :id")
    suspend fun purgeTextAndMarkReleased(id: Long)

    @Query("UPDATE held_notifications SET title = NULL, text = NULL WHERE (title IS NOT NULL OR text IS NOT NULL) AND postedAtMillis < :cutoffMillis")
    suspend fun purgeTextOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM held_notifications WHERE postedAtMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM held_notifications")
    suspend fun deleteAll()
}

@Dao
interface DailyStatDao {
    @Query(
        """
        INSERT INTO notification_daily_stats(packageName, epochDay, postedCount, blockedCount)
        VALUES(:pkg, :epochDay, :postedDelta, :blockedDelta)
        ON CONFLICT(packageName, epochDay) DO UPDATE SET
            postedCount = postedCount + :postedDelta,
            blockedCount = blockedCount + :blockedDelta
        """
    )
    suspend fun increment(pkg: String, epochDay: Long, postedDelta: Int, blockedDelta: Int)

    @Query("SELECT * FROM notification_daily_stats WHERE epochDay >= :sinceEpochDay")
    fun observeSince(sinceEpochDay: Long): Flow<List<NotificationDailyStatEntity>>

    @Query("DELETE FROM notification_daily_stats WHERE epochDay < :cutoffEpochDay")
    suspend fun deleteOlderThan(cutoffEpochDay: Long): Int

    @Query("DELETE FROM notification_daily_stats")
    suspend fun deleteAll()
}

@Dao
interface UsageSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<UsageSessionEntity>)

    @Query("SELECT * FROM usage_sessions WHERE startMillis >= :sinceMillis ORDER BY startMillis DESC")
    fun observeSince(sinceMillis: Long): Flow<List<UsageSessionEntity>>

    @Query("DELETE FROM usage_sessions WHERE startMillis >= :sinceMillis")
    suspend fun deleteStartingFrom(sinceMillis: Long): Int

    @Query("DELETE FROM usage_sessions WHERE startMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("SELECT COUNT(*) FROM usage_sessions")
    suspend fun count(): Int

    @Query("DELETE FROM usage_sessions")
    suspend fun deleteAll()
}

@Dao
interface NudgeEventDao {
    @Insert
    suspend fun insert(event: NudgeEventEntity)

    @Query("DELETE FROM nudge_events")
    suspend fun deleteAll()
}

@Dao
interface PrivacyLogDao {
    @Insert
    suspend fun insert(entry: PrivacyLogEntity)

    @Query("SELECT * FROM privacy_log ORDER BY timestampMillis DESC LIMIT 500")
    fun observeRecent(): Flow<List<PrivacyLogEntity>>

    @Query("DELETE FROM privacy_log WHERE timestampMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("DELETE FROM privacy_log")
    suspend fun deleteAll()
}

@Dao
interface TrackingGapDao {
    @Insert
    suspend fun insert(gap: TrackingGapEntity)

    @Query("SELECT * FROM tracking_gaps ORDER BY startMillis DESC LIMIT 50")
    fun observeRecent(): Flow<List<TrackingGapEntity>>

    @Query("DELETE FROM tracking_gaps")
    suspend fun deleteAll()
}
