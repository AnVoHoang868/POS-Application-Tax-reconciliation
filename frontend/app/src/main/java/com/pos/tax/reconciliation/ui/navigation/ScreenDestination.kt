package com.pos.tax.reconciliation.ui.navigation

sealed class ScreenDestination(val route: String) {
    // Standalone Screens
    data object Splash : ScreenDestination("splash")
    data object Login : ScreenDestination("login")
    data object RegisterStore : ScreenDestination("register_store")
    data object ActivateAccount : ScreenDestination("activate_account")
    data object Dashboard : ScreenDestination("dashboard")
    data object Accounts : ScreenDestination("accounts")

    // Internal Dashboard Tabs
    data object Overview : ScreenDestination("overview")
    data object Pos : ScreenDestination("pos")
    data object Warranty : ScreenDestination("warranty")
    data object Products : ScreenDestination("products")
    data object Imports : ScreenDestination("imports")
    data object SupplierDebts : ScreenDestination("supplier_debts")
    data object Reconciliation : ScreenDestination("reconciliation")
    data object Reports : ScreenDestination("reports")
    data object Tax : ScreenDestination("tax")
    data object Staff : ScreenDestination("staff")
    data object AiChat : ScreenDestination("ai_chat")
    data object MoreMenu : ScreenDestination("more_menu")
}
