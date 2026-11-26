package com.pos.tax.reconciliation.ui.feature.more.components

import androidx.compose.foundation.isSystemInDarkTheme
import com.pos.tax.reconciliation.ui.feature.more.components.MenuSection
import com.pos.tax.reconciliation.ui.feature.more.components.CashbookMenuSection
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.feature.more.components.MenuEntry
import com.pos.tax.reconciliation.ui.feature.more.components.DarkModeRow
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import com.pos.tax.reconciliation.ui.feature.lock.AppLockSettingsDialog
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.RequestQuote
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.AppFeature
import com.pos.tax.reconciliation.domain.model.isVisibleFor
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.feature.more.MoreMenuUiEvent
import com.pos.tax.reconciliation.ui.feature.more.MoreMenuUiState
import com.pos.tax.reconciliation.ui.feature.more.categoriesDescRes

/** Các hàng của nhóm "Quản trị & Cửa hàng", ẩn theo cờ quyền. */
@Composable
internal fun rememberAdminEntries(uiState: MoreMenuUiState, onEvent: (MoreMenuUiEvent) -> Unit): List<MenuEntry> {
    val permissions = uiState.permissions
    return buildList {
        if (AppFeature.STAFF_MANAGEMENT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Badge, stringResource(R.string.nav_staff), stringResource(R.string.more_staff_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToStaff) })
        )
        if (AppFeature.ACCOUNTS_AND_CASHBOOK.isVisibleFor(permissions, uiState.canViewBalances)) add(
            MenuEntry(Icons.Default.AccountBalanceWallet, stringResource(R.string.nav_accounts), stringResource(R.string.nav_accounts_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToAccounts) })
        )
        // Hồ sơ cửa hàng chỉ dành cho ADMIN (cờ user.manage), cùng điều kiện với Nhân sự.
        if (AppFeature.STAFF_MANAGEMENT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Store, stringResource(R.string.more_store_profile_title), stringResource(R.string.more_store_profile_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToStoreProfile) })
        )
    }
}

/** Các hàng của nhóm "Thu chi & Sổ quỹ" (ngoài hai nút nhanh); ẩn theo cờ, không suy từ vai trò. */
@Composable
internal fun rememberCashbookEntries(uiState: MoreMenuUiState, onEvent: (MoreMenuUiEvent) -> Unit): List<MenuEntry> {
    val permissions = uiState.permissions
    return buildList {
        add(
            MenuEntry(Icons.Default.Receipt, stringResource(R.string.m9_more_list_title), stringResource(R.string.m9_more_list_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToExpenseList) })
        )
        if (AppFeature.CASHBOOK_REPORT.isVisibleFor(permissions, uiState.canViewBalances)) add(
            MenuEntry(Icons.Default.BarChart, stringResource(R.string.m9_more_report_title), stringResource(R.string.m9_more_report_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToCashbookReport) })
        )
        add(
            MenuEntry(Icons.Default.Label, stringResource(R.string.m9_more_categories_title), stringResource(categoriesDescRes(uiState.canManageExpenseCategories)),
                { onEvent(MoreMenuUiEvent.OnNavigateToExpenseCategories) })
        )
    }
}

/** Các hàng của nhóm "Tiện ích & Hàng hóa". */
@Composable
internal fun rememberToolEntries(uiState: MoreMenuUiState, onEvent: (MoreMenuUiEvent) -> Unit): List<MenuEntry> {
    val permissions = uiState.permissions
    return buildList {
        // M6: "Tra cứu bảo hành" đứng ĐẦU nhóm Tiện ích & Hàng hóa; hiện với mọi người có sale.create.
        if (AppFeature.WARRANTY.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Verified, stringResource(R.string.m6_more_title), stringResource(R.string.m6_more_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToWarranty) })
        )
        if (AppFeature.PRODUCTS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Inventory, stringResource(R.string.product_screen_title), stringResource(R.string.more_products_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToProducts) })
        )
        if (AppFeature.CUSTOMERS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.People, stringResource(R.string.m4_customers_title), stringResource(R.string.m4_more_customers_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToCustomers) })
        )
        if (AppFeature.VOUCHERS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.LocalOffer, stringResource(R.string.m4_vouchers_title), stringResource(R.string.m4_more_vouchers_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToVouchers) })
        )
        if (AppFeature.IMPORTS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Inventory, stringResource(R.string.m3i_more_imports_title), stringResource(R.string.m3i_more_imports_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToImports) })
        )
        if (AppFeature.RETURNS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Receipt, stringResource(R.string.returns_list_title), stringResource(R.string.returns_more_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToReturns) })
        )
        if (AppFeature.STOCK_COUNT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Inventory, stringResource(R.string.stockcount_list_title), stringResource(R.string.stockcount_more_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToStockCounts) })
        )
        if (AppFeature.SUPPLIERS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.LocalShipping, stringResource(R.string.m3_suppliers_title), stringResource(R.string.m3_more_suppliers_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToSuppliers) })
        )
        // Sổ nợ nhà cung cấp: người có debt.pay (ADMIN, MANAGER); mở ngay sau mục Nhà cung cấp.
        if (AppFeature.SUPPLIER_DEBTS.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Payments, stringResource(R.string.m7_title), stringResource(R.string.m7_more_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToSupplierDebts) })
        )
        // M11: "Kê khai thuế" cho người có tax.view hoặc tax.manage (không thêm tab thanh dưới).
        if (AppFeature.TAX.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.RequestQuote, stringResource(R.string.nav_tax), stringResource(R.string.m11_more_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToTax) })
        )
        if (AppFeature.AI_ASSISTANT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.AutoAwesome, stringResource(R.string.m13_ai_menu_title), stringResource(R.string.more_ai_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToAiChat) })
        )
    }
}
