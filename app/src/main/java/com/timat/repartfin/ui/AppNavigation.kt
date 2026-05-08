package com.timat.repartfin.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.Modifier
import com.timat.repartfin.AppContainer
import com.timat.repartfin.ui.main.MainScreen
import com.timat.repartfin.ui.main.MainViewModel
import com.timat.repartfin.ui.settings.SettingsScreen
import com.timat.repartfin.ui.settings.SettingsViewModel

@Composable
fun AppNavigation(
    container: AppContainer,
    onOpenCsvDocument: ((String) -> Unit, (String) -> Unit) -> Unit,
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = "main",
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
        popEnterTransition = { EnterTransition.None },
        popExitTransition = { ExitTransition.None },
    ) {
        composable("main") {
            val viewModel: MainViewModel = viewModel(
                factory = MainViewModel.Factory(container.repository),
            )
            MainScreen(
                viewModel = viewModel,
                onOpenSettings = { navController.navigate("settings") },
                onOpenCsvDocument = onOpenCsvDocument,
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
