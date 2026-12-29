package io.github.abhisekparichha.canm

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abhisekparichha.canm.core.data.db.CanmDatabase
import io.github.abhisekparichha.canm.core.data.db.PrivacyLogEntity
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.data.work.DigestScheduler
import io.github.abhisekparichha.canm.core.model.GlobalState
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.PermissionHealth
import io.github.abhisekparichha.canm.core.model.PermissionKind
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogEntry
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import io.github.abhisekparichha.canm.core.model.ThemePreference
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

data class HomeUiState(
    val isLoaded: Boolean = false,
    val globalState: GlobalState = GlobalState(),
    val permissionHealth: List<PermissionHealth> = emptyList(),
    val notificationsToday: Int = 0,
    val heldToday: Int = 0,
    val noisyCount: Int = 0,
    val privacyLog: List<PrivacyLogEntry> = emptyList()
) {
    val notificationAccessHealth: PermissionHealth?
        get() = permissionHealth.firstOrNull { it.kind == PermissionKind.NOTIFICATION_ACCESS }

    val monitoringStoppedWarning: Boolean
        get() {
            val nls = notificationAccessHealth ?: return false
            return !nls.granted || nls.listenerBound == false
        }
}

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val database: CanmDatabase,
    private val settingsRepository: SettingsRepository,
    private val permissionStatusProvider: PermissionStatusProvider,
    private val zenRuleController: ZenRuleController
) : ViewModel() {

    private val _health = MutableStateFlow(permissionStatusProvider.getAllHealth())

    private val startOfTodayMillis: Long = Instant.now()
        .atZone(ZoneId.systemDefault())
        .toLocalDate()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

    val uiState: StateFlow<HomeUiState> = combine(
        settingsRepository.globalState,
        _health,
        database.notificationEventDao().observeCountSince(startOfTodayMillis),
        database.heldNotificationDao().observeCountSince(startOfTodayMillis),
        database.noiseStatsDao().observeNoisy(),
        database.privacyLogDao().observeRecent()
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
        HomeUiState(
            isLoaded = true,
            globalState = global,
            permissionHealth = health,
            notificationsToday = notifCount,
            heldToday = heldCount,
            noisyCount = noisy.size,
            privacyLog = logEntities.map { it.toDomain() }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun refreshPermissions() {
        permissionStatusProvider.requestListenerRebind()
        _health.value = permissionStatusProvider.getAllHealth()
    }

    fun openPermissionSettings(context: Context, kind: PermissionKind) {
        val intent: Intent = permissionStatusProvider.settingsIntentFor(kind)
        runCatching { context.startActivity(intent) }
    }

    fun setMasterMode(mode: MasterMode) {
        viewModelScope.launch(Dispatchers.IO) {
            io.github.abhisekparichha.canm.core.data.work.FocusPauseResumeWorker.cancel(appContext)
            settingsRepository.setMasterMode(mode)
            zenRuleController.setQuietRuleActive(mode == MasterMode.BLOCK_ALL)
        }
    }

    fun setFocusPauseFor(durationMillis: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setMasterMode(MasterMode.BLOCK_ALL)
            zenRuleController.setQuietRuleActive(true)
            io.github.abhisekparichha.canm.core.data.work.FocusPauseResumeWorker.schedule(
                appContext,
                durationMillis
            )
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
