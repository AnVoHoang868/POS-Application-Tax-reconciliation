package com.pos.tax.reconciliation.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.network.SessionEvent
import kotlinx.coroutines.launch
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportMappingScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportPickScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportPreviewScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportResultScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.todo.ARG_TODO_FROM
import com.pos.tax.reconciliation.ui.feature.reconciliation.todo.ARG_TODO_RESULT
import com.pos.tax.reconciliation.ui.feature.reconciliation.todo.ARG_TODO_STATUS
import com.pos.tax.reconciliation.ui.feature.reconciliation.todo.ARG_TODO_TO
import com.pos.tax.reconciliation.ui.feature.reconciliation.todo.ReconTodoScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.manual.ManualScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.unverified.UnverifiedScreen
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.ARG_RECON_ID
import com.pos.tax.reconciliation.ui.feature.reconciliation.detail.ReconDetailScreen
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportViewModel
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.share.ShareDecision
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.share.StatementShareViewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.pos.tax.reconciliation.ui.feature.account.AccountScreen
import com.pos.tax.reconciliation.ui.feature.store.StoreProfileScreen
import com.pos.tax.reconciliation.ui.feature.account.transactions.AccountTransactionsScreen
import com.pos.tax.reconciliation.ui.feature.auth.changepassword.ChangePasswordScreen
import com.pos.tax.reconciliation.ui.feature.auth.forgot.ForgotPasswordScreen
import com.pos.tax.reconciliation.ui.feature.auth.login.LoginScreen
import com.pos.tax.reconciliation.ui.feature.auth.register.RegisterStoreScreen
import com.pos.tax.reconciliation.ui.feature.dashboard.DashboardScreen
import com.pos.tax.reconciliation.ui.feature.pos.cart.CartScreen
import com.pos.tax.reconciliation.ui.feature.pos.voucherpicker.VoucherPickerScreen
import com.pos.tax.reconciliation.ui.feature.pos.checkout.CheckoutScreen
import com.pos.tax.reconciliation.ui.feature.pos.invoices.InvoiceListScreen
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.ARG_INVOICE_ID
import com.pos.tax.reconciliation.ui.feature.pos.invoices.detail.InvoiceDetailScreen
import com.pos.tax.reconciliation.ui.feature.splash.SplashScreen
import com.pos.tax.reconciliation.ui.feature.profile.ProfileScreen
import com.pos.tax.reconciliation.ui.feature.staff.StaffListScreen
import com.pos.tax.reconciliation.ui.feature.customers.CustomerDetailScreen
import com.pos.tax.reconciliation.ui.feature.customers.CustomerFormScreen
import com.pos.tax.reconciliation.ui.feature.customers.CustomerListScreen
import com.pos.tax.reconciliation.ui.feature.imports.ImportsScreen
import com.pos.tax.reconciliation.ui.feature.imports.detail.ImportDetailScreen
import com.pos.tax.reconciliation.ui.feature.supplier_debts.SupplierDebtsScreen
import com.pos.tax.reconciliation.ui.feature.supplier_debts.detail.SupplierDebtDetailScreen
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormScreen
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.SupplierDetailScreen
import com.pos.tax.reconciliation.ui.feature.suppliers.form.SupplierFormScreen
import com.pos.tax.reconciliation.ui.feature.suppliers.list.SupplierListScreen
import com.pos.tax.reconciliation.ui.feature.vouchers.VoucherFormScreen
import com.pos.tax.reconciliation.ui.feature.vouchers.VoucherListScreen
import com.pos.tax.reconciliation.ui.feature.products.ProductsScreen
import com.pos.tax.reconciliation.ui.feature.products.categories.CategoriesScreen
import com.pos.tax.reconciliation.ui.feature.products.combo.ComboEditorScreen
import com.pos.tax.reconciliation.ui.feature.products.detail.ProductDetailScreen
import com.pos.tax.reconciliation.ui.feature.products.form.KEY_SCANNED_BARCODE
import com.pos.tax.reconciliation.ui.feature.imports.form.KEY_NEW_SUPPLIER_ID
import com.pos.tax.reconciliation.ui.feature.products.form.ProductFormScreen
import com.pos.tax.reconciliation.ui.feature.products.scanner.ScannerScreen
import com.pos.tax.reconciliation.ui.feature.returns.create.ARG_INVOICE_CODE as ARG_RETURN_INVOICE_CODE
import com.pos.tax.reconciliation.ui.feature.returns.create.ARG_INVOICE_ID as ARG_RETURN_INVOICE_ID
import com.pos.tax.reconciliation.ui.feature.returns.create.ReturnCreateScreen
import com.pos.tax.reconciliation.ui.feature.returns.detail.ARG_RETURN_ID
import com.pos.tax.reconciliation.ui.feature.returns.detail.ReturnDetailScreen
import com.pos.tax.reconciliation.ui.feature.returns.list.ReturnListScreen
import com.pos.tax.reconciliation.ui.feature.returns.lookup.ReturnLookupScreen
import com.pos.tax.reconciliation.ui.feature.stockcount.ARG_ADJUSTMENT_ID
import com.pos.tax.reconciliation.ui.feature.stockcount.detail.StockCountDetailScreen
import com.pos.tax.reconciliation.ui.feature.stockcount.form.StockCountFormScreen
import com.pos.tax.reconciliation.ui.feature.stockcount.list.StockCountListScreen
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_CREATE_TYPE
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_EXPENSE_ID
import com.pos.tax.reconciliation.ui.feature.cashbook.ARG_EXPENSE_TYPE
import com.pos.tax.reconciliation.ui.feature.cashbook.KEY_CREATED_CATEGORY_ID
import com.pos.tax.reconciliation.ui.feature.cashbook.KEY_POSTED_NOTICE
import com.pos.tax.reconciliation.ui.feature.warranty.ARG_INVOICE_DETAIL_ID
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyDetailScreen
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyNavResults
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyScanScreen
import com.pos.tax.reconciliation.ui.feature.warranty.WarrantyScreen
import com.pos.tax.reconciliation.ui.feature.cashbook.PostedNotice
import com.pos.tax.reconciliation.ui.feature.cashbook.categories.ExpenseCategoriesScreen
import com.pos.tax.reconciliation.ui.feature.cashbook.detail.ExpenseDetailScreen
import com.pos.tax.reconciliation.ui.feature.cashbook.form.ExpenseFormScreen
import com.pos.tax.reconciliation.ui.feature.cashbook.list.ExpenseListScreen
import com.pos.tax.reconciliation.ui.feature.cashbook.report.CashbookReportScreen

