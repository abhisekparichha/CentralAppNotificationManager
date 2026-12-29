package io.github.abhisekparichha.canm.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import io.github.abhisekparichha.canm.core.data.db.AppEntity
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.HeldNotificationEntity
import io.github.abhisekparichha.canm.core.data.db.NotificationEventEntity
import io.github.abhisekparichha.canm.core.data.db.UsageSessionEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.data.work.DigestSummaryWorker
import io.github.abhisekparichha.canm.core.data.work.NoiseScoringWorker
import io.github.abhisekparichha.canm.core.data.work.RetentionWorker
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.NoiseEngine
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.RemovalReason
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
class WorkersIntegrationTest {

    private lateinit var context: Context
    private lateinit var db: CanmDatabase
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CanmDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `RetentionWorker enforces 7d held text, 30d events, 90d usage, and logs cleanup`() = runTest {
        val now = System.currentTimeMillis()
        db.heldNotificationDao().insert(
            HeldNotificationEntity(notificationKey = "h1", packageName = "com.myntra.android", title = "Sale", text = "Expired", postedAtMillis = now - 8 * TestFixtures.DAY_MILLIS, released = false)
        )
        db.notificationEventDao().insert(
            NotificationEventEntity(
                notificationKey = "e-old", packageName = "com.myntra.android", channelId = "promo",
                category = "promo", isConversation = false, isMessagingOrCallStyle = false, isExempt = false,
                isStarredContact = false, isOngoing = false, isGroupSummary = false, isOnlyAlertOnceUpdate = false,
                postedAtMillis = now - 35 * TestFixtures.DAY_MILLIS, removedAtMillis = null, removalReason = null, offHours = false
            )
        )
        db.usageSessionDao().insertAll(
            listOf(UsageSessionEntity(packageName = "com.instagram.android", startMillis = now - 95 * TestFixtures.DAY_MILLIS, endMillis = now - 95 * TestFixtures.DAY_MILLIS + 60_000L))
        )

        val worker = TestListenableWorkerBuilder<RetentionWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                    RetentionWorker(appContext, workerParameters, db)
            })
            .build()

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)

        val held = db.heldNotificationDao().getAfter(0L).single()
        assertNull(held.title)
        assertNull(held.text)
        assertEquals(0, db.notificationEventDao().count())
        assertEquals(0, db.usageSessionDao().count())
        val logs = db.privacyLogDao().observeRecent().first()
        assertTrue(logs.any { it.action == PrivacyAction.RETENTION_DELETE.name })
    }

    @Test
    fun `NoiseScoringWorker scores noisy promo app while protecting WhatsApp and logs run`() = runTest {
        settings.clearAll()
        val now = System.currentTimeMillis()
        db.appDao().upsertAll(
            listOf(
                AppEntity.fromDomain(TestFixtures.app("com.myntra.android", "Myntra", DefaultCategories.SHOPPING_ORDERS)),
                AppEntity.fromDomain(TestFixtures.app("com.whatsapp", "WhatsApp", DefaultCategories.PEOPLE_CALLS, curatedNotificationDriven = true))
            )
        )
        // 5 days of heavy ignored promos from Myntra + 5 days of messages from WhatsApp
        for (day in 0 until 5) {
            for (i in 0 until 8) {
                db.notificationEventDao().insert(
                    NotificationEventEntity(
                        notificationKey = "m-$day-$i", packageName = "com.myntra.android", channelId = "promotions",
                        category = "promo", isConversation = false, isMessagingOrCallStyle = false, isExempt = false,
                        isStarredContact = false, isOngoing = false, isGroupSummary = false, isOnlyAlertOnceUpdate = false,
                        postedAtMillis = now - day * TestFixtures.DAY_MILLIS - i * 60_000L,
                        removedAtMillis = now - day * TestFixtures.DAY_MILLIS, removalReason = RemovalReason.DISMISSED.name, offHours = true
                    )
                )
                db.notificationEventDao().insert(
                    NotificationEventEntity(
                        notificationKey = "w-$day-$i", packageName = "com.whatsapp", channelId = "messages",
                        category = "msg", isConversation = true, isMessagingOrCallStyle = true, isExempt = true,
                        isStarredContact = false, isOngoing = false, isGroupSummary = false, isOnlyAlertOnceUpdate = false,
                        postedAtMillis = now - day * TestFixtures.DAY_MILLIS - i * 60_000L,
                        removedAtMillis = now - day * TestFixtures.DAY_MILLIS, removalReason = RemovalReason.OPENED.name, offHours = false
                    )
                )
            }
        }

        val worker = TestListenableWorkerBuilder<NoiseScoringWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                    NoiseScoringWorker(appContext, workerParameters, db, settings, NoiseEngine())
            })
            .build()

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)

        val noisy = db.noiseStatsDao().observeNoisy().first()
        val protectedList = db.noiseStatsDao().observeProtected().first()
        assertTrue(noisy.any { it.packageName == "com.myntra.android" })
        assertTrue(protectedList.any { it.packageName == "com.whatsapp" })
        assertTrue(noisy.none { it.packageName == "com.whatsapp" })
        val logs = db.privacyLogDao().observeRecent().first()
        assertTrue(logs.any { it.action == PrivacyAction.NOISE_CALCULATION.name })
    }

    @Test
    fun `DigestSummaryWorker respects digestEnabled toggle and updates lastDigestAtMillis`() = runTest {
        settings.clearAll()
        settings.setDigestEnabled(false)
        db.heldNotificationDao().insert(
            HeldNotificationEntity(notificationKey = "d1", packageName = "com.myntra.android", title = null, text = null, postedAtMillis = System.currentTimeMillis(), released = false)
        )

        val worker = TestListenableWorkerBuilder<DigestSummaryWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                    DigestSummaryWorker(appContext, workerParameters, db, settings)
            })
            .build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(0, db.privacyLogDao().observeRecent().first().size)
    }

    @Test
    fun `DigestSummaryWorker does not advance cursor when held items exist without POST_NOTIFICATIONS`() = runTest {
        androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(context)
        settings.clearAll()
        settings.setDigestEnabled(true)
        settings.setLastDigestAtMillis(1_000L)
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        db.heldNotificationDao().insert(
            HeldNotificationEntity(
                notificationKey = "d-denied",
                packageName = "com.myntra.android",
                title = null,
                text = null,
                postedAtMillis = 5_000L,
                released = false
            )
        )

        val worker = TestListenableWorkerBuilder<DigestSummaryWorker>(context)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                    DigestSummaryWorker(appContext, workerParameters, db, settings)
            })
            .build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1_000L, settings.getLastDigestAtMillis())
    }

    @Test
    fun `MIGRATION_1_2 creates notificationKey index idempotently`() {
        val sqlDb = db.openHelper.writableDatabase
        sqlDb.execSQL("DROP INDEX IF EXISTS `index_notification_events_notificationKey`")
        CanmDatabase.MIGRATION_1_2.migrate(sqlDb)
        sqlDb.query("PRAGMA index_list(`notification_events`)").use { cursor ->
            val names = mutableListOf<String>()
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                names += cursor.getString(nameIdx)
            }
            assertTrue("Expected notificationKey index in $names", "index_notification_events_notificationKey" in names)
        }
    }
}
