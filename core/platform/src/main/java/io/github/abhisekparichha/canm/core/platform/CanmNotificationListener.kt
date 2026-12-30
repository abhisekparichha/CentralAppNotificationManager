package io.github.abhisekparichha.canm.core.platform

import android.app.Notification
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.HeldNotificationEntity
import io.github.abhisekparichha.canm.core.data.db.NotificationEventEntity
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.model.CategorySource
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.IncomingNotificationContext
import io.github.abhisekparichha.canm.core.model.NotificationTextSanitizer
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import io.github.abhisekparichha.canm.core.model.ProtectionMode
import io.github.abhisekparichha.canm.core.model.RemovalReason
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.model.RuleResolver
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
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

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.w(TAG, "Unhandled error processing notification event", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    @Volatile
    private var noisyPackagesCache: Set<String> = emptySet()
    private var noisyCacheJob: Job? = null
    private val rateWindowByPackage = ConcurrentHashMap<String, Pair<Long, Int>>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        noisyCacheJob?.cancel()
        noisyCacheJob = scope.launch {
            database.noiseStatsDao().observeNoisy().collect { stats ->
                noisyPackagesCache = stats.mapTo(mutableSetOf()) { it.packageName }
            }
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        noisyCacheJob?.cancel()
        noisyCacheJob = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification, rankingMap: RankingMap?) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        val isOngoing = sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isForegroundService = (notification.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOnlyAlertOnce = (notification.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0
        val category = NotificationTextSanitizer.sanitizeSingleLine(
            notification.category,
            NotificationTextSanitizer.MAX_CATEGORY_LENGTH
        )
        val channelId = NotificationTextSanitizer.sanitizeSingleLine(
            notification.channelId,
            NotificationTextSanitizer.MAX_CHANNEL_ID_LENGTH
        )
        val sanitizedKey = NotificationTextSanitizer.sanitizeKey(sbn.key)

        val ranking = Ranking()
        val hasRanking = rankingMap?.getRanking(sbn.key, ranking) == true
        val isConversation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasRanking) {
            ranking.isConversation
        } else {
            false
        }
        val template = notification.extras?.getString(Notification.EXTRA_TEMPLATE)
        val isMessagingStyle = template == MESSAGING_STYLE_TEMPLATE
        val isCallStyle = template == CALL_STYLE_TEMPLATE
        val effectiveCategory = resolveEffectiveCategory(
            category = category,
            isConversation = isConversation,
            template = template
        )
        val isMsgOrCallStyle = effectiveCategory == Notification.CATEGORY_MESSAGE ||
            effectiveCategory == Notification.CATEGORY_CALL ||
            isMessagingStyle ||
            isCallStyle

        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        val offHours = hour >= 22 || hour < 7
        val shouldPersistLog = allowDbWriteForPackage(pkg, now)

        scope.launch {
            val globalState = settingsRepository.globalState.first()
            val app = database.appDao().getByPackage(pkg)?.toDomain()
            val cat = app?.categoryId?.let { database.categoryDao().getById(it)?.toDomain() }
            val isNoisy = pkg in noisyPackagesCache

            val isTrustedSource = isTrustedForSensitiveCategory(
                packageName = pkg,
                appProtection = app?.protection,
                categoryIsProtected = cat?.isProtected == true,
                curatedNotificationDriven = app?.curatedNotificationDriven == true,
                alwaysAllowPackages = globalState.alwaysAllowPackages
            )
            val isBankingOrSecurity = isBankingOtpEligible(
                categoryId = cat?.id,
                appSource = app?.source,
                appProtection = app?.protection,
                appMode = app?.notifMode,
                channelId = channelId,
                category = effectiveCategory
            )
            val activeQuietSchedule = if (now >= globalState.quietSnoozedUntilMillis) {
                database.quietScheduleDao().getEnabled()
                    .map { it.toDomain() }
                    .firstOrNull {
                        io.github.abhisekparichha.canm.core.model.QuietScheduleHelper.isActiveAt(it, now)
                    }
            } else {
                null
            }
            val decision = RuleResolver.resolve(
                notification = IncomingNotificationContext(
                    packageName = pkg,
                    notificationCategory = effectiveCategory,
                    isOngoing = isOngoing,
                    isForegroundService = isForegroundService,
                    isBankingOtpOrAlert = isBankingOrSecurity,
                    isTrustedCategorySource = isTrustedSource
                ),
                globalState = globalState,
                app = app,
                category = cat,
                isNoisyMember = isNoisy,
                activeQuietSchedule = activeQuietSchedule
            )

            // Record metadata event for noise intelligence (no title/text stored here).
            if (shouldPersistLog) {
                database.notificationEventDao().insert(
                    NotificationEventEntity(
                        notificationKey = sanitizedKey,
                        packageName = pkg,
                        channelId = channelId,
                        category = effectiveCategory,
                        isConversation = isConversation || isMessagingStyle,
                        isMessagingOrCallStyle = isMsgOrCallStyle,
                        isExempt = isTrustedSource && (
                            isMsgOrCallStyle ||
                                effectiveCategory == Notification.CATEGORY_ALARM ||
                                effectiveCategory == Notification.CATEGORY_REMINDER ||
                                effectiveCategory == Notification.CATEGORY_EVENT
                            ),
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
            }

            val epochDay = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toEpochDay()
            val blocked = !decision.skipped && (decision.action == RuleMode.BLOCK || decision.action == RuleMode.DIGEST)
            if (blocked) {
                runCatching { cancelNotification(sbn.key) }
                if (shouldPersistLog) {
                    val extras = notification.extras
                    val held = RuleResolver.buildHeldNotification(
                        notificationKey = sanitizedKey,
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
                    val label = NotificationTextSanitizer.sanitizeLabel(app?.label, pkg)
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
        val sanitizedKey = NotificationTextSanitizer.sanitizeKey(sbn.key)
        if (sanitizedKey.isEmpty()) return
        val now = System.currentTimeMillis()
        scope.launch {
            database.notificationEventDao().markRemoved(sanitizedKey, now, mapped.name)
        }
    }

    override fun onDestroy() {
        _isConnected.value = false
        noisyCacheJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun allowDbWriteForPackage(pkg: String, nowMillis: Long): Boolean {
        val updated = rateWindowByPackage.compute(pkg) { _, existing ->
            if (existing == null || nowMillis - existing.first >= RATE_WINDOW_MILLIS) {
                nowMillis to 1
            } else {
                existing.first to (existing.second + 1)
            }
        }
        if (rateWindowByPackage.size > MAX_TRACKED_PACKAGES) {
            rateWindowByPackage.entries.removeIf { nowMillis - it.value.first >= RATE_WINDOW_MILLIS }
        }
        return (updated?.second ?: 1) <= MAX_EVENTS_PER_WINDOW
    }

    companion object {
        private const val TAG = "CanmNotifListener"
        private const val RATE_WINDOW_MILLIS = 10_000L
        private const val MAX_EVENTS_PER_WINDOW = 30
        private const val MAX_TRACKED_PACKAGES = 256
        const val MESSAGING_STYLE_TEMPLATE = "android.app.Notification\$MessagingStyle"
        const val CALL_STYLE_TEMPLATE = "android.app.Notification\$CallStyle"
        private val PROMO_CHANNEL_REGEX = Regex("(promo|offer|deal|marketing|recommend)")
        private val PROMO_CATEGORIES = setOf("promo", "recommendation")

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        /**
         * Derives effective notification category from metadata only (no title/body text read).
         * Protects SMS/RCS/chat/call notifications even when an app omits Notification.category
         * or on Android 8–10 where Ranking.isConversation() does not exist.
         */
        fun resolveEffectiveCategory(
            category: String?,
            isConversation: Boolean,
            template: String?
        ): String? {
            if (category != null) return category
            return when {
                template == CALL_STYLE_TEMPLATE -> Notification.CATEGORY_CALL
                isConversation || template == MESSAGING_STYLE_TEMPLATE -> Notification.CATEGORY_MESSAGE
                else -> null
            }
        }

        /**
         * Determines whether a package is trusted to self-report sensitive categories
         * ("call", "alarm", "msg") for rule bypasses and noise-engine exemptions.
         */
        fun isTrustedForSensitiveCategory(
            packageName: String,
            appProtection: ProtectionMode?,
            categoryIsProtected: Boolean,
            curatedNotificationDriven: Boolean,
            alwaysAllowPackages: Set<String>
        ): Boolean {
            if (appProtection == ProtectionMode.UNPROTECTED) return false
            return packageName in alwaysAllowPackages ||
                appProtection == ProtectionMode.PROTECTED ||
                categoryIsProtected ||
                curatedNotificationDriven
        }

        /**
         * Only non-promotional notifications from verified/curated/capability-matched financial apps
         * qualify for the automatic banking OTP/security bypass.
         */
        fun isBankingOtpEligible(
            categoryId: String?,
            appSource: CategorySource?,
            appProtection: ProtectionMode?,
            appMode: RuleMode?,
            channelId: String?,
            category: String?
        ): Boolean {
            if (categoryId != DefaultCategories.MONEY_SECURITY) return false
            if (appMode == RuleMode.BLOCK || appProtection == ProtectionMode.UNPROTECTED) return false
            if (category?.lowercase() in PROMO_CATEGORIES) return false
            if (channelId != null && PROMO_CHANNEL_REGEX.containsMatchIn(channelId.lowercase())) return false
            return appProtection == ProtectionMode.PROTECTED ||
                appSource == CategorySource.CURATED ||
                appSource == CategorySource.CAPABILITY
        }
    }
}
