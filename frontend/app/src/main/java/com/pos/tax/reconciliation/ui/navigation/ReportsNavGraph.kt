package com.pos.tax.reconciliation.ui.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.feature.reports.ARG_FROM
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_ID
import com.pos.tax.reconciliation.ui.feature.reports.ARG_PRODUCT_NAME
import com.pos.tax.reconciliation.ui.feature.reports.ARG_TO
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.feature.reports.cashflow.CashflowScreen
import com.pos.tax.reconciliation.ui.feature.reports.inventory.InventoryScreen
import com.pos.tax.reconciliation.ui.feature.reports.productinvoices.ProductInvoicesScreen
import com.pos.tax.reconciliation.ui.feature.reports.products.ProductsScreen
import com.pos.tax.reconciliation.ui.feature.reports.profitloss.ProfitLossScreen
import com.pos.tax.reconciliation.ui.feature.reports.revenue.RevenueScreen

/** Route of the sub screen behind a card of the Reports tab; the stock card ignores the period. */
fun reportRoute(card: ReportCard, range: ReportRange): String = when (card) {
    ReportCard.Revenue -> ScreenDestination.ReportRevenue.createRoute(range)
    ReportCard.ProfitLoss -> ScreenDestination.ReportProfitLoss.createRoute(range)
    ReportCard.Cashflow -> ScreenDestination.ReportCashflow.createRoute(range)
    ReportCard.Products -> ScreenDestination.ReportProducts.createRoute(range)
    ReportCard.Inventory -> ScreenDestination.ReportInventory.route
}

/**
 * M11 report sub screens. Each takes the period as `from`/`to` arguments (the ViewModel falls back to this month when
 * they are missing). Invoices opened from a report use the normal invoice detail in its read-only mode.
 */
fun NavGraphBuilder.reportsGraph(navController: NavHostController) {
    val openInvoice = { id: String -> navController.navigateSafely(ScreenDestination.PosInvoiceDetail.createRoute(id, readOnly = true)) }
    val back = { navController.popBackStackSafely() }

    composable(route = ScreenDestination.ReportRevenue.route, arguments = periodArguments()) {
        RevenueScreen(onNavigateBack = { back() }, onOpenInvoice = openInvoice)
    }
    composable(route = ScreenDestination.ReportProfitLoss.route, arguments = periodArguments()) {
        ProfitLossScreen(onNavigateBack = { back() })
    }
    composable(route = ScreenDestination.ReportCashflow.route, arguments = periodArguments()) {
        CashflowScreen(onNavigateBack = { back() })
    }
    composable(route = ScreenDestination.ReportProducts.route, arguments = periodArguments()) {
        ProductsScreen(
            onNavigateBack = { back() },
            onOpenProduct = { id, name, range ->
                navController.navigateSafely(ScreenDestination.ReportProductInvoices.createRoute(id, name, range))
            }
        )
    }
    composable(route = ScreenDestination.ReportInventory.route) {
        InventoryScreen(
            onNavigateBack = { back() },
            onOpenProduct = { id -> navController.navigateSafely(ScreenDestination.ProductDetail.createRoute(id)) }
        )
    }
    composable(
        route = ScreenDestination.ReportProductInvoices.route,
        arguments = periodArguments() + listOf(
            navArgument(ARG_PRODUCT_ID) { type = NavType.StringType },
            navArgument(ARG_PRODUCT_NAME) { type = NavType.StringType; nullable = true; defaultValue = null }
        )
    ) {
        ProductInvoicesScreen(onNavigateBack = { back() }, onOpenInvoice = openInvoice)
    }
}

private fun periodArguments() = listOf(ARG_FROM, ARG_TO).map { name ->
    navArgument(name) { type = NavType.StringType; nullable = true; defaultValue = null }
}
