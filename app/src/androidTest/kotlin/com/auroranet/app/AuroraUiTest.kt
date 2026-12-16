package com.auroranet.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.auroranet.app.core.model.ThemeMode
import com.auroranet.app.ui.components.GlassCard
import com.auroranet.app.ui.components.StatusPill
import com.auroranet.app.ui.theme.AuroraTheme
import com.auroranet.app.ui.theme.StatusPositive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.compose.material3.Text

/**
 * Instrumentation smoke test. It runs on a device or emulator:
 * ./gradlew connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class AuroraUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun statusPillRendersItsLabel() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                StatusPill(text = "Online", color = StatusPositive)
            }
        }
        composeRule.onNodeWithText("Online").assertIsDisplayed()
    }

    @Test
    fun glassCardRendersContent() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.LIGHT) {
                GlassCard {
                    Text("Aurora")
                }
            }
        }
        composeRule.onNodeWithText("Aurora").assertIsDisplayed()
    }
}
