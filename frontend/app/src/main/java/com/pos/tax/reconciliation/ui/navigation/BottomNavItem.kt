package com.pos.tax.reconciliation.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.PriceCheck
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.ui.graphics.vector.ImageVector
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.RoleAccessPolicy
import com.pos.tax.reconciliation.domain.model.UserRole

data class BottomNavItem(
    val route: String,
    @StringRes val titleRes: Int,
    val icon: ImageVector,
    val feature: AppFeature
)

object NavItemRegistry {
    val allItems = listOf(
        BottomNavItem(
            route = ScreenDestination.Pos.route,
            titleRes = R.string.nav_pos,
            icon = Icons.Default.PointOfSale,
            feature = AppFeature.POS
        ),
        BottomNavItem(
            route = ScreenDestination.Warranty.route,
            titleRes = R.string.nav_warranty,
            icon = Icons.Default.Verified,
            feature = AppFeature.WARRANTY
        ),
        BottomNavItem(
            route = ScreenDestination.Products.route,
            titleRes = R.string.nav_products,
            icon = Icons.Default.Inventory,
            feature = AppFeature.PRODUCTS
        ),
        BottomNavItem(
            route = ScreenDestination.Imports.route,
            titleRes = R.string.nav_imports,
            icon = Icons.Default.Warehouse,
            feature = AppFeature.IMPORTS
        ),
        BottomNavItem(
            route = ScreenDestination.SupplierDebts.route,
            titleRes = R.string.nav_supplier_debts,
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            feature = AppFeature.SUPPLIER_DEBTS
        ),
        BottomNavItem(
            route = ScreenDestination.Reconciliation.route,
            titleRes = R.string.nav_reconciliation,
            icon = Icons.Default.AccountBalance,
            feature = AppFeature.RECONCILIATION
        ),
        BottomNavItem(
            route = ScreenDestination.Reports.route,
            titleRes = R.string.nav_reports,
            icon = Icons.Default.Assessment,
            feature = AppFeature.REPORTS
        ),
        BottomNavItem(
            route = ScreenDestination.Tax.route,
            titleRes = R.string.nav_tax,
            icon = Icons.Default.PriceCheck,
            feature = AppFeature.TAX
        ),
        BottomNavItem(
            route = ScreenDestination.Staff.route,
            titleRes = R.string.nav_staff,
            icon = Icons.Default.Badge,
            feature = AppFeature.STAFF_MANAGEMENT
        ),
        BottomNavItem(
            route = ScreenDestination.AiChat.route,
            titleRes = R.string.nav_ai,
            icon = Icons.Default.AutoAwesome,
            feature = AppFeature.AI_ASSISTANT
        )
    )

    fun getItemsForRole(role: UserRole): List<BottomNavItem> {
        return allItems.filter { RoleAccessPolicy.isFeatureVisible(it.feature, role) }
    }
}
