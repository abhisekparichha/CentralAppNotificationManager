package io.github.abhisekparichha.canm.core.platform

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.HeldNotificationEntity
import io.github.abhisekparichha.canm.core.data.db.NotificationEventEntity
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.model.IncomingNotificationContext
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import io.github.abhisekparichha.canm.core.model.RemovalReason
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.model.RuleResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/**
 * Core NotificationListenerService (PLAN.md §4.2, §4.6, §8b).
 * Enforces metadata-only logging by default: title and body are never persisted
 * unless the user explicitly enables held-notification text storage.
 */
@AndroidEntryPoint
class CanmNotificationListener : NotificationListenerService() {

    @Inject lateinit var database: CanmDatabase
    @Inject lateinit var settingsRepository: SettingsRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val pkg = sbn.packageName
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        val isOngoing = sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isForegroundService = (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOnlyAlertOnce = (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
        val category = notification.category

        val ranking = Ranking()
        val hasRanking = rankingMap?.getRanking(sbn.key, ranking) == true
        val isConversation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasRanking) {
            ranking.isConversation
        } else {
            false
        }
        val isMsgOrCallStyle = category == Notification.CATEGORY_MESSAGE ||
            category == Notification.CATEGORY_CALL

        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        val offHours = hour >= 22 || hour < 7

        scope.launch {
            val globalState = settingsRepository.globalState.first()
            val app = database.appDao().getByPackage(pkg)?.toDomain()
            val cat = app?.categoryId?.let { database.categoryDao().getById(it)?.toDomain() }
            val noisyStats = database.noiseStatsDao().observeNoisy().first()
            val isNoisy = noisyStats.any { it.packageName == pkg }

            val effectiveCategory = if (isConversation && category == null) {
                Notification.CATEGORY_MESSAGE
            } else {
                category
            }
            val isBankingOrSecurity = cat?.id == io.github.abhisekparichha.canm.core.model.DefaultCategories.MONEY_SECURITY
            val decision = RuleResolver.resolve(
                notification = IncomingNotificationContext(
                    packageName = pkg,
                    notificationCategory = effectiveCategory,
                    isOngoing = isOngoing,
                    isForegroundService = isForegroundService,
                    isBankingOtpOrAlert = isBankingOrSecurity
                ),
                globalState = globalState,
                app = app,
                category = cat,
                isNoisyMember = isNoisy
            )

            // Record metadata event for noise intelligence (no title/text stored here).
            database.notificationEventDao().insert(
                NotificationEventEntity(
                    notificationKey = sbn.key,
                    packageName = pkg,
                    channelId = notification.channelId,
                    category = category,
                    isConversation = isConversation,
                    isMessagingOrCallStyle = isMsgOrCallStyle,
                    isExempt = category == Notification.CATEGORY_CALL ||
                        category == Notification.CATEGORY_MESSAGE ||
                        category == Notification.CATEGORY_ALARM ||
                        category == Notification.CATEGORY_REMINDER ||
                        category == Notification.CATEGORY_EVENT,
                    isStarredContact = false,
                    isOngoing = isOngoing || isForegroundService,
                    isGroupSummary = isGroupSummary,
                    isOnlyAlertOnceUpdate = isOnlyAlertOnce,
                    postedAtMillis = now,
                    removedAtMillis = null,
                    removalReason = null,
                    offHours = offHours
                )
            )

            val epochDay = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
            val blocked = !decision.skipped && (decision.action == RuleMode.BLOCK || decision.action == RuleMode.DIGEST)
            if (blocked) {
                cancelNotification(sbn.key)
                val extras = notification.extras
                val held = RuleResolver.buildHeldNotification(
                    notificationKey = sbn.key,
                    packageName = pkg,
                    title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
                    text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
                    postedAtMillis = now,
                    storeHeldText = globalState.storeHeldText
                )
                database.heldNotificationDao().insert(
                    HeldNotificationEntity(
                        notificationKey = held.notificationKey,
                        packageName = held.packageName,
                        title = held.title,
                        text = held.text,
                        postedAtMillis = held.postedAtMillis,
                        released = false
                    )
                )
                val label = app?.label ?: pkg
                val isDigest = decision.action == RuleMode.DIGEST
                val detail = if (isDigest) {
                    PrivacyLogFormatter.heldForDigestDetail(label, globalState.storeHeldText)
                } else {
                    PrivacyLogFormatter.blockedNotificationDetail(label, globalState.storeHeldText)
                }
                val privacyAction = if (isDigest) {
                    if (globalState.storeHeldText) PrivacyAction.HELD_NOTIFICATION_TEXT else PrivacyAction.HELD_NOTIFICATION_METADATA
                } else {
                    PrivacyAction.MUTED_NOTIFICATION
                }
                database.privacyLogDao().insert(
                    PrivacyLogEntity(
                        timestampMillis = now,
                        action = privacyAction.name,
                        appLabel = label,
                        detail = detail
                    )
                )
            }

            if (!isOngoing && !isForegroundService && !isGroupSummary) {
                database.dailyStatDao().increment(
                    pkg = pkg,
                    epochDay = epochDay,
                    postedDelta = 1,
                    blockedDelta = if (blocked) 1 else 0
                )
            }
        }
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification,
        rankingMap: RankingMap?,
        reason: Int
    ) {
        val mapped = when (reason) {
            REASON_CLICK -> RemovalReason.OPENED
            REASON_CANCEL, REASON_CANCEL_ALL -> RemovalReason.DISMISSED
            REASON_APP_CANCEL, REASON_APP_CANCEL_ALL -> RemovalReason.APP_CANCELED
            REASON_TIMEOUT -> RemovalReason.TIMEOUT
            REASON_LISTENER_CANCEL, REASON_LISTENER_CANCEL_ALL -> RemovalReason.BLOCKED
            else -> RemovalReason.OTHER
        }
        val now = System.currentTimeMillis()
        scope.launch {
            database.notificationEventDao().markRemoved(sbn.key, now, mapped.name)
        }
    }

    override fun onDestroy() {
        _isConnected.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
