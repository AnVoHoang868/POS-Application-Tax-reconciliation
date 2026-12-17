package com.pos.tax.reconciliation.ui.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_DECLARATION_ID
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_NOTICE
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_PREVIEW_NO
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_PREVIEW_TYPE
import com.pos.tax.reconciliation.ui.feature.tax.ARG_TAX_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.KEY_TAX_PROFILE_SAVED_YEAR
import com.pos.tax.reconciliation.ui.feature.tax.books.list.ARG_BOOK_CODE
import com.pos.tax.reconciliation.ui.feature.tax.books.list.TaxBookListScreen
import com.pos.tax.reconciliation.ui.feature.tax.books.view.TaxBookScreen
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ARG_EINVOICE_ID
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.ARG_EINVOICE_STATUS
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceScreen
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.list.TaxEinvoiceListScreen
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missing.TaxEinvoiceMissingScreen
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.reconcile.TaxEinvoiceReconcileScreen
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.TaxEinvoiceSetupScreen
import com.pos.tax.reconciliation.ui.feature.tax.declaration.TaxDeclarationScreen
import com.pos.tax.reconciliation.ui.feature.tax.declarations.DeclarationNotice
import com.pos.tax.reconciliation.ui.feature.tax.declarations.TaxDeclarationListScreen
import com.pos.tax.reconciliation.ui.feature.tax.overview.TaxOverviewScreen
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileScreen

/**
 * M11 thuế hộ kinh doanh: S1 tổng quan (`tax`), S2 hồ sơ, S3 danh sách tờ khai, S4 chi tiết (đã lưu và xem thử).
 * Mở từ hàng "Kê khai thuế" trong menu Thêm, không có tab thanh dưới.
 */
