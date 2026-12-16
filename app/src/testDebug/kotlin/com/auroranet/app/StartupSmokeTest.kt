package com.auroranet.app

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.auroranet.app.core.model.ThemeMode
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.screens.DashboardScreen
import com.auroranet.app.ui.theme.AuroraTheme
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JVM smoke test: the Application wires its service locator and the dashboard composes with real
 * resources. Catches dependency, resource and composition mistakes without a device.
 *
 * Lives in the debug unit-test source set: the Compose test host activity comes from
 * debugImplementation("ui-test-manifest"), which is not merged into release builds.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class StartupSmokeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun applicationCreatesServiceLocator() {
        val app = ApplicationProvider.getApplicationContext<Application>() as AuroraApp
        assertNotNull(app.locator)
        assertNotNull(app.locator.connectivity)
        assertNotNull(app.locator.signal)
        assertNotNull(app.locator.settings)
        assertNotNull(app.locator.history)
    }

    @Test
    fun dashboardScreenComposesWithDefaultState() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                DashboardScreen(
                    state = AuroraUiState(),
                    onRefresh = {},
                    onOpenTests = {},
                    onOpenSpeed = {},
                    onOpenHistory = {},
                    onOpenInsights = {},
                )
            }
        }
        composeRule.waitForIdle()
        val titles = composeRule.onAllNodesWithText("Network").fetchSemanticsNodes()
        assertTrue("dashboard title should be rendered", titles.isNotEmpty())
    }
}
