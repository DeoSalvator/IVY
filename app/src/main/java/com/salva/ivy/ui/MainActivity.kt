package com.salva.ivy.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.salva.ivy.IvyApplication
import com.salva.ivy.ui.history.HistoryScreen
import com.salva.ivy.ui.main.MainScreen
import com.salva.ivy.ui.main.MainViewModel
import com.salva.ivy.ui.main.MainViewModelFactory
import com.salva.ivy.ui.onboarding.OnboardingScreen
import com.salva.ivy.ui.settings.SettingsScreen
import com.salva.ivy.ui.settings.SettingsViewModel
import com.salva.ivy.ui.settings.SettingsViewModelFactory
import com.salva.ivy.ui.theme.IvyTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as IvyApplication
        val openAlertId = intent.getLongExtra(EXTRA_OPEN_ALERT_ID, -1L).takeIf { it >= 0 }

        setContent {
            IvyTheme {
                val navController = rememberNavController()
                val mainViewModel: MainViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                    factory = MainViewModelFactory(app)
                )
                val settingsViewModel: SettingsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                    factory = SettingsViewModelFactory(app.settingsRepository)
                )
                val settings by settingsViewModel.settings.collectAsState()

                IvyNavHost(
                    navController = navController,
                    startDestination = if (settings.onboardingComplete) Routes.MAIN else Routes.ONBOARDING,
                    mainViewModel = mainViewModel,
                    settingsViewModel = settingsViewModel,
                    openAlertId = openAlertId
                )
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_ALERT_ID = "extra_open_alert_id"
    }
}

private object Routes {
    const val ONBOARDING = "onboarding"
    const val MAIN = "main"
    const val SETTINGS = "settings"
    const val HISTORY = "history"
}

@androidx.compose.runtime.Composable
private fun IvyNavHost(
    navController: NavHostController,
    startDestination: String,
    mainViewModel: MainViewModel,
    settingsViewModel: SettingsViewModel,
    openAlertId: Long?
) {
    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                onComplete = {
                    navController.navigate(Routes.MAIN) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.MAIN) {
            MainScreen(
                viewModel = mainViewModel,
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                initialOpenAlertId = openAlertId
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(viewModel = settingsViewModel, onBack = { navController.popBackStack() })
        }
        composable(Routes.HISTORY) {
            HistoryScreen(viewModel = mainViewModel, onBack = { navController.popBackStack() })
        }
    }
}
