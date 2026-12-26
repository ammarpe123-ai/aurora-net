package com.auroranet.app

import android.app.Application
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.auroranet.app.core.diagnostics.DiagnosticEngine
import com.auroranet.app.core.diagnostics.DiagnosticInput
import com.auroranet.app.core.model.NetworkSnapshot
import com.auroranet.app.core.model.ProbeSample
import com.auroranet.app.core.model.ThemeMode
import com.auroranet.app.core.model.Transport
import com.auroranet.app.core.optimizer.BaselineMeasurement
import com.auroranet.app.core.optimizer.DataSaverState
import com.auroranet.app.core.optimizer.OptimizerContext
import com.auroranet.app.core.optimizer.OptimizerEngine
import com.auroranet.app.core.optimizer.PrivateDnsMode
import com.auroranet.app.core.optimizer.PrivateDnsState
import com.auroranet.app.core.optimizer.ResolverProbe
import com.auroranet.app.core.optimizer.RollbackPlan
import com.auroranet.app.core.rules.StabilityClassifier
import com.auroranet.app.ui.AuroraUiState
import com.auroranet.app.ui.DiagnosticsUiState
import com.auroranet.app.ui.OptimizePhase
import com.auroranet.app.ui.OptimizeUiState
import com.auroranet.app.ui.StabilityUiState
import com.auroranet.app.ui.screens.AdvisorScreen
import com.auroranet.app.ui.screens.DashboardScreen
import com.auroranet.app.ui.screens.HealthScreen
import com.auroranet.app.ui.screens.SmartDnsScreen
import com.auroranet.app.ui.screens.OptimizeScreen
import com.auroranet.app.ui.screens.StabilityScreen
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
    fun optimizeScreenComposesBeforeTheFirstRun() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                OptimizeScreen(
                    state = AuroraUiState(),
                    onOptimize = {},
                    onApplyAction = {},
                    onVerify = {},
                    onUndo = {},
                    onProbeAgain = {},
                    onDismissOnboarding = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "optimizer title should be rendered",
            composeRule.onAllNodesWithText("Internet optimizer").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun optimizeScreenRendersPlanActionsAndVerification() {
        val context = OptimizerContext(
            apiLevel = 31,
            telephonySupported = true,
            network = NetworkSnapshot(
                timestampMillis = 1L,
                connected = true,
                transport = Transport.CELLULAR,
                vpnActive = true,
                validated = true,
                internetCapable = true,
                metered = true,
                cellularGeneration = "LTE",
            ),
            signal = null,
            signalPermissionGranted = false,
            privateDns = PrivateDnsState(PrivateDnsMode.OPPORTUNISTIC),
            dataSaver = DataSaverState.DISABLED,
            airplaneMode = false,
            baseline = BaselineMeasurement(190.0, 0.0, 2, 120.0, 0.0, 3),
            resolverProbes = listOf(
                ResolverProbe("dns.google", "google", reachable = true, rttMillis = 40.0),
            ),
        )
        val plan = OptimizerEngine.plan(context)
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                OptimizeScreen(
                    state = AuroraUiState(
                        optimize = OptimizeUiState(
                            phase = OptimizePhase.READY,
                            context = context,
                            plan = plan,
                            rollback = RollbackPlan(previous = context.privateDns, applied = true),
                        ),
                    ),
                    onOptimize = {},
                    onApplyAction = {},
                    onVerify = {},
                    onUndo = {},
                    onProbeAgain = {},
                    onDismissOnboarding = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(hasText("Use a faster Private DNS"))
        composeRule.onNodeWithText("Use a faster Private DNS").assertExists()
        composeRule.onNode(hasScrollAction())
            .performScrollToNode(
                hasText(
                    "A VPN app is active. Traffic and DNS may go through it; " +
                        "Aurora Net does not disable or bypass it.",
                ),
            )
        composeRule.onNodeWithText(
            "A VPN app is active. Traffic and DNS may go through it; " +
                "Aurora Net does not disable or bypass it.",
        ).assertExists()
    }

    @Test
    fun stabilityScreenComposesWithMeasuredWindow() {
        val samples = listOf(
            ProbeSample(index = 1, success = true, rttMillis = 60.0),
            ProbeSample(index = 2, success = true, rttMillis = 70.0),
            ProbeSample(index = 3, success = true, rttMillis = 65.0),
            ProbeSample(index = 4, success = false, error = "timeout"),
        )
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                StabilityScreen(
                    state = AuroraUiState(
                        stability = StabilityUiState(
                            running = false,
                            samples = samples,
                            assessment = StabilityClassifier.assess(samples, networkChanges = 0),
                            suggestions = emptyList(),
                            targetHost = "1.1.1.1",
                        ),
                    ),
                    onStart = {},
                    onResume = {},
                    onStop = {},
                    onOpenOptimizer = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "stability title should be rendered",
            composeRule.onAllNodesWithText("Stability monitor").fetchSemanticsNodes().isNotEmpty(),
        )
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Median round trip"))
        composeRule.onNodeWithText("Median round trip").assertExists()
    }

    @Test
    fun advisorScreenComposesWithoutMeasurement() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                AdvisorScreen(
                    state = AuroraUiState(
                        network = NetworkSnapshot(
                            timestampMillis = 1L,
                            connected = true,
                            transport = Transport.CELLULAR,
                            vpnActive = false,
                            validated = true,
                            internetCapable = true,
                            metered = true,
                        ),
                    ),
                    onRefresh = {},
                    onOpenSpeed = {},
                    onOpenStability = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "advisor title should be rendered",
            composeRule.onAllNodesWithText("Connection advisor").fetchSemanticsNodes().isNotEmpty(),
        )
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
                    onOpenStability = {},
                    onOpenAdvisor = {},
                    onOpenHealth = {},
                    onOpenSmartDns = {},
                )
            }
        }
        composeRule.waitForIdle()
        val titles = composeRule.onAllNodesWithText("Network").fetchSemanticsNodes()
        assertTrue("dashboard title should be rendered", titles.isNotEmpty())
    }

    @Test
    fun healthScreenComposesWithNoReport() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                HealthScreen(
                    state = AuroraUiState(),
                    onRun = {},
                    onCancel = {},
                    onOpenOptimizer = {},
                    onOpenStability = {},
                    onOpenSpeed = {},
                    onRequestPermission = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "health title should be rendered",
            composeRule.onAllNodesWithText("Network health").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun healthScreenComposesWithAMeasuredReport() {
        val network = NetworkSnapshot(
            timestampMillis = 1L,
            connected = true,
            transport = Transport.CELLULAR,
            vpnActive = false,
            validated = true,
            internetCapable = true,
            metered = true,
        )
        val report = DiagnosticEngine.evaluate(DiagnosticInput(network = network, signal = null))
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                HealthScreen(
                    state = AuroraUiState(diagnostics = DiagnosticsUiState(report = report)),
                    onRun = {},
                    onCancel = {},
                    onOpenOptimizer = {},
                    onOpenStability = {},
                    onOpenSpeed = {},
                    onRequestPermission = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "health report should render its score block",
            composeRule.onAllNodesWithText("Network health").fetchSemanticsNodes().isNotEmpty(),
        )
    }

    @Test
    fun smartDnsScreenComposesWithNoValidatedResolver() {
        composeRule.setContent {
            AuroraTheme(ThemeMode.DARK) {
                SmartDnsScreen(
                    state = AuroraUiState(),
                    onSelect = {},
                    onSelectAutomatic = {},
                    onConnect = {},
                    onDisconnect = {},
                    onOpenOptimizer = {},
                )
            }
        }
        composeRule.waitForIdle()
        assertTrue(
            "smart DNS title should be rendered",
            composeRule.onAllNodesWithText("Smart DNS Connect").fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
