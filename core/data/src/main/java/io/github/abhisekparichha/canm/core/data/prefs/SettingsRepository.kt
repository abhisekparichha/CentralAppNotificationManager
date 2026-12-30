package io.github.abhisekparichha.canm.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.abhisekparichha.canm.core.model.DigestSummaryFormatter
import io.github.abhisekparichha.canm.core.model.GlobalState
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.model.ThemePreference
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.canmDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "canm_settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

@Singleton
class SettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val MASTER_MODE = stringPreferencesKey("master_mode")
        val ALWAYS_ALLOW = stringSetPreferencesKey("always_allow_packages")
        val NOISY_MODE = stringPreferencesKey("noisy_mode")
        val AUTO_DIGEST_NOISY = booleanPreferencesKey("auto_digest_noisy")
        val STORE_HELD_TEXT = booleanPreferencesKey("store_held_text")
        val DIGEST_ENABLED = booleanPreferencesKey("digest_enabled")
        val DIGEST_TIMES_CSV = stringPreferencesKey("digest_times_csv")
        val LAST_DIGEST_AT_MILLIS = longPreferencesKey("last_digest_at_millis")
        val LAST_USAGE_SYNC_AT_MILLIS = longPreferencesKey("last_usage_sync_at_millis")
        val WEEKLY_INSIGHT = booleanPreferencesKey("weekly_insight_enabled")
        val THEME_PREF = stringPreferencesKey("theme_preference")
        val ONBOARDING_DISMISSED = booleanPreferencesKey("onboarding_dismissed")
        val QUIET_SNOOZED_UNTIL_MILLIS = longPreferencesKey("quiet_snoozed_until_millis")
        val ALLOW_CHATS_DURING_FOCUS_PAUSE = booleanPreferencesKey("allow_chats_during_focus_pause")
    }

    val globalState: Flow<GlobalState> = context.canmDataStore.data.map { prefs ->
        val digestTimes = prefs[Keys.DIGEST_TIMES_CSV]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.filter { it in 0 until 24 * 60 }
            ?.takeIf { it.isNotEmpty() }
            ?: DigestSummaryFormatter.DEFAULT_DIGEST_TIMES_MINUTES

        GlobalState(
            masterMode = prefs[Keys.MASTER_MODE]?.let { runCatching { MasterMode.valueOf(it) }.getOrNull() }
                ?: MasterMode.ALLOW,
            alwaysAllowPackages = prefs[Keys.ALWAYS_ALLOW] ?: emptySet(),
            noisyMode = prefs[Keys.NOISY_MODE]?.let { runCatching { RuleMode.valueOf(it) }.getOrNull() }
                ?: RuleMode.INHERIT,
            autoDigestNoisy = prefs[Keys.AUTO_DIGEST_NOISY] ?: false,
            storeHeldText = prefs[Keys.STORE_HELD_TEXT] ?: false,
            digestEnabled = prefs[Keys.DIGEST_ENABLED] ?: true,
            digestTimesMinutes = digestTimes,
            weeklyInsightEnabled = prefs[Keys.WEEKLY_INSIGHT] ?: false,
            themePreference = prefs[Keys.THEME_PREF]?.let { runCatching { ThemePreference.valueOf(it) }.getOrNull() }
                ?: ThemePreference.SYSTEM,
            onboardingDismissed = prefs[Keys.ONBOARDING_DISMISSED] ?: false,
            quietSnoozedUntilMillis = prefs[Keys.QUIET_SNOOZED_UNTIL_MILLIS] ?: 0L,
            allowChatsDuringFocusPause = prefs[Keys.ALLOW_CHATS_DURING_FOCUS_PAUSE] ?: true,
            selfPackageName = context.packageName
        )
    }

    suspend fun getLastDigestAtMillis(): Long =
        context.canmDataStore.data.first()[Keys.LAST_DIGEST_AT_MILLIS] ?: 0L

    suspend fun setLastDigestAtMillis(timestampMillis: Long) {
        context.canmDataStore.edit { it[Keys.LAST_DIGEST_AT_MILLIS] = timestampMillis }
    }

    suspend fun getLastUsageSyncAtMillis(): Long =
        context.canmDataStore.data.first()[Keys.LAST_USAGE_SYNC_AT_MILLIS] ?: 0L

    suspend fun setLastUsageSyncAtMillis(timestampMillis: Long) {
        context.canmDataStore.edit { it[Keys.LAST_USAGE_SYNC_AT_MILLIS] = timestampMillis }
    }

    suspend fun setMasterMode(mode: MasterMode) {
        context.canmDataStore.edit { it[Keys.MASTER_MODE] = mode.name }
    }

    suspend fun setNoisyMode(mode: RuleMode) {
        context.canmDataStore.edit { it[Keys.NOISY_MODE] = mode.name }
    }

    suspend fun setStoreHeldText(enabled: Boolean) {
        context.canmDataStore.edit { it[Keys.STORE_HELD_TEXT] = enabled }
    }

    suspend fun setDigestEnabled(enabled: Boolean) {
        context.canmDataStore.edit { it[Keys.DIGEST_ENABLED] = enabled }
    }

    suspend fun setDigestTimesMinutes(times: List<Int>) {
        val csv = times.filter { it in 0 until 24 * 60 }.distinct().sorted().joinToString(",")
        context.canmDataStore.edit { it[Keys.DIGEST_TIMES_CSV] = csv }
    }

    suspend fun setWeeklyInsightEnabled(enabled: Boolean) {
        context.canmDataStore.edit { it[Keys.WEEKLY_INSIGHT] = enabled }
    }

    suspend fun setAutoDigestNoisy(enabled: Boolean) {
        context.canmDataStore.edit { it[Keys.AUTO_DIGEST_NOISY] = enabled }
    }

    suspend fun setThemePreference(preference: ThemePreference) {
        context.canmDataStore.edit { it[Keys.THEME_PREF] = preference.name }
    }

    suspend fun setOnboardingDismissed(dismissed: Boolean) {
        context.canmDataStore.edit { it[Keys.ONBOARDING_DISMISSED] = dismissed }
    }

    suspend fun setQuietSnoozedUntilMillis(timestampMillis: Long) {
        context.canmDataStore.edit { it[Keys.QUIET_SNOOZED_UNTIL_MILLIS] = timestampMillis.coerceAtLeast(0L) }
    }

    suspend fun setAllowChatsDuringFocusPause(enabled: Boolean) {
        context.canmDataStore.edit { it[Keys.ALLOW_CHATS_DURING_FOCUS_PAUSE] = enabled }
    }

    suspend fun clearAll() {
        context.canmDataStore.edit { it.clear() }
    }
}
