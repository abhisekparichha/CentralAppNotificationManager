package io.github.abhisekparichha.canm

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.db.QuietScheduleEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.data.work.DigestScheduler
import io.github.abhisekparichha.canm.core.model.AppCategory
import io.github.abhisekparichha.canm.core.model.DefaultCategories
import io.github.abhisekparichha.canm.core.model.GlobalState
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.PermissionHealth
import io.github.abhisekparichha.canm.core.model.PermissionKind
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogEntry
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import io.github.abhisekparichha.canm.core.model.QuietSchedule
import io.github.abhisekparichha.canm.core.model.QuietScheduleHelper
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.model.ThemePreference
import io.github.abhisekparichha.canm.core.platform.AppInventoryProvider
import io.github.abhisekparichha.canm.core.platform.PermissionStatusProvider
import io.github.abhisekparichha.canm.core.platform.ZenRuleController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

data class HomeCategorySummary(
    val category: AppCategory,
    val appCount: Int
)

data class HomeUiState(
    val isLoaded: Boolean = false,
    val globalState: GlobalState = GlobalState(),
    val permissionHealth: List<PermissionHealth> = emptyList(),
    val notificationsToday: Int = 0,
    val heldToday: Int = 0,
    val noisyCount: Int = 0,
    val totalControlledApps: Int = 0,
    val blockedAppsCount: Int = 0,
    val digestAppsCount: Int = 0,
    val calmSetupActive: Boolean = false,
    val homeCategories: List<HomeCategorySummary> = emptyList(),
    val privacyLog: List<PrivacyLogEntry> = emptyList(),
    val dailyFocusSchedule: QuietSchedule? = null
) {
    val notificationAccessHealth: PermissionHealth?
        get() = permissionHealth.firstOrNull { it.kind == PermissionKind.NOTIFICATION_ACCESS }

    val monitoringStoppedWarning: Boolean
        get() {
            val nls = notificationAccessHealth ?: return false
            return !nls.granted || nls.listenerBound == false
        }

    val isFocusScheduleActiveNow: Boolean
        get() {
            val sched = dailyFocusSchedule ?: return false
            val now = System.currentTimeMillis()
            return now >= globalState.quietSnoozedUntilMillis &&
                QuietScheduleHelper.isActiveAt(sched, now)
        }

    val isFocusPauseEffective: Boolean
        get() = globalState.masterMode == MasterMode.BLOCK_ALL || isFocusScheduleActiveNow
}

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val database: CanmDatabase,
    private val settingsRepository: SettingsRepository,
    private val permissionStatusProvider: PermissionStatusProvider,
    private val zenRuleController: ZenRuleController,
    private val appInventoryProvider: AppInventoryProvider
) : ViewModel() {

    private val _health = MutableStateFlow(permissionStatusProvider.getAllHealth())

    private val startOfTodayMillis: Long = Instant.now()
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

    private data class AppControlData(
        val total: Int,
        val blocked: Int,
        val digest: Int,
        val calmActive: Boolean,
        val categories: List<HomeCategorySummary>
    )

    private val appControlSummary = combine(
        database.appDao().observeAll(),
        database.categoryDao().observeAll()
    ) { apps, cats ->
        val domainCats = cats.map { it.toDomain() }
            .ifEmpty { DefaultCategories.all }
            .filterNot { it.isSmart }
        val catModes = domainCats.associate { it.id to it.notifMode }
        val countsByCat = apps.groupingBy { it.categoryId }.eachCount()
        var blocked = 0
        var digest = 0
        apps.forEach { entity ->
            val app = entity.toDomain()
            val effective = if (app.notifMode != RuleMode.INHERIT) {
                app.notifMode
            } else {
                catModes[app.categoryId] ?: RuleMode.ALLOW
            }
            when (effective) {
                RuleMode.BLOCK -> blocked++
                RuleMode.DIGEST -> digest++
                RuleMode.ALLOW, RuleMode.INHERIT -> Unit
            }
        }
        val calmActive =
            catModes[DefaultCategories.EMAIL_WORK] == RuleMode.DIGEST &&
                catModes[DefaultCategories.SOCIAL_MEDIA] == RuleMode.DIGEST &&
                catModes[DefaultCategories.SHOPPING_ORDERS] == RuleMode.BLOCK &&
                catModes[DefaultCategories.GAMES] == RuleMode.BLOCK
        val summaries = domainCats
            .map { HomeCategorySummary(it, countsByCat[it.id] ?: 0) }
            .filter { it.appCount > 0 || it.category.id != DefaultCategories.OTHER }
        AppControlData(
            total = apps.size,
            blocked = blocked,
            digest = digest,
            calmActive = calmActive,
            categories = summaries
        )
    }

    val uiState: StateFlow<HomeUiState> = combine(
        settingsRepository.globalState,
        _health,
        database.notificationEventDao().observeCountSince(startOfTodayMillis),
        database.heldNotificationDao().observeCountSince(startOfTodayMillis),
        database.noiseStatsDao().observeNoisy(),
        database.privacyLogDao().observeRecent(),
        database.quietScheduleDao().observeAll(),
        appControlSummary
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val global = values[0] as GlobalState
        @Suppress("UNCHECKED_CAST")
        val health = values[1] as List<PermissionHealth>
        val notifCount = values[2] as Int
        val heldCount = values[3] as Int
        @Suppress("UNCHECKED_CAST")
        val noisy = values[4] as List<Any>
        @Suppress("UNCHECKED_CAST")
        val logEntities = values[5] as List<PrivacyLogEntity>
        @Suppress("UNCHECKED_CAST")
        val schedules = values[6] as List<QuietScheduleEntity>
        val control = values[7] as AppControlData
        val focusSchedule = schedules.firstOrNull {
            it.id == QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_ID
        }?.toDomain()
        HomeUiState(
            isLoaded = true,
            globalState = global,
            permissionHealth = health,
            notificationsToday = notifCount,
            heldToday = heldCount,
            noisyCount = noisy.size,
            totalControlledApps = control.total,
            blockedAppsCount = control.blocked,
            digestAppsCount = control.digest,
            calmSetupActive = control.calmActive,
            homeCategories = control.categories,
            privacyLog = logEntities.map { it.toDomain() },
            dailyFocusSchedule = focusSchedule
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refreshPermissions() {
        permissionStatusProvider.requestListenerRebind()
        _health.value = permissionStatusProvider.getAllHealth()
    }

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { appInventoryProvider.syncIntoDatabase(database, minIntervalMillis = 10_000L) }
        }
    }

    fun openPermissionSettings(context: Context, kind: PermissionKind) {
        val intent: Intent = permissionStatusProvider.settingsIntentFor(kind)
        runCatching { context.startActivity(intent) }
    }

    fun setMasterMode(mode: MasterMode) {
        viewModelScope.launch(Dispatchers.IO) {
            io.github.abhisekparichha.canm.core.data.work.FocusPauseResumeWorker.cancel(appContext)
            if (mode == MasterMode.ALLOW) {
                val activeSchedule = database.quietScheduleDao().getEnabled()
                    .map { it.toDomain() }
                    .firstOrNull { QuietScheduleHelper.isActiveAt(it, System.currentTimeMillis()) }
                val snoozeUntil = activeSchedule?.let {
                    QuietScheduleHelper.currentWindowEndMillis(it, System.currentTimeMillis())
                } ?: 0L
                settingsRepository.setQuietSnoozedUntilMillis(snoozeUntil)
            } else {
                settingsRepository.setQuietSnoozedUntilMillis(0L)
            }
            settingsRepository.setMasterMode(mode)
            zenRuleController.setQuietRuleActive(mode == MasterMode.BLOCK_ALL)
        }
    }

    fun setFocusPauseFor(durationMillis: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setQuietSnoozedUntilMillis(0L)
            settingsRepository.setMasterMode(MasterMode.BLOCK_ALL)
            zenRuleController.setQuietRuleActive(true)
            io.github.abhisekparichha.canm.core.data.work.FocusPauseResumeWorker.schedule(
                appContext,
                durationMillis
            )
        }
    }

    fun saveDailyFocusSchedule(startMinutes: Int, endMinutes: Int, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val entity = QuietScheduleEntity(
                id = QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_ID,
                name = QuietScheduleHelper.DEFAULT_FOCUS_SCHEDULE_NAME,
                daysCsv = QuietScheduleHelper.ALL_DAYS.joinToString(","),
                startMinutesOfDay = startMinutes.coerceIn(0, 24 * 60 - 1),
                endMinutesOfDay = endMinutes.coerceIn(0, 24 * 60 - 1),
                allowedCategoriesCsv = DefaultCategories.PROTECTED_CATEGORY_IDS.joinToString(","),
                allowedPackagesCsv = "",
                enabled = enabled,
                grayscaleEnabled = false,
                dimWallpaperEnabled = false,
                zenRuleId = null
            )
            database.quietScheduleDao().upsert(entity)
            settingsRepository.setQuietSnoozedUntilMillis(0L)
        }
    }

    fun setDigestEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setDigestEnabled(enabled)
            if (enabled) {
                DigestScheduler.scheduleNext(appContext)
            } else {
                DigestScheduler.cancel(appContext)
            }
        }
    }

    fun setThemePreference(pref: ThemePreference) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setThemePreference(pref)
        }
    }

    fun setStoreHeldText(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setStoreHeldText(enabled)
        }
    }

    fun setWeeklyInsight(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setWeeklyInsightEnabled(enabled)
        }
    }

    fun setAllowChatsDuringFocusPause(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setAllowChatsDuringFocusPause(enabled)
        }
    }

    fun setCalmSetupEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val catDao = database.categoryDao()
            if (enabled) {
                catDao.updateMode(DefaultCategories.EMAIL_WORK, RuleMode.DIGEST.name)
                catDao.updateMode(DefaultCategories.SOCIAL_MEDIA, RuleMode.DIGEST.name)
                catDao.updateMode(DefaultCategories.SHOPPING_ORDERS, RuleMode.BLOCK.name)
                catDao.updateMode(DefaultCategories.GAMES, RuleMode.BLOCK.name)
            } else {
                catDao.updateMode(DefaultCategories.EMAIL_WORK, RuleMode.ALLOW.name)
                catDao.updateMode(DefaultCategories.SOCIAL_MEDIA, RuleMode.ALLOW.name)
                catDao.updateMode(DefaultCategories.SHOPPING_ORDERS, RuleMode.ALLOW.name)
                catDao.updateMode(DefaultCategories.GAMES, RuleMode.ALLOW.name)
            }
        }
    }

    fun setCategoryRule(categoryId: String, mode: RuleMode) {
        viewModelScope.launch(Dispatchers.IO) {
            database.categoryDao().updateMode(categoryId, mode.name)
        }
    }

    fun dismissOnboarding() {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setOnboardingDismissed(true)
        }
    }

    fun deleteAllData() {
        viewModelScope.launch(Dispatchers.IO) {
            io.github.abhisekparichha.canm.core.data.work.FocusPauseResumeWorker.cancel(appContext)
            zenRuleController.removeOwnedRule()
            DigestScheduler.cancel(appContext)
            database.notificationEventDao().deleteAll()
            database.heldNotificationDao().deleteAll()
            database.noiseStatsDao().deleteAllAppStats()
            database.noiseStatsDao().deleteAllChannelStats()
            database.dailyStatDao().deleteAll()
            database.usageSessionDao().deleteAll()
            database.nudgeEventDao().deleteAll()
            database.quietScheduleDao().deleteAll()
            database.trackingGapDao().deleteAll()
            database.privacyLogDao().deleteAll()
            settingsRepository.clearAll()
            database.privacyLogDao().insert(
                PrivacyLogEntity(
                    timestampMillis = System.currentTimeMillis(),
                    action = PrivacyAction.DATA_DELETED.name,
                    appLabel = null,
                    detail = "All stored data deleted by user · ${PrivacyLogFormatter.networkAuditDetail()}"
                )
            )
        }
    }
}