/**
 * Root navigation graph with animated page transitions (Slide + Fade)
 * matching modern Android navigation motion standards.
 */
@Composable
fun AppNavGraph(
    navController: NavHostController = rememberNavController()
) {
    val sessionViewModel: SessionViewModel = hiltViewModel()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    // M10: tệp sao kê nhận từ Zalo, email, trình duyệt (SEND/VIEW). Chưa đăng nhập, đang khóa hoặc đang ở màn đăng nhập,
    // đổi mật khẩu bắt buộc thì chờ; đủ điều kiện thì mở màn nhập sao kê; không có quyền thì xóa bản sao ngay.
    val shareViewModel: StatementShareViewModel = hiltViewModel()
    val shareDecision by shareViewModel.decision.collectAsStateWithLifecycle()
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentRoute = currentEntry?.destination?.route
    LaunchedEffect(shareDecision, currentRoute) {
        if (currentRoute == null || currentRoute in SHARE_WAIT_ROUTES) return@LaunchedEffect
        when (shareDecision) {
            ShareDecision.OPEN_IMPORT -> if (currentRoute !in RECON_IMPORT_ROUTES) {
                navController.navigate(ScreenDestination.ReconImportGraph.route) { launchSingleTop = true }
            }
            ShareDecision.DISCARD_NO_PERMISSION -> {
                shareViewModel.discard()
                // Chạy trên scope riêng: discard() đổi quyết định nên LaunchedEffect này bị hủy ngay sau đó.
                scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.recon_common_no_permission)) }
            }
            ShareDecision.NONE, ShareDecision.WAIT -> Unit
        }
    }

    // Xử lý toàn cục lỗi 401/403 (AGENT_FRONTEND 6.4)
    LaunchedEffect(Unit) {
        sessionViewModel.events.collect { event ->
            val route = navController.currentBackStackEntry?.destination?.route
            when (event) {
                is SessionEvent.SessionEnded -> {
                    sessionViewModel.endSession()
                    if (route != ScreenDestination.Login.route) {
                        navController.navigate(ScreenDestination.Login.route) {
                            popUpTo("root_graph") { inclusive = true }
                        }
                    }
                    // Token hết hạn lúc mở app (Splash) hoặc đã ở màn đăng nhập: về đăng nhập êm, không thông báo.
                    if (route != ScreenDestination.Login.route && route != ScreenDestination.Splash.route) {
                        scope.launch {
                            snackbarHostState.showSnackbar(event.message ?: context.getString(R.string.m1_session_ended))
                        }
                    }
                }
                SessionEvent.MustChangePassword -> {
                    if (route != ScreenDestination.ChangePasswordForced.route) {
                        navController.navigate(ScreenDestination.ChangePasswordForced.route) {
                            popUpTo("root_graph") { inclusive = true }
                        }
                    }
                }
                SessionEvent.PermissionDenied -> {
                    sessionViewModel.refreshPermissions()
                    scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.m1_permission_denied)) }
                }
                SessionEvent.SubscriptionReadOnly -> {
                    sessionViewModel.onSubscriptionReadOnly()
                    scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.m1_subscription_read_only)) }
                }
                is SessionEvent.EntitlementRequired ->
                    scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.m1_entitlement_required)) }
                is SessionEvent.QuotaExceeded ->
                    scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.m1_quota_exceeded)) }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
                },
                onNavigateToChangePassword = {
                    navController.navigate(ScreenDestination.ChangePasswordForced.route) {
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
                onLoginSuccess = { mustChangePassword ->
                    val target = if (mustChangePassword) {
                        ScreenDestination.ChangePasswordForced.route
                    } else {
                        ScreenDestination.Dashboard.route
                    }
                    navController.navigate(target) {
                        popUpTo(ScreenDestination.Login.route) { inclusive = true }
                    }
                },
                onNavigateToRegisterStore = {
                    navController.navigateSafely(ScreenDestination.RegisterStore.route)
                },
                onNavigateToForgotPassword = {
                    navController.navigateSafely(ScreenDestination.ForgotPassword.route)
                }
            )
        }

        composable(ScreenDestination.ForgotPassword.route) {
            ForgotPasswordScreen(
                onNavigateBack = { navController.popBackStackSafely() }
            )
        }

        composable(ScreenDestination.RegisterStore.route) {
            RegisterStoreScreen(
                onNavigateToLogin = {
                    navController.popBackStackSafely()
                },
                onRegistered = {
                    navController.navigate(ScreenDestination.Dashboard.route) {
                        popUpTo(ScreenDestination.Login.route) { inclusive = true }
                    }
                }
            )
        }

        composable(ScreenDestination.ChangePasswordForced.route) {
            ChangePasswordScreen(
                forced = true,
                onDone = {
                    navController.navigate(ScreenDestination.Dashboard.route) {
                        popUpTo("root_graph") { inclusive = true }
                    }
                },
                onNavigateBack = {}
            )
        }

        composable(ScreenDestination.ChangePassword.route) {
            ChangePasswordScreen(
                forced = false,
                onDone = { navController.popBackStack() },
                onNavigateBack = { navController.popBackStackSafely() }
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
                onNavigateToPosSale = { navController.navigateSafely(ScreenDestination.PosSale.route) },
                onNavigateToLogin = {
                    navController.navigate(ScreenDestination.Login.route) {
                        popUpTo(ScreenDestination.Dashboard.route) { inclusive = true }
                    }
                },
                onNavigateToAccounts = {
                    navController.navigateSafely(ScreenDestination.Accounts.route)
                },
                onNavigateToChangePassword = {
                    navController.navigateSafely(ScreenDestination.ChangePassword.route)
                },
                onNavigateToStoreProfile = {
                    navController.navigateSafely(ScreenDestination.StoreProfile.route)
                },
                onNavigateToStaff = { navController.navigateSafely(ScreenDestination.Staff.route) },
                onNavigateToProfile = { navController.navigateSafely(ScreenDestination.Profile.route) },
                onNavigateToProducts = { navController.navigateSafely(ScreenDestination.ProductList.route) },
                onNavigateToCustomers = { navController.navigateSafely(ScreenDestination.CustomerList.route) },
                onNavigateToVouchers = { navController.navigateSafely(ScreenDestination.VoucherList.route) },
                onNavigateToSuppliers = { navController.navigateSafely(ScreenDestination.SupplierList.route) },
                onNavigateToImportList = { navController.navigateSafely(ScreenDestination.ImportList.route) },
                onNavigateToReturns = { navController.navigateSafely(ScreenDestination.ReturnList.route) },
                onNavigateToWarranty = { navController.navigateSafely(ScreenDestination.Warranty.route) },
                onNavigateToStockCounts = { navController.navigateSafely(ScreenDestination.StockCountList.route) },
                onNavigateToSupplierDebts = { navController.navigateSafely(ScreenDestination.SupplierDebts.route) },
                onNavigateToExpenseForm = { type -> navController.navigateSafely(ScreenDestination.ExpenseForm.createRoute(type.code)) },
                onNavigateToExpenseList = { navController.navigateSafely(ScreenDestination.ExpenseList.route) },
                onNavigateToCashbookReport = { navController.navigateSafely(ScreenDestination.CashbookReport.route) },
                onNavigateToExpenseCategories = { navController.navigateSafely(ScreenDestination.ExpenseCategories.createRoute()) },
                onNavigateToReconImport = { accountId ->
                    // Có tài khoản (thẻ "Lần nhập gần nhất"): vào thẳng bước 1 với tài khoản đó chọn sẵn.
                    if (accountId == null) navController.navigateSafely(ScreenDestination.ReconImportGraph.route)
                    else navController.navigateSafely(ScreenDestination.ReconImport.createRoute(accountId))
                },
                onNavigateToReconTodo = { launch ->
                    navController.navigateSafely(
                        ScreenDestination.ReconTodo.createRoute(launch.results, launch.status, launch.fromIso, launch.toIso)
                    )
                },
                onNavigateToReconUnverified = { navController.navigateSafely(ScreenDestination.ReconUnverified.route) },
                onNavigateToReconManual = { navController.navigateSafely(ScreenDestination.ReconManual.route) }
            )
        }

        // M10-S1: nhập sao kê. Các bước (chọn tài khoản và tệp, xem trước, kết quả) dùng chung một ViewModel theo đồ thị con.
        navigation(
            startDestination = ScreenDestination.ReconImport.route,
            route = ScreenDestination.ReconImportGraph.route
        ) {
            composable(
                route = ScreenDestination.ReconImport.route,
                arguments = listOf(navArgument("accountId") { type = NavType.StringType; nullable = true; defaultValue = null })
            ) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(ScreenDestination.ReconImportGraph.route) }
                val viewModel: StatementImportViewModel = hiltViewModel(parent)
                ImportPickScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStackSafely() },
                    onOpenPreview = {
                        if (navController.currentDestination?.route == ScreenDestination.ReconImport.route) {
                            navController.navigateSafely(ScreenDestination.ReconImportPreview.route)
                        }
                    },
                    onOpenAccounts = { navController.navigateSafely(ScreenDestination.Accounts.route) },
                    onExit = { navController.popBackStack(ScreenDestination.ReconImportGraph.route, inclusive = true) },
                    onOpenMapping = { openReconMapping(navController) },
                    // Không popUpTo: Back từ màn nhập tay quay lại bước chọn tệp với lựa chọn còn nguyên.
                    onOpenManual = { navController.navigateSafely(ScreenDestination.ReconManual.route) },
                    preselectAccountId = entry.arguments?.getString("accountId")
                )
            }
            // Bước 2: chọn cột. Back về bước chọn tệp; "Tiếp tục" thành công sang xem trước (mục chọn cột vẫn nằm dưới).
            composable(route = ScreenDestination.ReconImportMapping.route) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(ScreenDestination.ReconImportGraph.route) }
                val viewModel: StatementImportViewModel = hiltViewModel(parent)
                ImportMappingScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        if (navController.currentDestination?.route == ScreenDestination.ReconImportMapping.route) {
                            navController.popBackStackSafely()
                        }
                    },
                    onOpenPreview = {
                        if (navController.currentDestination?.route == ScreenDestination.ReconImportMapping.route) {
                            navController.navigateSafely(ScreenDestination.ReconImportPreview.route)
                        }
                    },
                    onBackToPick = { popToReconPick(navController) },
                    onExit = { navController.popBackStack(ScreenDestination.ReconImportGraph.route, inclusive = true) }
                )
            }
            composable(route = ScreenDestination.ReconImportPreview.route) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(ScreenDestination.ReconImportGraph.route) }
                val viewModel: StatementImportViewModel = hiltViewModel(parent)
                ImportPreviewScreen(
                    viewModel = viewModel,
                    onNavigateBack = {
                        if (navController.currentDestination?.route == ScreenDestination.ReconImportPreview.route) {
                            navController.popBackStackSafely()
                        }
                    },
                    onOpenMapping = { openReconMapping(navController) },
                    onBackToPick = { popToReconPick(navController) },
                    // Không popUpTo ở đây: giữ mục đồ thị con trong ngăn xếp để ViewModel (kết quả ghi) không bị hủy. Back ở
                    // màn kết quả được chặn và đưa thẳng về tổng quan (không quay lại bước xem trước, tránh ghi lần hai).
                    onOpenResult = {
                        if (navController.currentDestination?.route == ScreenDestination.ReconImportPreview.route) {
                            navController.navigate(ScreenDestination.ReconImportResult.route)
                        }
                    },
                    onExit = { navController.popBackStack(ScreenDestination.ReconImportGraph.route, inclusive = true) }
                )
            }
            composable(route = ScreenDestination.ReconImportResult.route) { entry ->
                val parent = remember(entry) { navController.getBackStackEntry(ScreenDestination.ReconImportGraph.route) }
                val viewModel: StatementImportViewModel = hiltViewModel(parent)
                ImportResultScreen(
                    viewModel = viewModel,
                    onOpenTodo = {
                        // Rời hẳn luồng nhập (bản sao tệp đã xóa) và mở danh sách "Cần xử lý".
                        navController.navigate(ScreenDestination.ReconTodo.createRoute()) {
                            popUpTo(ScreenDestination.ReconImportGraph.route) { inclusive = true }
                        }
                    },
                    onExit = { navController.popBackStack(ScreenDestination.ReconImportGraph.route, inclusive = true) }
                )
            }
        }

        // M10-S3: danh sách giao dịch cần xử lý (bộ lọc ban đầu từ route) và chi tiết một giao dịch.
        composable(
            route = ScreenDestination.ReconTodo.route,
            arguments = listOf(
                navArgument(ARG_TODO_RESULT) { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument(ARG_TODO_STATUS) { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument(ARG_TODO_FROM) { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument(ARG_TODO_TO) { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) {
            ReconTodoScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenDetail = { id -> navController.navigateSafely(ScreenDestination.ReconDetail.createRoute(id)) },
                onOpenImport = { navController.navigateSafely(ScreenDestination.ReconImportGraph.route) }
            )
        }

        // M10-S4: khoản xác nhận thủ công quá hạn chưa thấy tiền về (chỉ đọc); "Mở hóa đơn" dùng route chi tiết hóa đơn M5.
        composable(route = ScreenDestination.ReconUnverified.route) {
            UnverifiedScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenInvoice = { id -> navController.navigateSafely(ScreenDestination.PosInvoiceDetail.createRoute(id)) },
                onOpenImport = { navController.navigateSafely(ScreenDestination.ReconImportGraph.route) }
            )
        }

        // M10-S5: nhập tay một giao dịch. "Xử lý ngay" mở S3 chi tiết và bỏ màn nhập tay khỏi ngăn xếp (không quay lại kết quả).
        composable(route = ScreenDestination.ReconManual.route) {
            ManualScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenAccounts = { navController.navigateSafely(ScreenDestination.Accounts.route) },
                onOpenDetail = { id ->
                    navController.navigate(ScreenDestination.ReconDetail.createRoute(id)) {
                        popUpTo(ScreenDestination.ReconManual.route) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = ScreenDestination.ReconDetail.route,
            arguments = listOf(navArgument(ARG_RECON_ID) { type = NavType.StringType })
        ) { entry ->
            // Danh mục thu khác vừa tạo ở màn danh mục M9 trả về qua savedStateHandle của mục này.
            val createdCategoryId by entry.savedStateHandle
                .getStateFlow<String?>(KEY_CREATED_CATEGORY_ID, null)
                .collectAsStateWithLifecycle()
            ReconDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenInvoice = { id -> navController.navigateSafely(ScreenDestination.PosInvoiceDetail.createRoute(id)) },
                onCreateCategory = {
                    navController.navigateSafely(ScreenDestination.ExpenseCategories.createRoute(ExpenseType.OTHER_INCOME.code))
                },
                createdCategoryId = createdCategoryId,
                onCreatedCategoryConsumed = { entry.savedStateHandle[KEY_CREATED_CATEGORY_ID] = null }
            )
        }

        // Sổ nợ nhà cung cấp: route riêng (không nằm trong khung Dashboard), mở từ menu Thêm.
        composable(route = ScreenDestination.SupplierDebts.route) {
            SupplierDebtsScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenDebt = { id -> navController.navigateSafely(ScreenDestination.SupplierDebtDetail.createRoute(id)) }
            )
        }

        composable(
            route = ScreenDestination.SupplierDebtDetail.route,
            arguments = listOf(navArgument("debtId") { type = NavType.StringType })
        ) {
            SupplierDebtDetailScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.PosSale.route) { entry ->
            // Mã vạch quét ở màn camera trả về qua savedStateHandle của mục này.
            val scanned by entry.savedStateHandle
                .getStateFlow<String?>(KEY_SCANNED_BARCODE, null)
                .collectAsStateWithLifecycle()
            CartScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onCheckout = { navController.navigateSafely(ScreenDestination.PosCheckout.route) },
                onOpenInvoices = { navController.navigateSafely(ScreenDestination.PosInvoices.route) },
                onScanBarcode = { navController.navigateSafely(ScreenDestination.Scanner.createRoute(pick = true)) },
                onOpenVoucherPicker = { navController.navigateSafely(ScreenDestination.PosVoucherPicker.route) },
                scannedBarcode = scanned,
                onScannedConsumed = { entry.savedStateHandle[KEY_SCANNED_BARCODE] = null }
            )
        }

        composable(route = ScreenDestination.PosVoucherPicker.route) {
            VoucherPickerScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.PosCheckout.route) {
            CheckoutScreen(
                onBack = { navController.popBackStackSafely() },
                // Chốt đơn xong: thay màn thanh toán bằng chi tiết hóa đơn để bấm Back không quay lại thanh toán.
                onInvoiceCreated = { id ->
                    navController.navigate(ScreenDestination.PosInvoiceDetail.createRoute(id)) {
                        popUpTo(ScreenDestination.PosCheckout.route) { inclusive = true }
                    }
                }
            )
        }

        composable(route = ScreenDestination.PosInvoices.route) {
            InvoiceListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenInvoice = { id -> navController.navigateSafely(ScreenDestination.PosInvoiceDetail.createRoute(id)) }
            )
        }

        composable(
            route = ScreenDestination.PosInvoiceDetail.route,
            arguments = listOf(navArgument(ARG_INVOICE_ID) { type = NavType.StringType })
        ) {
            InvoiceDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onReturnInvoice = { id, code ->
                    navController.navigateSafely(ScreenDestination.ReturnCreate.createRoute(id, code))
                }
            )
        }

        // M6: tra cứu bảo hành (W1), chi tiết (W2), quét (W3). W3 và W2 trả kết quả về W1 qua savedStateHandle (đọc một lần).
        composable(route = ScreenDestination.Warranty.route) { entry ->
            val handle = entry.savedStateHandle
            val scanned by handle.getStateFlow<String?>(KEY_WARRANTY_SCANNED, null).collectAsStateWithLifecycle()
            val manual by handle.getStateFlow(KEY_WARRANTY_MANUAL, false).collectAsStateWithLifecycle()
            val missing by handle.getStateFlow(KEY_WARRANTY_MISSING, false).collectAsStateWithLifecycle()
            WarrantyScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenDetail = { id -> navController.navigateSafely(ScreenDestination.WarrantyDetail.createRoute(id)) },
                onOpenScanner = { navController.navigateSafely(ScreenDestination.WarrantyScan.route) },
                results = WarrantyNavResults(scanned, manual, missing),
                onResultsConsumed = {
                    handle[KEY_WARRANTY_SCANNED] = null
                    handle[KEY_WARRANTY_MANUAL] = false
                    handle[KEY_WARRANTY_MISSING] = false
                }
            )
        }

        composable(
            route = ScreenDestination.WarrantyDetail.route,
            arguments = listOf(navArgument(ARG_INVOICE_DETAIL_ID) { type = NavType.StringType })
        ) {
            WarrantyDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onNotFound = {
                    // Có W1 phía dưới thì quay về kèm thông báo; mở độc lập thì ở lại màn "Không tìm thấy".
                    val previous = navController.previousBackStackEntry
                    if (previous?.destination?.route == ScreenDestination.Warranty.route) {
                        previous.savedStateHandle[KEY_WARRANTY_MISSING] = true
                        navController.popBackStackSafely()
                    }
                }
            )
        }

        composable(route = ScreenDestination.WarrantyScan.route) {
            WarrantyScanScreen(
                onResult = { code ->
                    val previous = navController.previousBackStackEntry
                    if (code == null) previous?.savedStateHandle?.set(KEY_WARRANTY_MANUAL, true)
                    else previous?.savedStateHandle?.set(KEY_WARRANTY_SCANNED, code)
                    navController.popBackStackSafely()
                },
                onNavigateBack = { navController.popBackStackSafely() }
            )
        }

        composable(route = ScreenDestination.ReturnList.route) {
            ReturnListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenReturn = { id -> navController.navigateSafely(ScreenDestination.ReturnDetail.createRoute(id)) },
                onCreateReturn = { navController.navigateSafely(ScreenDestination.ReturnLookup.route) }
            )
        }

        composable(route = ScreenDestination.ReturnLookup.route) {
            ReturnLookupScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onSelectInvoice = { id, code ->
                    navController.navigateSafely(ScreenDestination.ReturnCreate.createRoute(id, code))
                }
            )
        }

        composable(
            route = ScreenDestination.ReturnCreate.route,
            arguments = listOf(
                navArgument(ARG_RETURN_INVOICE_ID) { type = NavType.StringType },
                navArgument(ARG_RETURN_INVOICE_CODE) { type = NavType.StringType; defaultValue = "" }
            )
        ) {
            ReturnCreateScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                // Lập xong: thay màn lập phiếu bằng chi tiết phiếu để Back không quay lại form đã gửi.
                onReturnCreated = { id ->
                    navController.navigate(ScreenDestination.ReturnDetail.createRoute(id)) {
                        popUpTo(ScreenDestination.ReturnCreate.route) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = ScreenDestination.ReturnDetail.route,
            arguments = listOf(navArgument(ARG_RETURN_ID) { type = NavType.StringType })
        ) {
            ReturnDetailScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.StockCountList.route) {
            StockCountListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenAdjustment = { id -> navController.navigateSafely(ScreenDestination.StockCountDetail.createRoute(id)) },
                onCreateAdjustment = { navController.navigateSafely(ScreenDestination.StockCountForm.createRoute()) }
            )
        }

        composable(
            route = ScreenDestination.StockCountForm.route,
            arguments = listOf(
                navArgument(ARG_ADJUSTMENT_ID) { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { entry ->
            // Mã vạch quét ở màn camera trả về qua savedStateHandle của mục này.
            val scanned by entry.savedStateHandle
                .getStateFlow<String?>(KEY_SCANNED_BARCODE, null)
                .collectAsStateWithLifecycle()
            StockCountFormScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onSaved = { id ->
                    navController.navigate(ScreenDestination.StockCountDetail.createRoute(id)) {
                        popUpTo(ScreenDestination.StockCountForm.route) { inclusive = true }
                    }
                },
                onScanBarcode = { navController.navigateSafely(ScreenDestination.Scanner.createRoute(pick = true)) },
                scannedBarcode = scanned,
                onScannedConsumed = { entry.savedStateHandle[KEY_SCANNED_BARCODE] = null }
            )
        }

        composable(
            route = ScreenDestination.StockCountDetail.route,
            arguments = listOf(navArgument(ARG_ADJUSTMENT_ID) { type = NavType.StringType })
        ) {
            StockCountDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onEdit = { id -> navController.navigateSafely(ScreenDestination.StockCountForm.createRoute(id)) }
            )
        }

        // M9: thu chi và sổ quỹ nội bộ, mở từ nhóm "Thu chi & Sổ quỹ" trong menu Thêm (không có tab thanh dưới).
        composable(route = ScreenDestination.ExpenseList.route) { entry ->
            // Thông báo "Đã ghi phiếu" từ form lập phiếu, truyền qua savedStateHandle của mục này.
            val posted by entry.savedStateHandle.getStateFlow<PostedNotice?>(KEY_POSTED_NOTICE, null).collectAsStateWithLifecycle()
            ExpenseListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenExpense = { id -> navController.navigateSafely(ScreenDestination.ExpenseDetail.createRoute(id)) },
                onCreateExpense = { type -> navController.navigateSafely(ScreenDestination.ExpenseForm.createRoute(type.code)) },
                onOpenReport = { navController.navigateSafely(ScreenDestination.CashbookReport.route) },
                onOpenCategories = { navController.navigateSafely(ScreenDestination.ExpenseCategories.createRoute()) },
                postedNotice = posted,
                onPostedNoticeConsumed = { entry.savedStateHandle[KEY_POSTED_NOTICE] = null }
            )
        }

        composable(
            route = ScreenDestination.ExpenseForm.route,
            arguments = listOf(navArgument(ARG_EXPENSE_TYPE) { type = NavType.StringType })
        ) { entry ->
            // Danh mục vừa tạo ở màn danh mục trả về qua savedStateHandle của mục này.
            val createdCategoryId by entry.savedStateHandle
                .getStateFlow<String?>(KEY_CREATED_CATEGORY_ID, null)
                .collectAsStateWithLifecycle()
            // Ghi xong: về danh sách phiếu; nếu danh sách chưa có ngay dưới thì thay form bằng danh sách.
            val backToList = { notice: PostedNotice? -> navController.backToExpenseList(notice) }
            ExpenseFormScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onCreated = { notice -> backToList(notice) },
                onNavigateToList = { backToList(null) },
                onCreateCategory = { type ->
                    navController.navigateSafely(ScreenDestination.ExpenseCategories.createRoute(type.code))
                },
                createdCategoryId = createdCategoryId,
                onCreatedCategoryConsumed = { entry.savedStateHandle[KEY_CREATED_CATEGORY_ID] = null }
            )
        }

        composable(
            route = ScreenDestination.ExpenseDetail.route,
            arguments = listOf(navArgument(ARG_EXPENSE_ID) { type = NavType.StringType })
        ) {
            ExpenseDetailScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(
            route = ScreenDestination.ExpenseCategories.route,
            arguments = listOf(
                navArgument(ARG_CREATE_TYPE) { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) {
            ExpenseCategoriesScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onReturnCreated = { id ->
                    // Về form lập phiếu và chọn sẵn danh mục vừa tạo.
                    navController.previousBackStackEntry?.savedStateHandle?.set(KEY_CREATED_CATEGORY_ID, id)
                    navController.popBackStack()
                }
            )
        }

        composable(route = ScreenDestination.CashbookReport.route) {
            CashbookReportScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenExpense = { id -> navController.navigateSafely(ScreenDestination.ExpenseDetail.createRoute(id)) }
            )
        }

        composable(route = ScreenDestination.CustomerList.route) {
            CustomerListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenCustomer = { id -> navController.navigateSafely(ScreenDestination.CustomerDetail.createRoute(id)) },
                onAddCustomer = { navController.navigateSafely(ScreenDestination.CustomerForm.createRoute()) }
            )
        }

        composable(
            route = ScreenDestination.CustomerDetail.route,
            arguments = listOf(navArgument("customerId") { type = NavType.StringType })
        ) {
            CustomerDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onEdit = { id -> navController.navigateSafely(ScreenDestination.CustomerForm.createRoute(id)) }
            )
        }

        composable(
            route = ScreenDestination.CustomerForm.route,
            arguments = listOf(
                navArgument("customerId") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) {
            CustomerFormScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.ImportList.route) {
            ImportsScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenReceipt = { id -> navController.navigateSafely(ScreenDestination.ImportDetail.createRoute(id)) },
                onCreateReceipt = { navController.navigateSafely(ScreenDestination.ImportForm.route) }
            )
        }

        composable(
            route = ScreenDestination.ImportDetail.route,
            arguments = listOf(navArgument("receiptId") { type = NavType.StringType })
        ) {
            ImportDetailScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.ImportForm.route) { entry ->
            val newSupplierId by entry.savedStateHandle
                .getStateFlow<String?>(KEY_NEW_SUPPLIER_ID, null)
                .collectAsStateWithLifecycle()
            val scanned by entry.savedStateHandle
                .getStateFlow<String?>(KEY_SCANNED_BARCODE, null)
                .collectAsStateWithLifecycle()
            ImportFormScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onAddSupplier = { navController.navigateSafely(ScreenDestination.SupplierForm.createRoute()) },
                onScanBarcode = { navController.navigateSafely(ScreenDestination.Scanner.createRoute(pick = true)) },
                newSupplierId = newSupplierId,
                onNewSupplierConsumed = { entry.savedStateHandle[KEY_NEW_SUPPLIER_ID] = null },
                scannedBarcode = scanned,
                onScannedConsumed = { entry.savedStateHandle[KEY_SCANNED_BARCODE] = null }
            )
        }

        composable(route = ScreenDestination.SupplierList.route) {
            SupplierListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenSupplier = { id -> navController.navigateSafely(ScreenDestination.SupplierDetail.createRoute(id)) },
                onAddSupplier = { navController.navigateSafely(ScreenDestination.SupplierForm.createRoute()) }
            )
        }

        composable(
            route = ScreenDestination.SupplierDetail.route,
            arguments = listOf(navArgument("supplierId") { type = NavType.StringType })
        ) {
            SupplierDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onEdit = { id -> navController.navigateSafely(ScreenDestination.SupplierForm.createRoute(id)) },
                onOpenDebt = { id -> navController.navigateSafely(ScreenDestination.SupplierDebtDetail.createRoute(id)) }
            )
        }

        composable(
            route = ScreenDestination.SupplierForm.route,
            arguments = listOf(
                navArgument("supplierId") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) {
            SupplierFormScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onSaved = { id ->
                    // Màn trước (nếu là phiếu nhập) nhận nhà cung cấp vừa thêm để chọn luôn.
                    navController.previousBackStackEntry?.savedStateHandle?.set(KEY_NEW_SUPPLIER_ID, id)
                    navController.popBackStack()
                }
            )
        }

        composable(route = ScreenDestination.VoucherList.route) {
            VoucherListScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenVoucher = { id -> navController.navigateSafely(ScreenDestination.VoucherForm.createRoute(id)) },
                onAddVoucher = { navController.navigateSafely(ScreenDestination.VoucherForm.createRoute()) }
            )
        }

        composable(
            route = ScreenDestination.VoucherForm.route,
            arguments = listOf(
                navArgument("voucherId") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) {
            VoucherFormScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.Profile.route) {
            ProfileScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onNavigateToChangePassword = { navController.navigateSafely(ScreenDestination.ChangePassword.route) }
            )
        }

        composable(route = ScreenDestination.Staff.route) {
            StaffListScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.StoreProfile.route) {
            StoreProfileScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(
            route = ScreenDestination.Accounts.route
        ) {
            AccountScreen(
                onNavigateBack = {
                    navController.popBackStackSafely()
                },
                onNavigateToTransactions = { accountId, _ ->
                    navController.navigateSafely(ScreenDestination.AccountTransactions.createRoute(accountId))
                }
            )
        }

        composable(
            route = ScreenDestination.AccountTransactions.route,
            arguments = listOf(navArgument("accountId") { type = NavType.StringType })
        ) {
            AccountTransactionsScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(route = ScreenDestination.ProductList.route) {
            ProductsScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onOpenProduct = { id -> navController.navigateSafely(ScreenDestination.ProductDetail.createRoute(id)) },
                onAddProduct = { navController.navigateSafely(ScreenDestination.ProductForm.createRoute()) },
                onScan = { navController.navigateSafely(ScreenDestination.Scanner.createRoute(pick = false)) },
                onOpenCategories = { navController.navigateSafely(ScreenDestination.Categories.route) }
            )
        }

        composable(route = ScreenDestination.Categories.route) {
            CategoriesScreen(onNavigateBack = { navController.popBackStackSafely() })
        }

        composable(
            route = ScreenDestination.ProductDetail.route,
            arguments = listOf(navArgument("productId") { type = NavType.StringType })
        ) {
            ProductDetailScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onEdit = { id -> navController.navigateSafely(ScreenDestination.ProductForm.createRoute(productId = id)) },
                onEditCombo = { id -> navController.navigateSafely(ScreenDestination.ComboEditor.createRoute(id)) }
            )
        }

        composable(
            route = ScreenDestination.ProductForm.route,
            arguments = listOf(
                navArgument("productId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("barcode") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { entry ->
            // Mã vạch từ màn quét trả về qua savedStateHandle của mục back stack (không phải của ViewModel).
            val scanned by entry.savedStateHandle
                .getStateFlow<String?>(KEY_SCANNED_BARCODE, null)
                .collectAsStateWithLifecycle()
            ProductFormScreen(
                scannedBarcode = scanned,
                onScannedConsumed = { entry.savedStateHandle[KEY_SCANNED_BARCODE] = null },
                onNavigateBack = { navController.popBackStackSafely() },
                onScanBarcode = { navController.navigateSafely(ScreenDestination.Scanner.createRoute(pick = true)) },
                onSaved = { id, openCombo ->
                    if (openCombo) {
                        navController.navigateSafely(ScreenDestination.ComboEditor.createRoute(id)) {
                            popUpTo(ScreenDestination.ProductForm.route) { inclusive = true }
                        }
                    } else {
                        navController.popBackStack()
                    }
                }
            )
        }

        composable(
            route = ScreenDestination.ComboEditor.route,
            arguments = listOf(navArgument("productId") { type = NavType.StringType })
        ) {
            ComboEditorScreen(
                onNavigateBack = { navController.popBackStackSafely() },
                onSaved = { navController.popBackStack() }
            )
        }

        composable(
            route = ScreenDestination.Scanner.route,
            arguments = listOf(navArgument("pick") { type = NavType.BoolType; defaultValue = false })
        ) { entry ->
            val pickMode = entry.arguments?.getBoolean("pick") ?: false
            ScannerScreen(
                pickMode = pickMode,
                onNavigateBack = { navController.popBackStackSafely() },
                onPicked = { code ->
                    navController.previousBackStackEntry?.savedStateHandle?.set(KEY_SCANNED_BARCODE, code)
                    navController.popBackStack()
                },
                onOpenProduct = { id ->
                    navController.navigateSafely(ScreenDestination.ProductDetail.createRoute(id)) {
                        popUpTo(ScreenDestination.Scanner.route) { inclusive = true }
                    }
                },
                onAddProduct = { code ->
                    navController.navigateSafely(ScreenDestination.ProductForm.createRoute(barcode = code)) {
                        popUpTo(ScreenDestination.Scanner.route) { inclusive = true }
                    }
                }
            )
        }
    }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/** Màn đăng nhập, đăng ký, quên và đổi mật khẩu bắt buộc: tệp chia sẻ phải chờ qua các màn này (thiết kế M10 mục 3.4). */
private val SHARE_WAIT_ROUTES = setOf(
    ScreenDestination.Splash.route,
    ScreenDestination.Login.route,
    ScreenDestination.RegisterStore.route,
    ScreenDestination.ForgotPassword.route,
    ScreenDestination.ChangePasswordForced.route
)

/** Các đích của luồng nhập sao kê: đã ở trong luồng thì ViewModel tự nhận tệp mới, không điều hướng thêm. */
private val RECON_IMPORT_ROUTES = setOf(
    ScreenDestination.ReconImport.route,
    ScreenDestination.ReconImportMapping.route,
    ScreenDestination.ReconImportPreview.route,
    ScreenDestination.ReconImportResult.route
)

private const val KEY_WARRANTY_SCANNED = "scanned_code"
private const val KEY_WARRANTY_MANUAL = "scan_manual"
private const val KEY_WARRANTY_MISSING = "warranty_detail_missing"

/** Từ bước chọn cột hoặc xem trước về bước chọn tệp (bỏ mọi bước ở giữa); không làm gì nếu đang ở màn khác. */
private fun popToReconPick(navController: NavHostController) {
    val route = navController.currentDestination?.route
    if (route == ScreenDestination.ReconImportPreview.route || route == ScreenDestination.ReconImportMapping.route) {
        navController.popBackStack(ScreenDestination.ReconImport.route, inclusive = false)
    }
}

/**
 * Mở bước chọn cột (máy chủ trả IMPORT_MAPPING_REQUIRED, hoặc "Chọn lại cột"). Từ màn xem trước: nếu bước chọn cột đã nằm dưới
 * trong ngăn xếp thì quay lại đó, chưa có thì thay màn xem trước bằng bước chọn cột (Back từ đó về bước chọn tệp).
 */
private fun openReconMapping(navController: NavHostController) {
    when (navController.currentDestination?.route) {
        ScreenDestination.ReconImportMapping.route -> Unit
        ScreenDestination.ReconImportPreview.route ->
            if (!navController.popBackStack(ScreenDestination.ReconImportMapping.route, inclusive = false)) {
                navController.navigate(ScreenDestination.ReconImportMapping.route) {
                    popUpTo(ScreenDestination.ReconImportPreview.route) { inclusive = true }
                    launchSingleTop = true
                }
            }
        ScreenDestination.ReconImport.route -> navController.navigateSafely(ScreenDestination.ReconImportMapping.route)
    }
}
