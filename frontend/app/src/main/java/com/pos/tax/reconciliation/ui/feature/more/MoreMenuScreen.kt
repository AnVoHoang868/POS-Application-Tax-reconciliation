package com.pos.tax.reconciliation.ui.feature.more

import androidx.compose.foundation.isSystemInDarkTheme
import com.pos.tax.reconciliation.ui.feature.more.components.MenuSection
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

@Composable
fun MoreMenuScreen(
    viewModel: MoreMenuViewModel = hiltViewModel(),
    onNavigateToStaff: () -> Unit,
    onNavigateToWarranty: () -> Unit,
    onNavigateToProducts: () -> Unit,
    onNavigateToCustomers: () -> Unit = {},
    onNavigateToVouchers: () -> Unit = {},
    onNavigateToSuppliers: () -> Unit = {},
    onNavigateToSupplierDebts: () -> Unit = {},
    onNavigateToImports: () -> Unit = {},
    onNavigateToReturns: () -> Unit = {},
    onNavigateToStockCounts: () -> Unit = {},
    onNavigateToAiChat: () -> Unit,
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToChangePassword: () -> Unit = {},
    onNavigateToStoreProfile: () -> Unit = {},
    onNavigateToLogin: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val showMessage = rememberSnackMessage()

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                MoreMenuUiEffect.NavigateToStaff -> onNavigateToStaff()
                MoreMenuUiEffect.NavigateToWarranty -> onNavigateToWarranty()
                MoreMenuUiEffect.NavigateToProducts -> onNavigateToProducts()
                MoreMenuUiEffect.NavigateToCustomers -> onNavigateToCustomers()
                MoreMenuUiEffect.NavigateToVouchers -> onNavigateToVouchers()
                MoreMenuUiEffect.NavigateToSuppliers -> onNavigateToSuppliers()
                MoreMenuUiEffect.NavigateToSupplierDebts -> onNavigateToSupplierDebts()
                MoreMenuUiEffect.NavigateToImports -> onNavigateToImports()
                MoreMenuUiEffect.NavigateToReturns -> onNavigateToReturns()
                MoreMenuUiEffect.NavigateToStockCounts -> onNavigateToStockCounts()
                MoreMenuUiEffect.NavigateToAiChat -> onNavigateToAiChat()
                MoreMenuUiEffect.NavigateToAccounts -> onNavigateToAccounts()
                MoreMenuUiEffect.NavigateToChangePassword -> onNavigateToChangePassword()
                MoreMenuUiEffect.NavigateToStoreProfile -> onNavigateToStoreProfile()
                MoreMenuUiEffect.NavigateToLogin -> onNavigateToLogin()
                is MoreMenuUiEffect.ShowToast -> showMessage(effect.message)
            }
        }
    }

    MoreMenuContent(
        uiState = uiState,
        onEvent = viewModel::onEvent
    )
}

@Composable
private fun MoreMenuContent(
    uiState: MoreMenuUiState,
    onEvent: (MoreMenuUiEvent) -> Unit
) {
    var showLockSettings by remember { mutableStateOf(false) }
    if (showLockSettings) {
        AppLockSettingsDialog(onDismiss = { showLockSettings = false })
    }

    val permissions = uiState.permissions
    val adminEntries = buildList {
        if (AppFeature.STAFF_MANAGEMENT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Badge, stringResource(R.string.nav_staff), stringResource(R.string.more_staff_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToStaff) })
        )
        if (AppFeature.ACCOUNTS_AND_CASHBOOK.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.AccountBalanceWallet, stringResource(R.string.nav_accounts), stringResource(R.string.nav_accounts_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToAccounts) })
        )
        // Hồ sơ cửa hàng chỉ dành cho ADMIN (cờ user.manage), cùng điều kiện với Nhân sự.
        if (AppFeature.STAFF_MANAGEMENT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Store, stringResource(R.string.more_store_profile_title), stringResource(R.string.more_store_profile_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToStoreProfile) })
        )
    }
    val toolEntries = buildList {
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
        if (AppFeature.WARRANTY.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.Verified, stringResource(R.string.nav_warranty), stringResource(R.string.more_warranty_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToWarranty) })
        )
        if (AppFeature.AI_ASSISTANT.isVisibleFor(permissions)) add(
            MenuEntry(Icons.Default.AutoAwesome, stringResource(R.string.ai_screen_title), stringResource(R.string.more_ai_desc),
                { onEvent(MoreMenuUiEvent.OnNavigateToAiChat) })
        )
    }
    val systemEntries = listOf(
        MenuEntry(Icons.Default.Fingerprint, stringResource(R.string.m1_lock_settings_title), stringResource(R.string.m1_more_lock_desc),
            { showLockSettings = true }),
        MenuEntry(Icons.Default.Lock, stringResource(R.string.m1_cp_title), stringResource(R.string.m1_more_change_password_desc),
            { onEvent(MoreMenuUiEvent.OnNavigateToChangePassword) })
    )
    val logoutEntry = MenuEntry(
        Icons.AutoMirrored.Filled.ExitToApp, stringResource(R.string.more_logout_title), stringResource(R.string.more_logout_desc),
        { onEvent(MoreMenuUiEvent.OnLogoutClick) }, destructive = true
    )

    // Không bọc Scaffold: đây là tab con trong DashboardScreen. Thông tin người dùng đã có ở header Dashboard.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalContentBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        MenuSection(stringResource(R.string.more_section_admin), adminEntries)
        MenuSection(stringResource(R.string.more_section_tools), toolEntries)
        MenuSection(stringResource(R.string.more_section_appearance), emptyList()) {
            DarkModeRow(
                checked = uiState.darkMode ?: isSystemInDarkTheme(),
                onCheckedChange = { onEvent(MoreMenuUiEvent.OnDarkModeChanged(it)) }
            )
        }
        MenuSection(stringResource(R.string.more_section_system), systemEntries + logoutEntry)
    }
}
