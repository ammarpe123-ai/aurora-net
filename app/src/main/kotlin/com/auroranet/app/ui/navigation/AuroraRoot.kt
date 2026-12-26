package com.auroranet.app.ui.navigation

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.auroranet.app.R
import com.auroranet.app.core.optimizer.SettingTarget
import com.auroranet.app.data.optimizer.SettingIntents
import com.auroranet.app.ui.AuroraViewModel
import com.auroranet.app.ui.components.AuroraBackground
import com.auroranet.app.ui.messageText
import com.auroranet.app.ui.screens.AdvisorScreen
import com.auroranet.app.ui.screens.DashboardScreen
import com.auroranet.app.ui.screens.DiagnosticsScreen
import com.auroranet.app.ui.screens.HealthScreen
import com.auroranet.app.ui.screens.HistoryScreen
import com.auroranet.app.ui.screens.InsightsScreen
import com.auroranet.app.ui.screens.OptimizeScreen
import com.auroranet.app.ui.screens.SettingsScreen
import com.auroranet.app.ui.screens.SignalScreen
import com.auroranet.app.ui.screens.SmartDnsScreen
import com.auroranet.app.ui.screens.SpeedTestScreen
import com.auroranet.app.ui.screens.StabilityScreen
import com.auroranet.app.ui.theme.isAuroraDark

object Routes {
    const val OPTIMIZE = "optimize"
    const val DASHBOARD = "dashboard"
    const val SIGNAL = "signal"
    const val TESTS = "tests"
    const val INSIGHTS = "insights"
    const val SETTINGS = "settings"
    const val SPEED = "speed"
    const val HISTORY = "history"
    const val STABILITY = "stability"
    const val ADVISOR = "advisor"
    const val HEALTH = "health"
    const val SMART_DNS = "smart_dns"
}

private data class BottomItem(val route: String, val labelRes: Int, val icon: ImageVector)

private val bottomItems = listOf(
    BottomItem(Routes.OPTIMIZE, R.string.tab_optimize, Icons.Rounded.Bolt),
    BottomItem(Routes.DASHBOARD, R.string.tab_dashboard, Icons.Rounded.SpaceDashboard),
    BottomItem(Routes.SIGNAL, R.string.tab_signal, Icons.Rounded.SignalCellularAlt),
    BottomItem(Routes.TESTS, R.string.tab_tests, Icons.Rounded.Science),
    BottomItem(Routes.SETTINGS, R.string.tab_settings, Icons.Rounded.Settings),
)

