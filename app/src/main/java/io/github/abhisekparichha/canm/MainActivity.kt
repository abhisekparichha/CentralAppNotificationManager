package io.github.abhisekparichha.canm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import io.github.abhisekparichha.canm.core.designsystem.CanmTheme
import io.github.abhisekparichha.canm.core.model.MasterMode
import io.github.abhisekparichha.canm.core.model.PermissionKind
import io.github.abhisekparichha.canm.feature.apps.AppsScreen
import io.github.abhisekparichha.canm.feature.notifications.HeldInboxScreen
import io.github.abhisekparichha.canm.feature.notifications.NoisyAppsScreen
import io.github.abhisekparichha.canm.feature.onboarding.FirstLaunchScreen
import io.github.abhisekparichha.canm.feature.onboarding.PermissionRationaleSheet
import io.github.abhisekparichha.canm.feature.wellbeing.InsightsScreen

private enum class TopTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Outlined.Home),
    APPS("apps", "Apps", Icons.Outlined.Apps),
    INSIGHTS("insights", "Insights", Icons.Outlined.BarChart),
    SETTINGS("settings", "Settings", Icons.Outlined.Settings)
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var mainViewModelRef: MainViewModel? = null
    private var pendingRouteState = mutableStateOf<String?>(null)

    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingRouteState.value = sanitizeExternalRoute(
            intent?.getStringExtra(
                io.github.abhisekparichha.canm.core.data.work.DigestScheduler.EXTRA_OPEN_ROUTE
            )
        )
        setContent {
            val viewModel: MainViewModel = hiltViewModel()
            mainViewModelRef = viewModel
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val pendingRoute by pendingRouteState

            CanmTheme(themePreference = state.globalState.themePreference) {
                CanmRootApp(
                    state = state,
                    viewModel = viewModel,
                    pendingRoute = pendingRoute,
                    onPendingRouteConsumed = { pendingRouteState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRouteState.value = sanitizeExternalRoute(
            intent.getStringExtra(
                io.github.abhisekparichha.canm.core.data.work.DigestScheduler.EXTRA_OPEN_ROUTE
            )
        )
    }

    override fun onResume() {
        super.onResume()
        mainViewModelRef?.refreshPermissions()
        mainViewModelRef?.refreshInstalledApps()
    }

    companion object {
        private val ALLOWED_EXTERNAL_ROUTES: Set<String> = setOf(
            io.github.abhisekparichha.canm.core.data.work.DigestScheduler.ROUTE_HELD
        )

        /**
         * Restricts external/notification intent routes to an explicit allowlist
         * so exported MainActivity cannot crash or force-navigate to arbitrary routes.
         */
        fun sanitizeExternalRoute(rawRoute: String?): String? =
            rawRoute?.takeIf { it in ALLOWED_EXTERNAL_ROUTES }
    }
}

@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
private fun CanmRootApp(
    state: HomeUiState,
    viewModel: MainViewModel,
    pendingRoute: String?,
    onPendingRouteConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route
    var pendingRationale by remember { mutableStateOf<PermissionKind?>(null) }

    androidx.compose.runtime.LaunchedEffect(pendingRoute, state.isLoaded) {
        val safeRoute = MainActivity.sanitizeExternalRoute(pendingRoute)
        if (safeRoute != null && state.isLoaded) {
            runCatching { navController.navigate(safeRoute) { launchSingleTop = true } }
            onPendingRouteConsumed()
        } else if (pendingRoute != null) {
            onPendingRouteConsumed()
        }
    }

    val showBottomBar = currentRoute in TopTab.entries.map { it.route }

    Scaffold(
        // Deliberately NO FloatingActionButton (PLAN.md §6b c)
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(TopTab.HOME.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                if (tab == TopTab.HOME) {
                                    Icon(
                                        painter = androidx.compose.ui.res.painterResource(
                                            id = io.github.abhisekparichha.canm.core.designsystem.R.drawable.ic_zen_lotus
                                        ),
                                        contentDescription = null
                                    )
                                } else {
                                    Icon(tab.icon, contentDescription = null)
                                }
                            },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        val mod = Modifier.padding(innerPadding)
        val startDestination = if (state.globalState.onboardingDismissed) TopTab.HOME.route else "first_launch"
        if (!state.isLoaded) {
            return@Scaffold
        }
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = mod
        ) {
            composable(TopTab.HOME.route) {
                HomeScreen(
                    state = state,
                    onToggleMasterBlockAll = { blocked ->
                        viewModel.setMasterMode(if (blocked) MasterMode.BLOCK_ALL else MasterMode.ALLOW)
                    },
                    onFocusPauseFor = viewModel::setFocusPauseFor,
                    onSaveFocusSchedule = viewModel::saveDailyFocusSchedule,
                    onToggleAllowChatsDuringFocusPause = viewModel::setAllowChatsDuringFocusPause,
                    onToggleCalmSetup = viewModel::setCalmSetupEnabled,
                    onSetCategoryRule = viewModel::setCategoryRule,
                    onOpenApps = {
                        navController.navigate(TopTab.APPS.route) {
                            popUpTo(TopTab.HOME.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenNoisy = {
                        navController.navigate(TopTab.INSIGHTS.route) {
                            popUpTo(TopTab.HOME.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onOpenHeld = { navController.navigate("held") },
                    onOpenWhatCanSee = { navController.navigate("what_can_see") },
                    onOpenPrivacyLog = { navController.navigate("privacy_log") },
                    onFixPermission = { kind -> pendingRationale = kind }
                )
            }
            composable(TopTab.APPS.route) {
                AppsScreen()
            }
            composable(TopTab.INSIGHTS.route) {
                InsightsScreen(
                    onOpenWhatCanSee = { navController.navigate("what_can_see") },
                    onOpenNoisy = { navController.navigate("noisy") }
                )
            }
            composable(TopTab.SETTINGS.route) {
                SettingsScreen(
                    state = state,
                    onThemeSelected = viewModel::setThemePreference,
                    onToggleDigestEnabled = viewModel::setDigestEnabled,
                    onToggleStoreHeldText = viewModel::setStoreHeldText,
                    onToggleWeeklyInsight = viewModel::setWeeklyInsight,
                    onOpenWhatCanSee = { navController.navigate("what_can_see") },
                    onOpenPrivacyLog = { navController.navigate("privacy_log") },
                    onOpenFirstLaunch = { navController.navigate("first_launch") },
                    onFixPermission = { kind -> pendingRationale = kind }
                )
            }
            composable("noisy") {
                NoisyAppsScreen(onBack = { navController.popBackStack() })
            }
            composable("held") {
                HeldInboxScreen(onBack = { navController.popBackStack() })
            }
            composable("what_can_see") {
                WhatAppCanSeeScreen(
                    state = state,
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { kind -> viewModel.openPermissionSettings(context, kind) },
                    onOpenPrivacyLog = { navController.navigate("privacy_log") },
                    onDeleteAll = viewModel::deleteAllData
                )
            }
            composable("privacy_log") {
                PrivacyLogScreen(
                    state = state,
                    onBack = { navController.popBackStack() }
                )
            }
            composable("first_launch") {
                FirstLaunchScreen(
                    onSetupFeature = { kind -> pendingRationale = kind },
                    onContinueToHome = {
                        viewModel.dismissOnboarding()
                        navController.navigate(TopTab.HOME.route) {
                            popUpTo("first_launch") { inclusive = true }
                        }
                    }
                )
            }
        }

        val rationale = pendingRationale
        if (rationale != null) {
            androidx.compose.material3.ModalBottomSheet(
                onDismissRequest = { pendingRationale = null }
            ) {
                PermissionRationaleSheet(
                    kind = rationale,
                    onOpenSettings = {
                        pendingRationale = null
                        viewModel.dismissOnboarding()
                        viewModel.openPermissionSettings(context, rationale)
                    },
                    onNotNow = { pendingRationale = null }
                )
            }
        }
    }
}
