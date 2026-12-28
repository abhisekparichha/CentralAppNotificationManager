package io.github.abhisekparichha.canm.core.designsystem

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abhisekparichha.canm.core.model.RuleMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class RuleModeControlTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `inherited mute mode highlights Mute and exposes accurate TalkBack description`() {
        composeRule.setContent {
            CanmTheme {
                RuleModeControl(
                    label = "Myntra",
                    mode = RuleMode.INHERIT,
                    inheritedMode = RuleMode.BLOCK,
                    onModeSelected = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription("Myntra notifications, muted from category").assertExists()
        composeRule.onNodeWithText("Mute", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Mute").assertIsSelected()
    }

    @Test
    fun `clicking Allow, Digest, and Mute emits matching RuleMode`() {
        val picked = mutableListOf<RuleMode>()
        composeRule.setContent {
            CanmTheme {
                RuleModeControl(
                    label = "Swiggy",
                    mode = RuleMode.INHERIT,
                    inheritedMode = RuleMode.ALLOW,
                    onModeSelected = { picked += it }
                )
            }
        }
        // Use SemanticsActions.OnClick to avoid Robolectric 4.13 synthetic pointer-dispatch quirk.
        composeRule.onNodeWithText("Digest").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.onNodeWithText("Mute").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.onNodeWithText("Allow").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        composeRule.waitForIdle()
        assertEquals(listOf(RuleMode.DIGEST, RuleMode.BLOCK, RuleMode.ALLOW), picked)
    }
}
