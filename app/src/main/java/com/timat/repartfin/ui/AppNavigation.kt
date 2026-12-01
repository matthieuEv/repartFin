package com.timat.repartfin.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.timat.repartfin.AppContainer
import com.timat.repartfin.ui.history.HistoryScreen
import com.timat.repartfin.ui.history.HistoryViewModel
import com.timat.repartfin.ui.month.MonthScreen
import com.timat.repartfin.ui.month.MonthViewModel
import com.timat.repartfin.ui.portfolio.PortfolioScreen
import com.timat.repartfin.ui.portfolio.PortfolioViewModel
import com.timat.repartfin.ui.settings.SettingsScreen
import com.timat.repartfin.ui.settings.SettingsViewModel

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Month("month", "Ce mois", Icons.Outlined.CalendarMonth),
    Portfolio("portfolio", "Portefeuille", Icons.Outlined.PieChart),
    History("history", "Historique", Icons.Outlined.History),
}

private const val SETTINGS_ROUTE = "settings"

@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    fun openTab(tab: Tab) {
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val openSettings = { navController.navigate(SETTINGS_ROUTE) { launchSingleTop = true } }

    Scaffold(
        bottomBar = {
            if (currentRoute != SETTINGS_ROUTE) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { openTab(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            NavHost(navController = navController, startDestination = Tab.Month.route) {
                composable(Tab.Month.route) {
                    val viewModel: MonthViewModel = viewModel(
                        factory = MonthViewModel.Factory(container.repository, container.preferences),
                    )
                    MonthScreen(
                        viewModel = viewModel,
                        onOpenSettings = openSettings,
                        onOpenPortfolio = { openTab(Tab.Portfolio) },
                    )
                }
                composable(Tab.Portfolio.route) {
                    val viewModel: PortfolioViewModel = viewModel(factory = PortfolioViewModel.Factory(container.repository))
                    PortfolioScreen(viewModel = viewModel, onOpenSettings = openSettings)
                }
                composable(Tab.History.route) {
                    val viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory(container.repository))
                    HistoryScreen(viewModel = viewModel, onOpenSettings = openSettings)
                }
                composable(SETTINGS_ROUTE) {
                    val viewModel: SettingsViewModel = viewModel(
                        factory = SettingsViewModel.Factory(container.repository, container.preferences),
                    )
                    SettingsScreen(viewModel = viewModel, onBack = { navController.popBackStack() })
                }
            }
        }
    }
}
