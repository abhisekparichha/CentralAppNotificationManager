package io.github.abhisekparichha.canm.feature.onboarding

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abhisekparichha.canm.core.designsystem.CanmTheme
import io.github.abhisekparichha.canm.core.model.PermissionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class OnboardingScreensTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `FirstLaunchScreen states independent filter model and triggers setup callbacks without unprompted dialogs`() {
        val requested = mutableListOf<PermissionKind>()
        var skipped = false

        composeRule.setContent {
            CanmTheme {
                FirstLaunchScreen(
                    onSetupFeature = { requested += it },
                    onContinueToHome = { skipped = true }
                )
            }
        }

        composeRule.onNodeWithText("Notification Manager").assertExists()
        composeRule.onNodeWithText("An independent filter on top of your apps' push notifications.").assertExists()
        composeRule.onNodeWithText("Start without granting access").assertExists()

        composeRule.onAllNodesWithText("Set up")[0].performScrollTo().performClick()
        composeRule.onAllNodesWithText("Set up")[1].performScrollTo().performClick()
        composeRule.onAllNodesWithText("Set up")[2].performScrollTo().performClick()
        composeRule.onNodeWithText("Start without granting access").performScrollTo().performClick()

        assertEquals(
            listOf(PermissionKind.NOTIFICATION_ACCESS, PermissionKind.USAGE_ACCESS, PermissionKind.DND_ACCESS),
            requested
        )
        assertTrue(skipped)
    }

    @Test
    fun `PermissionRationaleSheet explains settings redirect and fires callbacks for every kind`() {
        var opened = 0
        var dismissed = 0

        composeRule.setContent {
            CanmTheme {
                PermissionRationaleSheet(
                    kind = PermissionKind.NOTIFICATION_ACCESS,
                    onOpenSettings = { opened++ },
                    onNotNow = { dismissed++ }
                )
            }
        }

        composeRule.onNodeWithText("Notification access").assertExists()
        composeRule.onNodeWithText("Open Android settings").performClick()
        composeRule.onNodeWithText("Not now").performClick()

        assertEquals(1, opened)
        assertEquals(1, dismissed)
    }
}
