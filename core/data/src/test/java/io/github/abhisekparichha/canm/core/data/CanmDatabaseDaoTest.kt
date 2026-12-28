package io.github.abhisekparichha.canm.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abhisekparichha.canm.core.data.db.AppEntity
import io.github.abhisekparichha.canm.core.data.db.AppNoiseStatsEntity
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.CategoryEntity
import io.github.abhisekparichha.canm.core.data.db.HeldNotificationEntity
import io.github.abhisekparichha.canm.core.data.db.NotificationEventEntity
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.db.TrackingGapEntity
import io.github.abhisekparichha.canm.core.data.db.UsageSessionEntity
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.NoisyOverride
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.RemovalReason
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.testing.TestFixtures
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CanmDatabaseDaoTest {

    private lateinit var db: CanmDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CanmDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `category and app DAOs persist modes, user recategorization, and noisy override`() = runTest {
        db.categoryDao().upsertAll(DefaultCategories.all.map(CategoryEntity::fromDomain))
        assertEquals(DefaultCategories.all.size, db.categoryDao().count())

        db.categoryDao().updateMode(DefaultCategories.SHOPPING_ORDERS, RuleMode.DIGEST.name)
        assertEquals(RuleMode.DIGEST.name, db.categoryDao().getById(DefaultCategories.SHOPPING_ORDERS)?.notifMode)

        val myntra = TestFixtures.app()
        db.appDao().upsertAll(listOf(AppEntity.fromDomain(myntra)))
        db.appDao().updateMode(myntra.packageName, RuleMode.BLOCK.name)
        db.appDao().setNoisyOverride(myntra.packageName, NoisyOverride.NEVER.name)
        db.appDao().setUserCategory(myntra.packageName, DefaultCategories.NEWS_TOOLS)

        val stored = db.appDao().getByPackage(myntra.packageName)!!
        assertEquals(RuleMode.BLOCK.name, stored.notifMode)
        assertEquals(NoisyOverride.NEVER.name, stored.noisyOverride)
        assertEquals(DefaultCategories.NEWS_TOOLS, stored.categoryId)
        assertEquals("USER", stored.source)
    }

    @Test
    fun `notification events record removal reasons and delete expired rows`() = runTest {
        val now = TestFixtures.BASE_TIME_MILLIS
        db.notificationEventDao().insert(
            NotificationEventEntity(
                notificationKey = "k-old",
                packageName = "com.myntra.android",
                channelId = "promos",
                category = "promo",
                isConversation = false,
                isMessagingOrCallStyle = false,
                isExempt = false,
                isStarredContact = false,
                isOngoing = false,
                isGroupSummary = false,
                isOnlyAlertOnceUpdate = false,
                postedAtMillis = now - 35 * TestFixtures.DAY_MILLIS,
                removedAtMillis = null,
                removalReason = null,
                offHours = false
            )
        )
        db.notificationEventDao().insert(
            NotificationEventEntity(
                notificationKey = "k-recent",
                packageName = "com.myntra.android",
                channelId = "promos",
                category = "promo",
                isConversation = false,
                isMessagingOrCallStyle = false,
                isExempt = false,
                isStarredContact = false,
                isOngoing = false,
                isGroupSummary = false,
                isOnlyAlertOnceUpdate = false,
                postedAtMillis = now - 1000L,
                removedAtMillis = null,
                removalReason = null,
                offHours = true
            )
        )
        db.notificationEventDao().markRemoved("k-recent", now, RemovalReason.OPENED.name)
        val deleted = db.notificationEventDao().deleteOlderThan(now - 30 * TestFixtures.DAY_MILLIS)
        assertEquals(1, deleted)

        val remaining = db.notificationEventDao().getSince(0L)
        assertEquals(1, remaining.size)
        assertEquals(RemovalReason.OPENED.name, remaining.first().removalReason)
    }

    @Test
    fun `held notification DAO purges text after read and enforces age cutoffs`() = runTest {
        val now = TestFixtures.BASE_TIME_MILLIS
        val id = db.heldNotificationDao().insert(
            HeldNotificationEntity(
                notificationKey = "held-1",
                packageName = "com.myntra.android",
                title = "50% off",
                text = "Sale tonight",
                postedAtMillis = now - 2 * TestFixtures.HOUR_MILLIS,
                released = false
            )
        )
        db.heldNotificationDao().purgeTextAndMarkReleased(id)
        val updated = db.heldNotificationDao().getAfter(0L).single()
        assertNull(updated.title)
        assertNull(updated.text)
        assertTrue(updated.released)

        db.heldNotificationDao().insert(
            HeldNotificationEntity(
                notificationKey = "held-old",
                packageName = "com.flipkart.android",
                title = "Old promo",
                text = "Expired",
                postedAtMillis = now - 10 * TestFixtures.DAY_MILLIS,
                released = false
            )
        )
        val purged = db.heldNotificationDao().purgeTextOlderThan(now - 7 * TestFixtures.DAY_MILLIS)
        assertEquals(1, purged)
    }

    @Test
    fun `daily stats increment, usage sessions, noise stats, gaps, and privacy log persist correctly`() = runTest {
        db.dailyStatDao().increment("com.myntra.android", 20000L, postedDelta = 2, blockedDelta = 1)
        db.dailyStatDao().increment("com.myntra.android", 20000L, postedDelta = 3, blockedDelta = 2)
        val stat = db.dailyStatDao().observeSince(19999L).first().single()
        assertEquals(5, stat.postedCount)
        assertEquals(3, stat.blockedCount)

        db.noiseStatsDao().upsertAppStats(
            listOf(
                AppNoiseStatsEntity.fromDomain(TestFixtures.noiseStats("com.myntra.android", isNoisy = true)),
                AppNoiseStatsEntity.fromDomain(TestFixtures.noiseStats("com.whatsapp", isNoisy = false, isProtected = true, protectionReason = "Protected category"))
            )
        )
        assertEquals(1, db.noiseStatsDao().observeNoisy().first().size)
        assertEquals(1, db.noiseStatsDao().observeProtected().first().size)

        db.usageSessionDao().insertAll(
            listOf(UsageSessionEntity(packageName = "com.instagram.android", startMillis = 1000L, endMillis = 5000L))
        )
        assertEquals(1, db.usageSessionDao().count())
        db.usageSessionDao().deleteStartingFrom(500L)
        assertEquals(0, db.usageSessionDao().count())

        db.trackingGapDao().insert(TrackingGapEntity(startMillis = 10L, endMillis = 20L, reason = "NLS paused"))
        assertEquals(1, db.trackingGapDao().observeRecent().first().size)

        db.privacyLogDao().insert(
            PrivacyLogEntity(timestampMillis = 1000L, action = PrivacyAction.DATA_DELETED.name, appLabel = null, detail = "Deleted")
        )
        assertEquals(1, db.privacyLogDao().observeRecent().first().size)
    }
}
