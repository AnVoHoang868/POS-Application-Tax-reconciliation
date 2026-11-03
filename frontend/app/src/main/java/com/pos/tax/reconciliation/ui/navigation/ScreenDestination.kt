package com.pos.tax.reconciliation.ui.navigation

sealed class ScreenDestination(val route: String) {
    // Standalone Screens
    data object Splash : ScreenDestination("splash")
    data object Login : ScreenDestination("login")
    data object RegisterStore : ScreenDestination("register_store")
    data object ForgotPassword : ScreenDestination("forgot_password")
    data object ChangePasswordForced : ScreenDestination("change_password_forced")
    data object ChangePassword : ScreenDestination("change_password")
    data object Dashboard : ScreenDestination("dashboard")
    data object Accounts : ScreenDestination("accounts")
    data object StoreProfile : ScreenDestination("store_profile")
    data object Staff : ScreenDestination("staff")
    data object Profile : ScreenDestination("profile")
    data object VoucherList : ScreenDestination("vouchers")
    data object VoucherForm : ScreenDestination("voucher_form?voucherId={voucherId}") {
        fun createRoute(voucherId: String? = null): String =
            if (voucherId == null) "voucher_form" else "voucher_form?voucherId=${android.net.Uri.encode(voucherId)}"
    }
    data object CustomerList : ScreenDestination("customers")
    data object CustomerDetail : ScreenDestination("customers/{customerId}") {
        fun createRoute(customerId: String) = "customers/$customerId"
    }
    data object CustomerForm : ScreenDestination("customer_form?customerId={customerId}") {
        fun createRoute(customerId: String? = null): String =
            if (customerId == null) "customer_form" else "customer_form?customerId=${android.net.Uri.encode(customerId)}"
    }
    data object SupplierList : ScreenDestination("suppliers")
    data object SupplierDetail : ScreenDestination("suppliers/{supplierId}") {
        fun createRoute(supplierId: String) = "suppliers/$supplierId"
    }
    data object SupplierForm : ScreenDestination("supplier_form?supplierId={supplierId}") {
        fun createRoute(supplierId: String? = null): String =
            if (supplierId == null) "supplier_form" else "supplier_form?supplierId=$supplierId"
    }
    data object ImportList : ScreenDestination("import_receipts")
    data object ImportDetail : ScreenDestination("import_receipts/{receiptId}") {
        fun createRoute(receiptId: String) = "import_receipts/${android.net.Uri.encode(receiptId)}"
    }
    data object ImportForm : ScreenDestination("import_receipt_form")
    data object AccountTransactions : ScreenDestination("accounts/{accountId}/transactions") {
        fun createRoute(accountId: String) = "accounts/$accountId/transactions"
    }

    data object ProductList : ScreenDestination("product_list")
    data object Categories : ScreenDestination("categories")
    data object ProductDetail : ScreenDestination("products/{productId}") {
        fun createRoute(productId: String) = "products/$productId"
    }
    data object ProductForm : ScreenDestination("product_form?productId={productId}&barcode={barcode}") {
        fun createRoute(productId: String? = null, barcode: String? = null): String {
            val params = buildList {
                if (productId != null) add("productId=${android.net.Uri.encode(productId)}")
                if (barcode != null) add("barcode=${android.net.Uri.encode(barcode)}")
            }
            return if (params.isEmpty()) "product_form" else "product_form?" + params.joinToString("&")
        }
    }
    data object ComboEditor : ScreenDestination("products/{productId}/combo") {
        fun createRoute(productId: String) = "products/$productId/combo"
    }
    data object Scanner : ScreenDestination("scanner?pick={pick}") {
        fun createRoute(pick: Boolean = false) = "scanner?pick=$pick"
    }

    data object PosSale : ScreenDestination("pos_sale")
    data object PosVoucherPicker : ScreenDestination("pos_voucher_picker")
    data object PosCheckout : ScreenDestination("pos_checkout")
    data object SupplierDebtDetail : ScreenDestination("supplier_debt_detail/{debtId}") {
        fun createRoute(debtId: String) = "supplier_debt_detail/${android.net.Uri.encode(debtId)}"
    }
    data object PosInvoices : ScreenDestination("pos_invoices")
    data object PosInvoiceDetail : ScreenDestination("pos_invoices/{invoiceId}") {
        fun createRoute(invoiceId: String) = "pos_invoices/${android.net.Uri.encode(invoiceId)}"
    }

    // M8: trả hàng
    data object ReturnList : ScreenDestination("returns")
    data object ReturnLookup : ScreenDestination("returns/lookup")
    data object ReturnCreate : ScreenDestination("returns/new/{invoiceId}?code={code}") {
        fun createRoute(invoiceId: String, invoiceCode: String): String =
            "returns/new/${android.net.Uri.encode(invoiceId)}?code=${android.net.Uri.encode(invoiceCode)}"
    }
    data object ReturnDetail : ScreenDestination("returns/detail/{returnId}") {
        fun createRoute(returnId: String) = "returns/detail/${android.net.Uri.encode(returnId)}"
    }

