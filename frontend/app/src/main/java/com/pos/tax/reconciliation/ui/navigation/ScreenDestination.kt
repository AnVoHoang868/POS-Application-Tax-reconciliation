package com.pos.tax.reconciliation.ui.navigation

sealed class ScreenDestination(val route: String) {
    data object Auth : ScreenDestination("auth")
    data object Pos : ScreenDestination("pos")
    data object Warranty : ScreenDestination("warranty")
    data object Products : ScreenDestination("products")
    data object Imports : ScreenDestination("imports")
    data object SupplierDebts : ScreenDestination("supplier_debts")
    data object Reconciliation : ScreenDestination("reconciliation")
    data object Reports : ScreenDestination("reports")
    data object Tax : ScreenDestination("tax")
    data object AiChat : ScreenDestination("ai_chat")
}
