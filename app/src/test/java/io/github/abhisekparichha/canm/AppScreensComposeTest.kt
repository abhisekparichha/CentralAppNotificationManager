package io.github.abhisekparichha.canm

import androidx.compose.ui.test.junit4.createComposeRule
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
    fun `HomeScreen displays independent-filter positioning, proof chips, paused banner, and SMS and messenger promise`() {
        var fixedPerm: PermissionKind? = null
        var openedHeld = false
        var openedNoisy = false
        var openedWhat = false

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
                    onOpenNoisy = { openedNoisy = true },
                    onOpenHeld = { openedHeld = true },
                    onOpenWhatCanSee = { openedWhat = true },
                    onOpenPrivacyLog = {},
                    onFixPermission = { fixedPerm = it }
                )
            }
        }

        composeRule.onNodeWithText("An independent filter over your apps' push alerts.").assertExists()
        composeRule.onNodeWithText("No internet access").performClick()
        assertTrue(openedWhat)

        composeRule.onNodeWithText("Notification filtering is paused").assertExists()
        composeRule.onNodeWithText("Turn it on").performClick()
        assertEquals(PermissionKind.NOTIFICATION_ACCESS, fixedPerm)

        composeRule.onNodeWithText("42").performClick()
        assertTrue(openedHeld)

        composeRule.onNodeWithText("Calls, alarms, SMS/OTPs, and messengers still get through. Your app settings stay unchanged.").assertExists()
        composeRule.onNodeWithText("Noisy apps (3)").performScrollTo().performClick()
        assertTrue(openedNoisy)
    }

    @Test
    fun `WhatAppCanSeeScreen shows unbound status and requires confirmation before deleting data`() {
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

        composeRule.onNodeWithText("Allowed — paused by Android").assertExists()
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
    fun `SettingsScreen surfaces POST_NOTIFICATIONS prompt when digests are on without permission`() {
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
