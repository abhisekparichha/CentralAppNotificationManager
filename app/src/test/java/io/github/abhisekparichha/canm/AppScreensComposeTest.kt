package io.github.abhisekparichha.canm

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abhisekparichha.canm.core.designsystem.CanmTheme
import io.github.abhisekparichha.canm.core.model.PermissionKind
import io.github.abhisekparichha.canm.core.model.PrivacyAction
import io.github.abhisekparichha.canm.core.model.PrivacyLogEntry
import io.github.abhisekparichha.canm.core.model.PrivacyLogFormatter
import io.github.abhisekparichha.canm.core.testing.TestFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class AppScreensComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `HomeScreen satisfies REQ-1, REQ-2, and REQ-3 ACs`() {
        var fixedPerm: PermissionKind? = null
        var openedApps = false
        var openedHeld = false
        var openedNoisy = false
        var openedWhat = false
        var allowChatsToggled: Boolean? = null
        var calmToggled: Boolean? = null
        var pickedCatRule: Pair<String, io.github.abhisekparichha.canm.core.model.RuleMode>? = null
        val pauseDurations = mutableListOf<Long>()

        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(),
            permissionHealth = TestFixtures.allPermissions(notificationAccess = false, listenerBound = false),
            notificationsToday = 42,
            heldToday = 11,
            noisyCount = 3,
            totalControlledApps = 42,
            blockedAppsCount = 12,
            digestAppsCount = 8,
            calmSetupActive = false,
            homeCategories = listOf(
                HomeCategorySummary(
                    category = io.github.abhisekparichha.canm.core.model.DefaultCategories.all
                        .first { it.id == io.github.abhisekparichha.canm.core.model.DefaultCategories.SHOPPING_ORDERS },
                    appCount = 6
                )
            )
        )

        composeRule.setContent {
            CanmTheme {
                HomeScreen(
                    state = state,
                    onToggleMasterBlockAll = {},
                    onFocusPauseFor = { pauseDurations += it },
                    onToggleAllowChatsDuringFocusPause = { allowChatsToggled = it },
                    onToggleCalmSetup = { calmToggled = it },
                    onSetCategoryRule = { id, mode -> pickedCatRule = id to mode },
                    onOpenApps = { openedApps = true },
                    onOpenNoisy = { openedNoisy = true },
                    onOpenHeld = { openedHeld = true },
                    onOpenWhatCanSee = { openedWhat = true },
                    onOpenPrivacyLog = {},
                    onFixPermission = { fixedPerm = it }
                )
            }
        }

        // REQ-1: Mindspace identity + tappable Control Summary + duplicate Proof row removed
        composeRule.onNodeWithText("Your Mindspace Shield").assertExists()
        composeRule.onNodeWithText("Your quiet shield").assertExists()
        composeRule.onNodeWithText("Controlling 42 apps · 12 muted · 8 in digest").performClick()
        assertTrue(openedApps)
        composeRule.onNodeWithText("Proof, not promises").assertDoesNotExist()
        composeRule.onNodeWithText("No internet").performScrollTo().performClick()
        assertTrue(openedWhat)

        composeRule.onNodeWithText("Notification filtering is paused").performScrollTo().assertExists()
        composeRule.onNodeWithText("Turn it on").performScrollTo().performClick()
        assertEquals(PermissionKind.NOTIFICATION_ACCESS, fixedPerm)

        // REQ-2: Outcome-first Today card with explicit View silenced CTA
        composeRule.onNodeWithText("View silenced").performScrollTo().assertExists()
        composeRule.onNodeWithText("11").performScrollTo().performClick()
        assertTrue(openedHeld)
        composeRule.onNodeWithText("11 distractions blocked today.").performScrollTo().assertExists()
        composeRule.onNodeWithText("Noisy apps").performScrollTo().performClick()
        assertTrue(openedNoisy)

        // REQ-3: Focus pause ad-hoc chips + schedule + visible Exceptions chip
        composeRule.onNodeWithText("RIGHT NOW").performScrollTo().assertExists()
        composeRule.onNodeWithText("Silence everything except Calls, OTPs & chats.").performScrollTo().assertExists()
        composeRule.onNodeWithText("30m").performScrollTo().performClick()
        composeRule.onNodeWithText("1h").performScrollTo().performClick()
        composeRule.onNodeWithText("Until morning").performScrollTo().performClick()
        composeRule.onNodeWithText("Set schedule").performScrollTo().assertExists()
        assertEquals(3, pauseDurations.size)
        assertEquals(30L * 60_000L, pauseDurations[0])
        assertEquals(60L * 60_000L, pauseDurations[1])
        assertTrue(pauseDurations[2] >= 30L * 60_000L)

        composeRule.onNodeWithText("Exceptions: Calls, OTPs & chats").performScrollTo().performClick()
        composeRule.onNodeWithText("Who can reach you").assertExists()
        composeRule.onNodeWithText("Always on").assertExists()
        composeRule.onNodeWithText("Direct chats during Focus pause").assertExists()
        composeRule.onNodeWithText("Done").performClick()

        // Key CTAs: Calm setup (EVERY DAY) + Control by category on Home; Loudest apps moved to Insights
        composeRule.onNodeWithText("EVERY DAY").performScrollTo().assertExists()
        composeRule.onNodeWithText("Calm setup").performScrollTo().assertExists()
        composeRule.onNodeWithText("Control by category").performScrollTo().assertExists()
        composeRule.onNodeWithText("Shopping & orders").performScrollTo().assertExists()
        composeRule.onNodeWithText("Always allowed: Calls, OTPs & Banks.").performScrollTo().assertExists()
        composeRule.onNodeWithText("Mute").performScrollTo().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(
            io.github.abhisekparichha.canm.core.model.DefaultCategories.SHOPPING_ORDERS to
                io.github.abhisekparichha.canm.core.model.RuleMode.BLOCK,
            pickedCatRule
        )
        composeRule.onNodeWithText("Loudest apps (3)").assertDoesNotExist()
    }

    @Test
    fun `WhatAppCanSeeScreen shows SQLCipher note, unbound status, hides overlay row, and confirms delete`() {
        var deleted = false
        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(),
            permissionHealth = TestFixtures.allPermissions(notificationAccess = true, listenerBound = false)
        )

        composeRule.setContent {
            CanmTheme {
                WhatAppCanSeeScreen(
                    state = state,
                    onOpenSettings = {},
                    onOpenPrivacyLog = {},
                    onDeleteAll = { deleted = true }
                )
            }
        }

        composeRule.onNodeWithText("Proof, not promises").assertExists()
        composeRule.onNodeWithText("SQLCipher + Android Keystore", substring = true).assertExists()
        composeRule.onNodeWithText("Display over other apps").assertDoesNotExist()
        composeRule.onNodeWithText("Allowed — paused by Android").assertExists()
        composeRule.onAllNodesWithText("Manage")[0].assertExists()
        composeRule.onNodeWithText("Delete all data").performScrollTo().performClick()
        composeRule.onNodeWithText("Delete all local data?").assertExists()
        composeRule.onNodeWithText("Delete all").performClick()
        assertTrue(deleted)
    }

    @Test
    fun `PrivacyLogScreen renders plain digest and muted audit lines`() {
        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(),
            privacyLog = listOf(
                PrivacyLogEntry(1, 0L, PrivacyAction.MUTED_NOTIFICATION, "Myntra", PrivacyLogFormatter.blockedNotificationDetail("Myntra", false)),
                PrivacyLogEntry(2, 0L, PrivacyAction.HELD_NOTIFICATION_METADATA, "Swiggy", PrivacyLogFormatter.heldForDigestDetail("Swiggy", false))
            )
        )

        composeRule.setContent {
            CanmTheme {
                PrivacyLogScreen(state = state)
            }
        }

        composeRule.onNodeWithText("Tried to reach the internet — never. There is no internet permission to use.").assertExists()
        composeRule.onNodeWithText(PrivacyLogFormatter.blockedNotificationDetail("Myntra", false), substring = true).assertExists()
        composeRule.onNodeWithText(PrivacyLogFormatter.heldForDigestDetail("Swiggy", false), substring = true).assertExists()
    }

    @Test
    fun `SettingsScreen satisfies REQ-6 explicit ON OFF copy and Help & setup row`() {
        var requestedKind: PermissionKind? = null
        var openedGuide = false
        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(digestEnabled = true, storeHeldText = false),
            permissionHealth = TestFixtures.allPermissions(postNotifications = false)
        )

        composeRule.setContent {
            CanmTheme {
                SettingsScreen(
                    state = state,
                    onThemeSelected = {},
                    onToggleDigestEnabled = {},
                    onToggleStoreHeldText = {},
                    onToggleWeeklyInsight = {},
                    onOpenWhatCanSee = {},
                    onOpenPrivacyLog = {},
                    onOpenFirstLaunch = { openedGuide = true },
                    onFixPermission = { requestedKind = it }
                )
            }
        }

        composeRule.onNodeWithText("Scheduled summaries (2×/day)").assertExists()
        composeRule.onNodeWithText("On: Silences digest alerts and sends a summary", substring = true).assertExists()
        composeRule.onNodeWithText("Preview silenced messages").assertExists()
        composeRule.onNodeWithText("Off: Max privacy — saves app & time only, never message text.").assertExists()
        composeRule.onNodeWithText("Weekly summary notification").assertDoesNotExist()
        composeRule.onNodeWithText("Allow notifications to receive digests")
            .performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(PermissionKind.POST_NOTIFICATIONS, requestedKind)

        composeRule.onNodeWithText("App guide & permission setup").performScrollTo().performClick()
        assertTrue(openedGuide)
        composeRule.onNodeWithText("None").performScrollTo().assertExists()
    }

    @Test
    fun `MainActivity sanitizeExternalRoute allowlists only safe routes`() {
        assertEquals("held", MainActivity.sanitizeExternalRoute("held"))
        assertEquals(null, MainActivity.sanitizeExternalRoute("first_launch"))
        assertEquals(null, MainActivity.sanitizeExternalRoute("privacy_log"))
        assertEquals(null, MainActivity.sanitizeExternalRoute("../invalid"))
        assertEquals(null, MainActivity.sanitizeExternalRoute(null))
    }

    @Test
    fun `PrivacyLogScreen strips bidi override characters from rendered entries`() {
        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(),
            privacyLog = listOf(
                PrivacyLogEntry(1, 0L, PrivacyAction.MUTED_NOTIFICATION, "BadApp", "Muted Bad\u202EApp notification")
            )
        )
        composeRule.setContent {
            CanmTheme {
                PrivacyLogScreen(state = state)
            }
        }
        composeRule.onNodeWithText("Muted BadApp notification", substring = true).assertExists()
    }
}
