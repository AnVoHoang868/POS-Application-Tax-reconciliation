package com.pos.tax.reconciliation.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pos.tax.reconciliation.ui.feature.auth.ActivateAccountScreen
import com.pos.tax.reconciliation.ui.feature.auth.LoginScreen
import com.pos.tax.reconciliation.ui.feature.auth.RegisterStoreScreen
import com.pos.tax.reconciliation.ui.feature.dashboard.DashboardScreen
import com.pos.tax.reconciliation.ui.feature.splash.SplashScreen

@Composable
fun AppNavGraph(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = ScreenDestination.Splash.route
    ) {
        composable(ScreenDestination.Splash.route) {
            SplashScreen(
                onNavigateToDashboard = {
                    navController.navigate(ScreenDestination.Dashboard.route) {
                        popUpTo(ScreenDestination.Splash.route) { inclusive = true }
                    }
                },
                onNavigateToLogin = {
                    navController.navigate(ScreenDestination.Login.route) {
                        popUpTo(ScreenDestination.Splash.route) { inclusive = true }
                    }
                }
            )
        }

        composable(ScreenDestination.Login.route) {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(ScreenDestination.Dashboard.route) {
                        popUpTo(ScreenDestination.Login.route) { inclusive = true }
                    }
                },
                onNavigateToRegisterStore = {
                    navController.navigate(ScreenDestination.RegisterStore.route)
                },
                onNavigateToActivateAccount = {
                    navController.navigate(ScreenDestination.ActivateAccount.route)
                }
            )
        }

        composable(ScreenDestination.RegisterStore.route) {
            RegisterStoreScreen(
                onNavigateToLogin = {
                    navController.popBackStack()
                }
            )
        }

        composable(ScreenDestination.ActivateAccount.route) {
            ActivateAccountScreen(
                onNavigateToLogin = {
                    navController.popBackStack()
                }
            )
        }

        composable(ScreenDestination.Dashboard.route) {
            DashboardScreen(
                onNavigateToLogin = {
                    navController.navigate(ScreenDestination.Login.route) {
                        popUpTo(ScreenDestination.Dashboard.route) { inclusive = true }
                    }
                }
            )
        }
    }
}