fun NavGraphBuilder.taxGraph(navController: NavHostController) {
    composable(route = ScreenDestination.Tax.route) { entry ->
        // Năm hồ sơ vừa lưu ở S2, truyền qua savedStateHandle của mục này.
        val savedYear by entry.savedStateHandle.getStateFlow<Int?>(KEY_TAX_PROFILE_SAVED_YEAR, null).collectAsStateWithLifecycle()
        TaxOverviewScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenProfile = { year -> navController.navigateSafely(ScreenDestination.TaxProfile.createRoute(year)) },
            onOpenDeclarations = { year -> navController.navigateSafely(ScreenDestination.TaxDeclarations.createRoute(year)) },
            onOpenEinvoices = { status -> navController.navigateSafely(ScreenDestination.TaxEinvoices.createRoute(status)) },
            onOpenEinvoiceMissing = { year -> navController.navigateSafely(ScreenDestination.TaxEinvoiceMissing.createRoute(year)) },
            onOpenBooks = { navController.navigateSafely(ScreenDestination.TaxBooks.route) },
            profileSavedYear = savedYear,
            onProfileSavedConsumed = { entry.savedStateHandle[KEY_TAX_PROFILE_SAVED_YEAR] = null }
        )
    }

    composable(
        route = ScreenDestination.TaxProfile.route,
        arguments = listOf(navArgument(ARG_TAX_YEAR) { type = NavType.IntType })
    ) {
        TaxProfileScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onSaved = { year ->
                navController.previousBackStackEntry?.savedStateHandle?.set(KEY_TAX_PROFILE_SAVED_YEAR, year)
                navController.popBackStackSafely()
            }
        )
    }

    composable(
        route = ScreenDestination.TaxDeclarations.route,
        arguments = listOf(navArgument(ARG_TAX_YEAR) { type = NavType.IntType; defaultValue = 0 })
    ) {
        TaxDeclarationListScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenDeclaration = { id, notice ->
                navController.navigateSafely(ScreenDestination.TaxDeclaration.createRoute(id, notice?.code))
            },
            onOpenPreview = { year, type, no ->
                navController.navigateSafely(ScreenDestination.TaxDeclarationPreview.createRoute(year, type.code, no))
            },
            onOpenProfile = { year -> navController.navigateSafely(ScreenDestination.TaxProfile.createRoute(year)) }
        )
    }

    // S4 đã lưu: thông báo một lần (`notice`) do danh sách hoặc màn trước truyền sang.
    composable(
        route = ScreenDestination.TaxDeclaration.route,
        arguments = listOf(
            navArgument(ARG_TAX_DECLARATION_ID) { type = NavType.StringType },
            navArgument(ARG_TAX_NOTICE) { type = NavType.StringType; nullable = true; defaultValue = null }
        )
    ) {
        TaxDeclarationRoute(navController)
    }

    // S4 xem thử: kỳ nằm trong tham số, màn tự tính một lần.
    composable(
        route = ScreenDestination.TaxDeclarationPreview.route,
        arguments = listOf(
            navArgument(ARG_TAX_YEAR) { type = NavType.IntType; defaultValue = 0 },
            navArgument(ARG_TAX_PREVIEW_TYPE) { type = NavType.StringType; defaultValue = "" },
            navArgument(ARG_TAX_PREVIEW_NO) { type = NavType.IntType; defaultValue = 0 }
        )
    ) {
        TaxDeclarationRoute(navController)
    }
    // E1 danh sách hóa đơn điện tử; `status` (tùy chọn) là bộ lọc mở sẵn.
    composable(
        route = ScreenDestination.TaxEinvoices.route,
        arguments = listOf(navArgument(ARG_EINVOICE_STATUS) { type = NavType.StringType; nullable = true; defaultValue = null })
    ) {
        TaxEinvoiceListScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenEinvoice = { id -> navController.navigateSafely(ScreenDestination.TaxEinvoice.createRoute(id)) },
            onOpenMissing = { navController.navigateSafely(ScreenDestination.TaxEinvoiceMissing.createRoute()) },
            onOpenSetup = { navController.navigateSafely(ScreenDestination.TaxEinvoiceSetup.route) },
            onOpenReconcile = { navController.navigateSafely(ScreenDestination.TaxEinvoiceReconcile.route) }
        )
    }

    // E2 chi tiết hóa đơn điện tử; liên kết sang hóa đơn bán và phiếu trả dùng route của module bán hàng và trả hàng.
    composable(
        route = ScreenDestination.TaxEinvoice.route,
        arguments = listOf(navArgument(ARG_EINVOICE_ID) { type = NavType.StringType })
    ) {
        TaxEinvoiceScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenEinvoice = { id -> navController.navigateSafely(ScreenDestination.TaxEinvoice.createRoute(id)) },
            onOpenInvoice = { id -> navController.navigateSafely(ScreenDestination.PosInvoiceDetail.createRoute(id)) },
            onOpenReturn = { id -> navController.navigateSafely(ScreenDestination.ReturnDetail.createRoute(id)) }
        )
    }

    // E3 hóa đơn bán thiếu hóa đơn điện tử; `year` (tùy chọn) đặt khoảng ngày mặc định.
    composable(
        route = ScreenDestination.TaxEinvoiceMissing.route,
        arguments = listOf(navArgument(ARG_TAX_YEAR) { type = NavType.IntType; defaultValue = 0 })
    ) {
        TaxEinvoiceMissingScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenEinvoice = { id -> navController.navigateSafely(ScreenDestination.TaxEinvoice.createRoute(id)) }
        )
    }

    // B1 list of books (S1a, S2a) and B2 one book with period picker and Excel export.
    composable(route = ScreenDestination.TaxBooks.route) {
        TaxBookListScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenBook = { code -> navController.navigateSafely(ScreenDestination.TaxBook.createRoute(code)) }
        )
    }
    composable(
        route = ScreenDestination.TaxBook.route,
        arguments = listOf(navArgument(ARG_BOOK_CODE) { type = NavType.StringType })
    ) {
        TaxBookScreen(onNavigateBack = { navController.popBackStackSafely() })
    }

    // M11 SePay: kết nối hóa đơn điện tử (nhập khóa, chọn tài khoản) và đối chiếu theo quý.
    composable(route = ScreenDestination.TaxEinvoiceSetup.route) {
        TaxEinvoiceSetupScreen(onNavigateBack = { navController.popBackStackSafely() })
    }
    composable(route = ScreenDestination.TaxEinvoiceReconcile.route) {
        TaxEinvoiceReconcileScreen(
            onNavigateBack = { navController.popBackStackSafely() },
            onOpenEinvoice = { id -> navController.navigateSafely(ScreenDestination.TaxEinvoice.createRoute(id)) }
        )
    }

}

@androidx.compose.runtime.Composable
private fun TaxDeclarationRoute(navController: NavHostController) {
    TaxDeclarationScreen(
        onNavigateBack = { navController.popBackStackSafely() },
        onReplaceWith = { id, notice -> navController.replaceWithDeclaration(id, notice) },
        onOpenProfile = { year -> navController.navigateSafely(ScreenDestination.TaxProfile.createRoute(year)) }
    )
}

/** Thay màn S4 hiện tại bằng một tờ khai đã lưu (lưu nháp từ xem thử, lập bản bổ sung, mở bản mới nhất). */
private fun NavHostController.replaceWithDeclaration(id: String, notice: DeclarationNotice?) {
    val current = currentDestination?.route
    navigateSafely(ScreenDestination.TaxDeclaration.createRoute(id, notice?.code)) {
        if (current != null) popUpTo(current) { inclusive = true }
    }
}
