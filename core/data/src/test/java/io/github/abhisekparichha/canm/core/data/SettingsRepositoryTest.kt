package io.github.abhisekparichha.canm.core.data

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abhisekparichha.canm.core.data.prefs.SettingsRepository
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.RuleMode
import io.github.abhisekparichha.canm.core.model.ThemePreference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SettingsRepositoryTest {

    @Test
    fun `defaults enforce privacy-first posture and clearAll resets all keys`() = runTest {
        val repo = SettingsRepository(ApplicationProvider.getApplicationContext())
        repo.clearAll()

        val defaults = repo.globalState.first()
        assertEquals(MasterMode.ALLOW, defaults.masterMode)
        assertEquals(RuleMode.INHERIT, defaults.noisyMode)
        assertFalse(defaults.storeHeldText)
        assertTrue(defaults.digestEnabled)
        assertFalse(defaults.weeklyInsightEnabled)
        assertFalse(defaults.onboardingDismissed)
        assertEquals(ThemePreference.SYSTEM, defaults.themePreference)

        repo.setMasterMode(MasterMode.BLOCK_ALL)
        repo.setNoisyMode(RuleMode.DIGEST)
        repo.setStoreHeldText(true)
        repo.setDigestEnabled(false)
        repo.setWeeklyInsightEnabled(true)
        repo.setOnboardingDismissed(true)
        repo.setThemePreference(ThemePreference.BLACK)
        repo.setDigestTimesMinutes(listOf(9 * 60, 21 * 60))
        repo.setLastDigestAtMillis(12345L)
        repo.setLastUsageSyncAtMillis(67890L)

        val updated = repo.globalState.first()
        assertEquals(MasterMode.BLOCK_ALL, updated.masterMode)
        assertEquals(RuleMode.DIGEST, updated.noisyMode)
        assertTrue(updated.storeHeldText)
        assertFalse(updated.digestEnabled)
        assertTrue(updated.weeklyInsightEnabled)
        assertTrue(updated.onboardingDismissed)
        assertEquals(ThemePreference.BLACK, updated.themePreference)
        assertEquals(listOf(9 * 60, 21 * 60), updated.digestTimesMinutes)
        assertEquals(12345L, repo.getLastDigestAtMillis())
        assertEquals(67890L, repo.getLastUsageSyncAtMillis())

        repo.clearAll()
        val reset = repo.globalState.first()
        assertFalse(reset.storeHeldText)
        assertFalse(reset.onboardingDismissed)
        assertEquals(0L, repo.getLastDigestAtMillis())
    }
}
