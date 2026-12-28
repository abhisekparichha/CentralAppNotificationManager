package io.github.abhisekparichha.canm

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end instrumentation smoke test for running on a physical Android device
 * or Android Emulator (`./gradlew connectedDebugAndroidTest`).
 */
@RunWith(AndroidJUnit4::class)
class MainActivityInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun freshLaunch_showsOnboarding_andNavigatesAllFourTabs() {
        // Fresh install lands on FirstLaunchScreen or HomeScreen if onboarding was already dismissed.
        val hasOnboarding = runCatching {
            composeRule.onNodeWithText("Start without granting access").fetchSemanticsNode()
            true
        }.getOrDefault(false)

        if (hasOnboarding) {
            composeRule.onNodeWithText("An independent filter on top of your apps' push notifications.").assertExists()
            composeRule.onNodeWithText("Start without granting access").performClick()
        }

        composeRule.onNodeWithText("Today").assertExists()
        composeRule.onNodeWithText("Apps").performClick()
        composeRule.onNodeWithText("Categories").assertExists()
        composeRule.onNodeWithText("Insights").performClick()
        composeRule.onNodeWithText("Screen time").assertExists()
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Theme").assertExists()
    }
}
