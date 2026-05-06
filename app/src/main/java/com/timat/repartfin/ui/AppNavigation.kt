package com.timat.repartfin.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.timat.repartfin.AppContainer
import com.timat.repartfin.ui.main.MainScreen
import com.timat.repartfin.ui.main.MainViewModel
import com.timat.repartfin.ui.settings.SettingsScreen
import com.timat.repartfin.ui.settings.SettingsViewModel

@Composable
fun AppNavigation(container: AppContainer) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = "main",
    ) {
        composable("main") {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(container.repository),
            )
            MainScreen(
                viewModel = viewModel,
                onOpenSettings = { navController.navigate("settings") },
            )
        }
        composable("settings") {
            val viewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.Factory(container.repository),
            )
            SettingsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
