package com.pos.tax.reconciliation.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.pos.tax.reconciliation.ui.feature.account.AccountScreen
import com.pos.tax.reconciliation.ui.feature.auth.activate.ActivateAccountScreen
import com.pos.tax.reconciliation.ui.feature.auth.login.LoginScreen
import com.pos.tax.reconciliation.ui.feature.auth.register.RegisterStoreScreen
import com.pos.tax.reconciliation.ui.feature.dashboard.DashboardScreen
import com.pos.tax.reconciliation.ui.feature.splash.SplashScreen

/**
 * Root navigation graph with animated page transitions (Slide + Fade)
 * matching modern Android navigation motion standards.
 */
@Composable
fun AppNavGraph(
    navController: NavHostController = rememberNavController()
) {
    NavHost(
        navController = navController,
        startDestination = ScreenDestination.Splash.route,
        route = "root_graph",
        enterTransition = {
            slideIntoContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Left,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 400,
                    easing = FastOutSlowInEasing
                )
            )
        },
        exitTransition = {
            slideOutOfContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Left,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = 400,
                    easing = FastOutSlowInEasing
                )
            )
        },
        popEnterTransition = {
            slideIntoContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 400,
                    easing = FastOutSlowInEasing
                )
            )
        },
        popExitTransition = {
            slideOutOfContainer(
                towards = AnimatedContentTransitionScope.SlideDirection.Right,
                animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing)
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = 400,
                    easing = FastOutSlowInEasing
                )
            )
        }
    ) {
        composable(
            route = ScreenDestination.Splash.route,
            enterTransition = { fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing)) },
            exitTransition = { fadeOut(animationSpec = tween(450, easing = FastOutSlowInEasing)) }
        ) {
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

        composable(
            route = ScreenDestination.Login.route,
            enterTransition = {
                if (initialState.destination.route == ScreenDestination.Splash.route) {
                    fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing))
                } else {
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Right,
                        animationSpec = tween(400, easing = FastOutSlowInEasing)
                    ) + fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing))
                }
            }
        ) {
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

        composable(
            route = ScreenDestination.Dashboard.route,
            enterTransition = {
                fadeIn(animationSpec = tween(450, easing = FastOutSlowInEasing))
            },
            exitTransition = {
                fadeOut(animationSpec = tween(450, easing = FastOutSlowInEasing))
            }
        ) {
            DashboardScreen(
                onNavigateToLogin = {
                    navController.navigate(ScreenDestination.Login.route) {
                        popUpTo(ScreenDestination.Dashboard.route) { inclusive = true }
                    }
                },
                onNavigateToAccounts = {
                    navController.navigate(ScreenDestination.Accounts.route)
                }
            )
        }

        composable(
            route = ScreenDestination.Accounts.route
        ) {
            AccountScreen(
                onNavigateBack = {
                    navController.popBackStack()
                }
            )
        }
    }
}
