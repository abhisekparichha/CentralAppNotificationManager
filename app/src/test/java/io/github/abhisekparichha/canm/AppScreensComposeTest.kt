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
    fun `HomeScreen displays quiet shield copy, proof chips, paused banner, Focus pause chips, and loudest apps`() {
        var fixedPerm: PermissionKind? = null
        var openedHeld = false
        var openedNoisy = false
        var openedWhat = false
        val pauseDurations = mutableListOf<Long>()

        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(),
            permissionHealth = TestFixtures.allPermissions(notificationAccess = false, listenerBound = false),
            notificationsToday = 42,
            heldToday = 11,
            noisyCount = 3
        )

        composeRule.setContent {
            CanmTheme {
                HomeScreen(
                    state = state,
                    onToggleMasterBlockAll = {},
                    onFocusPauseFor = { pauseDurations += it },
                    onOpenNoisy = { openedNoisy = true },
                    onOpenHeld = { openedHeld = true },
                    onOpenWhatCanSee = { openedWhat = true },
                    onOpenPrivacyLog = {},
                    onFixPermission = { fixedPerm = it }
                )
            }
        }

        composeRule.onNodeWithText("Your quiet shield").assertExists()
        composeRule.onNodeWithText("Promos & noise filtered. Calls, OTPs & chats stay live.").assertExists()
        composeRule.onNodeWithText("No internet").performClick()
        assertTrue(openedWhat)

        composeRule.onNodeWithText("Notification filtering is paused").assertExists()
        composeRule.onNodeWithText("Turn it on").performClick()
        assertEquals(PermissionKind.NOTIFICATION_ACCESS, fixedPerm)

        composeRule.onNodeWithText("11").performClick()
        assertTrue(openedHeld)

        composeRule.onNodeWithText("Silence everything except calls, OTPs & chats.").assertExists()
        composeRule.onNodeWithText("30m").performScrollTo().performClick()
        composeRule.onNodeWithText("1h").performScrollTo().performClick()
        composeRule.onNodeWithText("Until morning").performScrollTo().performClick()
        assertEquals(3, pauseDurations.size)
        assertEquals(30L * 60_000L, pauseDurations[0])
        assertEquals(60L * 60_000L, pauseDurations[1])
        assertTrue(pauseDurations[2] >= 30L * 60_000L)

        composeRule.onNodeWithText("Loudest apps (3)").performScrollTo().performClick()
        assertTrue(openedNoisy)
    }

    @Test
    fun `WhatAppCanSeeScreen shows unbound status, hides overlay row, uses Manage label, and confirms delete`() {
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
    fun `SettingsScreen surfaces POST_NOTIFICATIONS prompt and hides unwired weekly toggle`() {
        var requestedKind: PermissionKind? = null
        val state = HomeUiState(
            isLoaded = true,
            globalState = TestFixtures.globalState(digestEnabled = true),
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
                    onOpenFirstLaunch = {},
                    onFixPermission = { requestedKind = it }
                )
            }
        }

        composeRule.onNodeWithText("Calm digest (2×/day)").assertExists()
        composeRule.onNodeWithText("Weekly summary notification").assertDoesNotExist()
        composeRule.onNodeWithText("Allow notifications to receive digests")
            .performScrollTo()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(PermissionKind.POST_NOTIFICATIONS, requestedKind)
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
