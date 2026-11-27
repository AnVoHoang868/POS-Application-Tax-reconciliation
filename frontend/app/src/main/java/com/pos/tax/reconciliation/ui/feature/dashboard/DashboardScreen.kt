package com.pos.tax.reconciliation.ui.feature.dashboard

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.rememberCoroutineScope
import com.pos.tax.reconciliation.R
import androidx.compose.runtime.CompositionLocalProvider
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.AppBottomBar
import com.pos.tax.reconciliation.ui.common.AppBottomBarItem
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.domain.model.UserRole
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.ui.feature.lock.AppLockSetupPrompt
import com.pos.tax.reconciliation.ui.feature.more.MoreMenuScreen
import com.pos.tax.reconciliation.ui.feature.overview.OverviewScreen
import com.pos.tax.reconciliation.ui.feature.pos.PosLandingScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconciliationScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconImportHeaderAction
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.feature.reports.ReportCard
import com.pos.tax.reconciliation.ui.navigation.ScreenDestination

@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel = hiltViewModel(),
    onNavigateToLogin: () -> Unit,
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToChangePassword: () -> Unit = {},
    onNavigateToStoreProfile: () -> Unit = {},
    onNavigateToStaff: () -> Unit = {},
    onNavigateToProducts: () -> Unit = {},
    onNavigateToCustomers: () -> Unit = {},
    onNavigateToVouchers: () -> Unit = {},
    onNavigateToSuppliers: () -> Unit = {},
    onNavigateToImportList: () -> Unit = {},
    onNavigateToReturns: () -> Unit = {},
    onNavigateToWarranty: () -> Unit = {},
    onNavigateToStockCounts: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToPosSale: () -> Unit = {},
    onNavigateToSupplierDebts: () -> Unit = {},
    onNavigateToExpenseForm: (com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType) -> Unit = {},
    onNavigateToExpenseList: () -> Unit = {},
    onNavigateToCashbookReport: () -> Unit = {},
    onNavigateToTax: () -> Unit = {},
    onNavigateToExpenseCategories: () -> Unit = {},
    onNavigateToAiChat: () -> Unit = {},
    onNavigateToReport: (ReportCard, ReportRange) -> Unit = { _, _ -> },
    onNavigateToInvoices: () -> Unit = {},
    onNavigateToEinvoices: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(DashboardUiEvent.OnResume) }
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                DashboardUiEffect.NavigateToLogin -> onNavigateToLogin()
                is DashboardUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }

    AppLockSetupPrompt()

    DashboardContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateToAccounts = onNavigateToAccounts,
        onNavigateToChangePassword = onNavigateToChangePassword,
        onNavigateToStoreProfile = onNavigateToStoreProfile,
        onNavigateToStaff = onNavigateToStaff,
        onNavigateToProfile = onNavigateToProfile,
        onNavigateToProducts = onNavigateToProducts,
        onNavigateToCustomers = onNavigateToCustomers,
        onNavigateToVouchers = onNavigateToVouchers,
        onNavigateToSuppliers = onNavigateToSuppliers,
        onNavigateToImportList = onNavigateToImportList,
        onNavigateToReturns = onNavigateToReturns,
        onNavigateToWarranty = onNavigateToWarranty,
        onNavigateToStockCounts = onNavigateToStockCounts,
        onNavigateToPosSale = onNavigateToPosSale,
        onNavigateToSupplierDebts = onNavigateToSupplierDebts,
        onNavigateToExpenseForm = onNavigateToExpenseForm,
        onNavigateToExpenseList = onNavigateToExpenseList,
        onNavigateToCashbookReport = onNavigateToCashbookReport,
        onNavigateToTax = onNavigateToTax,
        onNavigateToExpenseCategories = onNavigateToExpenseCategories,
        onNavigateToAiChat = onNavigateToAiChat,
        onNavigateToReport = onNavigateToReport,
        onNavigateToInvoices = onNavigateToInvoices,
        onNavigateToEinvoices = onNavigateToEinvoices,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardContent(
    uiState: DashboardUiState,
    onEvent: (DashboardUiEvent) -> Unit,
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToChangePassword: () -> Unit = {},
    onNavigateToStoreProfile: () -> Unit = {},
    onNavigateToStaff: () -> Unit = {},
    onNavigateToProducts: () -> Unit = {},
    onNavigateToCustomers: () -> Unit = {},
    onNavigateToVouchers: () -> Unit = {},
    onNavigateToSuppliers: () -> Unit = {},
    onNavigateToImportList: () -> Unit = {},
    onNavigateToReturns: () -> Unit = {},
    onNavigateToWarranty: () -> Unit = {},
    onNavigateToStockCounts: () -> Unit = {},
    onNavigateToProfile: () -> Unit = {},
    onNavigateToPosSale: () -> Unit = {},
    onNavigateToSupplierDebts: () -> Unit = {},
    onNavigateToExpenseForm: (com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType) -> Unit = {},
    onNavigateToExpenseList: () -> Unit = {},
    onNavigateToCashbookReport: () -> Unit = {},
    onNavigateToTax: () -> Unit = {},
    onNavigateToExpenseCategories: () -> Unit = {},
    onNavigateToAiChat: () -> Unit = {},
    onNavigateToReport: (ReportCard, ReportRange) -> Unit = { _, _ -> },
    onNavigateToInvoices: () -> Unit = {},
    onNavigateToEinvoices: () -> Unit = {},
    snackbarHostState: SnackbarHostState
) {
    val online by rememberIsOnline()
    val scope = rememberCoroutineScope()
    val notificationsSoon = stringResource(id = R.string.m1_dash_notifications_soon)
    // The Overview tab is shown for the Overview route and as the fallback of the route switch below.
    val overviewTab: @Composable () -> Unit = {
        OverviewScreen(
            onNavigateToReport = onNavigateToReport,
            onNavigateToReconciliation = { onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.Reconciliation.route)) },
            onNavigateToInvoices = onNavigateToInvoices,
            onNavigateToEinvoices = onNavigateToEinvoices,
            onNavigateToProducts = onNavigateToProducts,
            onNavigateToSupplierDebts = onNavigateToSupplierDebts
        )
    }
    // Từ màn con của menu Thêm (hiện chưa có màn nào; Trợ lý AI đã là route riêng): Back về menu Thêm thay vì rời Dashboard.
    BackHandler(enabled = uiState.isMoreSubScreen) {
        onEvent(DashboardUiEvent.OnTabSelected(ScreenDestination.MoreMenu.route))
    }
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            val onNotifications: () -> Unit = {
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(notificationsSoon)
                }
            }
            when (val kind = dashboardHeaderKind(uiState.selectedRoute)) {
                DashboardHeaderKind.Greeting -> DashboardHeader(
                    storeName = uiState.storeName,
                    userName = uiState.userName,
                    avatarUrl = uiState.avatarUrl,
                    role = uiState.currentRole,
                    online = online,
                    onProfileClick = onNavigateToProfile,
                    onNotificationsClick = onNotifications
                )
                is DashboardHeaderKind.Tab -> DashboardTabHeader(
                    title = stringResource(kind.titleRes),
                    onNotificationsClick = onNotifications,
                    // M13: "Hỏi trợ lý" only on Overview and only with `ai.use` (showAiFab); a small button next to the bell.
                    action = when {
                        uiState.selectedRoute == ScreenDestination.Reconciliation.route -> {
                            { ReconImportHeaderAction() }
                        }
                        uiState.showAiFab -> {
                            { AiHeaderButton(onClick = onNavigateToAiChat) }
                        }
                        else -> null
                    }
                )
            }
        },
        bottomBar = {
            if (uiState.availableNavItems.isNotEmpty()) {
                AppBottomBar(
                    items = uiState.availableNavItems.map {
                        AppBottomBarItem(it.route, stringResource(id = it.titleRes), it.icon)
                    },
                    selectedKey = uiState.bottomBarSelectedRoute,
                    onSelect = {
                        // Bán hàng mở màn riêng toàn màn hình thay vì chiếm khung Dashboard.
                        if (it == ScreenDestination.Pos.route) onNavigateToPosSale()
                        else onEvent(DashboardUiEvent.OnTabSelected(it))
                    }
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        // Chỉ chừa phía trên (header). Phía dưới để nội dung tràn xuống sau thanh menu bo góc,
        // các tab cuộn tự cộng LocalContentBottomInset ở cuối để không bị che.
        CompositionLocalProvider(LocalContentBottomInset provides paddingValues.calculateBottomPadding()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            when (uiState.selectedRoute) {
                ScreenDestination.Overview.route -> overviewTab()
                ScreenDestination.Pos.route -> PosLandingScreen(onOpenSale = onNavigateToPosSale)
                ScreenDestination.Reconciliation.route -> ReconciliationScreen()
                ScreenDestination.MoreMenu.route -> MoreMenuScreen(
                    onNavigateToStaff = onNavigateToStaff,
                    onNavigateToWarranty = onNavigateToWarranty,
                    onNavigateToProducts = onNavigateToProducts,
                    onNavigateToCustomers = onNavigateToCustomers,
                    onNavigateToVouchers = onNavigateToVouchers,
                    onNavigateToSuppliers = onNavigateToSuppliers,
                    onNavigateToSupplierDebts = onNavigateToSupplierDebts,
                    onNavigateToImports = onNavigateToImportList,
                    onNavigateToReturns = onNavigateToReturns,
                    onNavigateToStockCounts = onNavigateToStockCounts,
                    onNavigateToAiChat = onNavigateToAiChat,
                    onNavigateToAccounts = onNavigateToAccounts,
                    onNavigateToExpenseForm = onNavigateToExpenseForm,
                    onNavigateToExpenseList = onNavigateToExpenseList,
                    onNavigateToCashbookReport = onNavigateToCashbookReport,
                    onNavigateToTax = onNavigateToTax,
                    onNavigateToExpenseCategories = onNavigateToExpenseCategories,
                    onNavigateToChangePassword = onNavigateToChangePassword,
                    onNavigateToStoreProfile = onNavigateToStoreProfile,
                    onNavigateToLogin = { onEvent(DashboardUiEvent.OnLogoutClick) }
                )
                else -> overviewTab()
            }
        }
        }
    }
}

@Composable
private fun RoleBadge(role: UserRole) {
    val (bgColor, textColor) = when (role) {
        UserRole.ADMIN -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        UserRole.MANAGER -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        UserRole.STAFF -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = role.name,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
    }
}