    // M8: kiểm kê kho
    data object StockCountList : ScreenDestination("stock_counts")
    data object StockCountForm : ScreenDestination("stock_count_form?adjustmentId={adjustmentId}") {
        fun createRoute(adjustmentId: String? = null): String =
            if (adjustmentId == null) "stock_count_form"
            else "stock_count_form?adjustmentId=${android.net.Uri.encode(adjustmentId)}"
    }
    data object StockCountDetail : ScreenDestination("stock_counts/{adjustmentId}") {
        fun createRoute(adjustmentId: String) = "stock_counts/${android.net.Uri.encode(adjustmentId)}"
    }

    // M9: thu chi và sổ quỹ nội bộ (mở từ nhóm "Thu chi & Sổ quỹ" trong menu Thêm, không có tab thanh dưới)
    data object ExpenseList : ScreenDestination("cashbook_expenses")
    data object ExpenseForm : ScreenDestination("expense_form/{type}") {
        fun createRoute(type: String) = "expense_form/${android.net.Uri.encode(type)}"
    }
    data object ExpenseDetail : ScreenDestination("expenses/{expenseId}") {
        fun createRoute(expenseId: String) = "expenses/${android.net.Uri.encode(expenseId)}"
    }
    data object ExpenseCategories : ScreenDestination("expense_categories?createType={createType}") {
        fun createRoute(createType: String? = null): String =
            if (createType == null) "expense_categories"
            else "expense_categories?createType=${android.net.Uri.encode(createType)}"
    }
    data object CashbookReport : ScreenDestination("cashbook_report")

    // Internal Dashboard Tabs
    data object Overview : ScreenDestination("overview")
    data object Pos : ScreenDestination("pos")
    data object Warranty : ScreenDestination("warranty")
    data object WarrantyDetail : ScreenDestination("warranty_detail/{invoiceDetailId}") {
        fun createRoute(invoiceDetailId: String) = "warranty_detail/${android.net.Uri.encode(invoiceDetailId)}"
    }
    data object WarrantyScan : ScreenDestination("warranty_scan")
    data object SupplierDebts : ScreenDestination("supplier_debts")
    data object Reconciliation : ScreenDestination("reconciliation")

    // M10: nhập sao kê (đồ thị con dùng chung một ViewModel). Tệp nhận từ ứng dụng khác đi qua ViewModel, không nằm trong route.
    data object ReconImportGraph : ScreenDestination("recon_import_graph")
    /** Bước 1; `accountId` (không bắt buộc) chọn sẵn tài khoản khi mở từ thẻ "Lần nhập gần nhất" (mã nội bộ, không phải số tài khoản). */
    data object ReconImport : ScreenDestination("recon_import?accountId={accountId}") {
        fun createRoute(accountId: String?): String =
            if (accountId == null) "recon_import" else "recon_import?accountId=${android.net.Uri.encode(accountId)}"
    }
    /** Bước 2 (chọn cột): chỉ vào khi máy chủ trả IMPORT_MAPPING_REQUIRED hoặc khi bấm "Chọn lại cột" (m10-design 1.4). */
    data object ReconImportMapping : ScreenDestination("recon_import_mapping")
    data object ReconImportPreview : ScreenDestination("recon_import_preview")
    data object ReconImportResult : ScreenDestination("recon_import_result")

    // M10-S3: danh sách "Cần xử lý" (bộ lọc ban đầu từ thẻ tổng quan) và chi tiết một giao dịch. Route chỉ chứa mã nội bộ và
    // bộ lọc, không có tên đối tác hay số tiền.
    data object ReconTodo : ScreenDestination("recon_todo?result={result}&status={status}&from={from}&to={to}") {
        fun createRoute(result: String? = null, status: String? = null, from: String? = null, to: String? = null): String {
            val params = buildList {
                if (result != null) add("result=${android.net.Uri.encode(result)}")
                if (status != null) add("status=${android.net.Uri.encode(status)}")
                if (from != null) add("from=${android.net.Uri.encode(from)}")
                if (to != null) add("to=${android.net.Uri.encode(to)}")
            }
            return if (params.isEmpty()) "recon_todo" else "recon_todo?${params.joinToString("&")}"
        }
    }
    data object ReconDetail : ScreenDestination("recon_todo/{reconciliationId}") {
        fun createRoute(reconciliationId: String) = "recon_todo/${android.net.Uri.encode(reconciliationId)}"
    }
    /** M10-S4 "Chưa thấy tiền về" (chỉ đọc). Route không có đối số. */
    data object ReconUnverified : ScreenDestination("recon_unverified")

    /** M10-S5 nhập tay một giao dịch. Route không có đối số: id giao dịch sinh trong ViewModel, không nằm trong route. */
    data object ReconManual : ScreenDestination("recon_manual")
    data object Reports : ScreenDestination("reports")
    data object Tax : ScreenDestination("tax")
    data object AiChat : ScreenDestination("ai_chat")
    data object MoreMenu : ScreenDestination("more_menu")
}
