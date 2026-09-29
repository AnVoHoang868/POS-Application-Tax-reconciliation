package com.pos.tax.reconciliation.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PointOfSale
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
            route = ScreenDestination.Overview.route,
            titleRes = R.string.nav_overview,
            icon = Icons.Default.BarChart,
            feature = AppFeature.POS
        ),
        BottomNavItem(
            route = ScreenDestination.Pos.route,
            titleRes = R.string.nav_pos,
            icon = Icons.Default.PointOfSale,
            feature = AppFeature.POS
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
            route = ScreenDestination.MoreMenu.route,
            titleRes = R.string.more_menu_title,
            icon = Icons.Default.GridView,
            feature = AppFeature.POS
        )
    )

    fun getItemsForRole(role: UserRole): List<BottomNavItem> {
        return allItems.filter { RoleAccessPolicy.isFeatureVisible(it.feature, role) }
    }
}
