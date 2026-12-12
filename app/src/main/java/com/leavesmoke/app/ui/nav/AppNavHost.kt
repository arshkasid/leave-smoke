package com.leavesmoke.app.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.leavesmoke.app.buddy.BuddiesScreen
import com.leavesmoke.app.coach.CoachScreen
import com.leavesmoke.app.feature.achievements.AchievementsScreen
import com.leavesmoke.app.feature.dashboard.DashboardScreen
import com.leavesmoke.app.feature.insights.InsightsScreen
import com.leavesmoke.app.feature.journal.JournalEditorScreen
import com.leavesmoke.app.feature.journal.JournalScreen
import com.leavesmoke.app.feature.milestones.MilestonesScreen
import com.leavesmoke.app.feature.nrt.NrtScreen
import com.leavesmoke.app.feature.onboarding.OnboardingScreen
import com.leavesmoke.app.feature.resources.ResourcesScreen
import com.leavesmoke.app.feature.settings.SettingsScreen
import com.leavesmoke.app.feature.slip.SlipScreen
import com.leavesmoke.app.feature.sos.SosScreen
import com.leavesmoke.app.feature.taper.TaperScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Filled.Home),
    Tab(Routes.JOURNAL, "Journal", Icons.AutoMirrored.Filled.MenuBook),
    Tab(Routes.SOS, "SOS", Icons.Filled.Bolt),
    Tab(Routes.INSIGHTS, "Insights", Icons.Filled.Insights),
    Tab(Routes.COACH, "Coach", Icons.Filled.AutoAwesome),
)

@Composable
fun AppNavHost(onboarded: Boolean, startRoute: String? = null, nav: NavHostController = rememberNavController()) {
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val showBar = tabs.any { it.route == current }
    val navigate: (String) -> Unit = { route ->
        if (tabs.any { it.route == route }) {
            nav.navigate(route) {
                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        } else nav.navigate(route)
    }
    val back: () -> Unit = { if (!nav.popBackStack()) navigate(Routes.HOME) }

    Scaffold(
        bottomBar = {
            if (showBar) NavigationBar {
                tabs.forEach { tab ->
                    val isSos = tab.route == Routes.SOS
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = { navigate(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                        colors = if (isSos) NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onTertiary,
                            indicatorColor = MaterialTheme.colorScheme.tertiary,
                            unselectedIconColor = MaterialTheme.colorScheme.tertiary,
                            unselectedTextColor = MaterialTheme.colorScheme.tertiary,
                        ) else NavigationBarItemDefaults.colors(),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = if (showBar) padding.calculateBottomPadding() else padding.calculateBottomPadding() * 0)) {
            NavHost(nav, startDestination = if (onboarded) Routes.HOME else Routes.ONBOARDING) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(onFinished = {
                        nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                    })
                }
                composable(Routes.HOME) { DashboardScreen(onNavigate = navigate) }
                composable(Routes.SOS) { SosScreen(onBack = back, onNavigate = navigate) }
                composable(
                    Routes.SLIP,
                    arguments = listOf(navArgument("cravingId") { type = NavType.LongType; defaultValue = -1L }),
                ) { e ->
                    SlipScreen(cravingId = e.arguments?.getLong("cravingId")?.takeIf { it > 0 }, onBack = back, onNavigate = navigate)
                }
                composable(Routes.MILESTONES) { MilestonesScreen(onBack = back) }
                composable(Routes.ACHIEVEMENTS) { AchievementsScreen(onBack = back) }
                composable(Routes.INSIGHTS) { InsightsScreen(onNavigate = navigate) }
                composable(Routes.TAPER) { TaperScreen(onBack = back) }
                composable(Routes.NRT) { NrtScreen(onBack = back) }
                composable(Routes.JOURNAL) { JournalScreen(onNavigate = navigate) }
                composable(
                    Routes.JOURNAL_EDIT,
                    arguments = listOf(
                        navArgument("entryId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("cravingId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("slipId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("prompt") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { e ->
                    val a = e.arguments
                    JournalEditorScreen(
                        entryId = a?.getLong("entryId")?.takeIf { it > 0 },
                        cravingId = a?.getLong("cravingId")?.takeIf { it > 0 },
                        slipId = a?.getLong("slipId")?.takeIf { it > 0 },
                        promptId = a?.getString("prompt")?.takeIf { it.isNotBlank() },
                        onBack = back,
                        onNavigate = navigate,
                    )
                }
                composable(Routes.COACH) { CoachScreen(onNavigate = navigate) }
                composable(Routes.SETTINGS) { SettingsScreen(onBack = back, onNavigate = navigate) }
                composable(Routes.RESOURCES) { ResourcesScreen(onBack = back) }
                composable(Routes.BUDDIES) { BuddiesScreen(onBack = back, onNavigate = navigate) }
                composable(
                    Routes.BUDDIES_JOIN,
                    arguments = listOf(navArgument("code") { type = NavType.StringType; defaultValue = "" }),
                ) { e ->
                    BuddiesScreen(onBack = back, onNavigate = navigate, joinCode = e.arguments?.getString("code").orEmpty())
                }
            }
        }
    }
    // Deep link from notification / widget / shortcut, e.g. "sos" or "journal/edit?..."
    androidx.compose.runtime.LaunchedEffect(startRoute, onboarded) {
        if (onboarded && !startRoute.isNullOrBlank()) runCatching { navigate(startRoute) }
    }
}