@Composable
fun AuroraRoot(viewModel: AuroraViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.OPTIMIZE
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.onPhonePermissionResult(granted) }

    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result -> viewModel.onSmartDnsConsentResult(result.resultCode == Activity.RESULT_OK) }

    val snackbarMessage = state.message?.let { messageText(it) }
    LaunchedEffect(state.message) {
        if (snackbarMessage != null) {
            snackbarHostState.showSnackbar(snackbarMessage)
            viewModel.consumeMessage()
        }
    }

    val optimizerMessage = state.optimize.message?.let { messageText(it) }
    LaunchedEffect(state.optimize.message) {
        if (optimizerMessage != null) {
            snackbarHostState.showSnackbar(optimizerMessage)
            viewModel.consumeOptimizerMessage()
        }
    }

    LifecycleResumeEffect(Unit) {
        viewModel.onOptimizerResumed()
        onPauseOrDispose { }
    }

    val darkTheme = isAuroraDark()
    val view = LocalView.current
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !darkTheme
        controller.isAppearanceLightNavigationBars = !darkTheme
    }

    AuroraBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                AuroraBottomBar(currentRoute) { route -> navController.navigateTopLevel(route) }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.OPTIMIZE,
                modifier = Modifier.padding(padding),
            ) {
                composable(Routes.OPTIMIZE) {
                    OptimizeScreen(
                        state = state,
                        onOptimize = { viewModel.runOptimizer() },
                        onApplyAction = { action ->
                            if (action.target == SettingTarget.PHONE_PERMISSION) {
                                viewModel.onSettingActionOpened(action, opened = true)
                                permissionLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                            } else {
                                val opened = SettingIntents.open(context, action.target)
                                viewModel.onSettingActionOpened(action, opened)
                            }
                        },
                        onVerify = viewModel::verifyOptimizer,
                        onUndo = {
                            val opened = SettingIntents.open(context, SettingTarget.PRIVATE_DNS)
                            viewModel.beginPrivateDnsRollback(opened)
                        },
                        onProbeAgain = { viewModel.runOptimizer(forceFreshProbes = true) },
                        onDismissOnboarding = { viewModel.updateSettings { it.copy(onboardingSeen = true) } },
                    )
                }
                composable(Routes.DASHBOARD) {
                    DashboardScreen(
                        state = state,
                        onRefresh = viewModel::refreshNetwork,
                        onOpenTests = { navController.navigate(Routes.TESTS) },
                        onOpenSpeed = { navController.navigate(Routes.SPEED) },
                        onOpenHistory = { navController.navigate(Routes.HISTORY) },
                        onOpenInsights = { navController.navigateTopLevel(Routes.INSIGHTS) },
                        onOpenStability = { navController.navigate(Routes.STABILITY) },
                        onOpenAdvisor = { navController.navigate(Routes.ADVISOR) },
                        onOpenHealth = { navController.navigate(Routes.HEALTH) },
                        onOpenSmartDns = { navController.navigate(Routes.SMART_DNS) },
                    )
                }
                composable(Routes.SIGNAL) {
                    SignalScreen(
                        state = state,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.READ_PHONE_STATE) },
                    )
                }
                composable(Routes.TESTS) {
                    DiagnosticsScreen(
                        state = state,
                        onRunLatency = { endpointId, customHost, samples ->
                            viewModel.runLatencyTest(endpointId, customHost, samples)
                        },
                        onRunDns = { hosts, perHost -> viewModel.runDnsTest(hosts, perHost) },
                        onCancel = viewModel::cancelActiveTest,
                        onOpenSpeed = { navController.navigate(Routes.SPEED) },
                        onPersistSettings = viewModel::updateSettings,
                    )
                }
                composable(Routes.SPEED) {
                    SpeedTestScreen(
                        state = state,
                        onBack = { navController.popBackStack() },
                        onRun = { download, upload, maxMb, maxSeconds, consent ->
                            viewModel.runSpeedTest(download, upload, maxMb, maxSeconds, consent)
                        },
                        onCancel = viewModel::cancelActiveTest,
                        onPersistSettings = viewModel::updateSettings,
                    )
                }
                composable(Routes.INSIGHTS) { InsightsScreen(state) }
                composable(Routes.STABILITY) {
                    StabilityScreen(
                        state = state,
                        onStart = { viewModel.startStabilityMonitor() },
                        onResume = { viewModel.startStabilityMonitor(restart = false) },
                        onStop = viewModel::stopStabilityMonitor,
                        onOpenOptimizer = { navController.navigateTopLevel(Routes.OPTIMIZE) },
                    )
                }
                composable(Routes.ADVISOR) {
                    AdvisorScreen(
                        state = state,
                        onRefresh = viewModel::refreshAdvisor,
                        onOpenSpeed = { navController.navigate(Routes.SPEED) },
                        onOpenStability = { navController.navigate(Routes.STABILITY) },
                    )
                }
                composable(Routes.HEALTH) {
                    HealthScreen(
                        state = state,
                        onRun = viewModel::runDiagnostics,
                        onCancel = viewModel::cancelDiagnostics,
                        onOpenOptimizer = { navController.navigateTopLevel(Routes.OPTIMIZE) },
                        onOpenStability = { navController.navigate(Routes.STABILITY) },
                        onOpenSpeed = { navController.navigate(Routes.SPEED) },
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.READ_PHONE_STATE) },
                    )
                }
                composable(Routes.SMART_DNS) {
                    SmartDnsScreen(
                        state = state,
                        onSelect = viewModel::selectSmartDnsResolver,
                        onSelectAutomatic = viewModel::selectSmartDnsAutomatic,
                        onConnect = {
                            val consent = viewModel.smartDnsConsentIntent()
                            if (consent == null) viewModel.startSmartDns() else vpnConsentLauncher.launch(consent)
                        },
                        onDisconnect = viewModel::stopSmartDns,
                        onOpenOptimizer = { navController.navigateTopLevel(Routes.OPTIMIZE) },
                    )
                }
                composable(Routes.HISTORY) {
                    HistoryScreen(
                        state = state,
                        onClear = viewModel::clearHistory,
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        state = state,
                        onRequestPermission = { permissionLauncher.launch(Manifest.permission.READ_PHONE_STATE) },
                        onOpenHistory = { navController.navigate(Routes.HISTORY) },
                        onPersistSettings = viewModel::updateSettings,
                        onClearHistory = viewModel::clearHistory,
                    )
                }
            }
        }
    }
}

@Composable
private fun AuroraBottomBar(currentRoute: String, onNavigate: (String) -> Unit) {
    val selectedRoute = when (currentRoute) {
        Routes.SPEED -> Routes.TESTS
        Routes.HISTORY -> Routes.SETTINGS
        Routes.STABILITY, Routes.ADVISOR, Routes.HEALTH, Routes.SMART_DNS -> Routes.DASHBOARD
        else -> currentRoute
    }
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                bottomItems.forEach { item ->
                    val selected = selectedRoute == item.route
                    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent,
                            )
                            .clickable { onNavigate(item.route) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(Routes.OPTIMIZE) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
