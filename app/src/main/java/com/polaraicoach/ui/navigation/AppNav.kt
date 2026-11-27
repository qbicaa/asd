package com.polaraicoach.ui.navigation

import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.polaraicoach.ui.screens.ActivityScreen
import com.polaraicoach.ui.screens.AvailabilityScreen
import com.polaraicoach.ui.screens.CoachScreen
import com.polaraicoach.ui.screens.RecoveryScreen
import com.polaraicoach.ui.screens.ReportsScreen
import com.polaraicoach.ui.screens.SettingsScreen
import com.polaraicoach.ui.screens.SleepScreen
import com.polaraicoach.ui.screens.TodayScreen
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.vm.CoachViewModel
import com.polaraicoach.ui.vm.HealthViewModel

enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Dzisiaj", Icons.Outlined.Today),
    ACTIVITY("activity", "Aktywność", Icons.AutoMirrored.Outlined.DirectionsWalk),
    SLEEP("sleep", "Sen", Icons.Outlined.Bedtime),
    RECOVERY("recovery", "Regeneracja", Icons.Outlined.MonitorHeart),
    COACH("coach", "AI Coach", Icons.Outlined.AutoAwesome),
}

@Composable
fun AppNav(vm: HealthViewModel, coachVm: CoachViewModel) {
    val nav = rememberNavController()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val sync by vm.syncState.collectAsStateWithLifecycle()
    val log by vm.syncLog.collectAsStateWithLifecycle()
    val coach by coachVm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val ctx = LocalContext.current

    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(settings.aiMode, settings.aiConsent, settings.proxyUrl, settings.aiModel) { coachVm.refreshEngine() }

    val openAuth: (Uri) -> Unit = { uri ->
        CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(Pc.Bg.toArgb()).build())
            .build()
            .launchUrl(ctx, uri)
    }

    val back by nav.currentBackStackEntryAsState()
    val route = back?.destination?.route
    Scaffold(
        containerColor = Pc.Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (Tab.entries.any { it.route == route }) {
                NavigationBar(containerColor = Pc.Surface, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = route == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, t.label) },
                            label = { Text(t.label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Pc.Cyan, selectedTextColor = Pc.Cyan,
                                indicatorColor = Pc.Cyan.copy(alpha = 0.12f),
                                unselectedIconColor = Pc.Muted, unselectedTextColor = Pc.Muted,
                            ),
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(
            nav, startDestination = Tab.TODAY.route, modifier = Modifier.padding(pad),
            enterTransition = { fadeIn() }, exitTransition = { fadeOut() },
        ) {
            composable(Tab.TODAY.route) {
                TodayScreen(ui, connected, sync, { vm.syncNow() }, { nav.navigate("reports") }, { nav.navigate("settings") })
            }
            composable(Tab.ACTIVITY.route) { ActivityScreen(ui) }
            composable(Tab.SLEEP.route) { SleepScreen(ui) }
            composable(Tab.RECOVERY.route) { RecoveryScreen(ui) }
            composable(Tab.COACH.route) {
                CoachScreen(ui, coach, onAsk = { q -> coachVm.ask(q, ui.snapshot, ui.analyses) }, onClear = coachVm::clear)
            }
            composable("reports") { ReportsScreen(ui, coachVm) { nav.popBackStack() } }
            composable("settings") {
                SettingsScreen(vm, settings, connected, log, openAuth, { nav.navigate("availability") }) { nav.popBackStack() }
            }
            composable("availability") { AvailabilityScreen(ui) { nav.popBackStack() } }
        }
    }
}
