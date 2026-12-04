package com.pos.tax.reconciliation.ui.navigation

import com.pos.tax.reconciliation.domain.model.reports.ReportRange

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
    /** [readOnly] opens the view-only mode used by the reports (no action buttons). */
    data object PosInvoiceDetail : ScreenDestination("pos_invoices/{invoiceId}?readOnly={readOnly}") {
        fun createRoute(invoiceId: String, readOnly: Boolean = false): String =
            "pos_invoices/${android.net.Uri.encode(invoiceId)}" + if (readOnly) "?readOnly=true" else ""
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

    // Report sub screens, opened from the Overview tab; the period travels as `from`/`to` (yyyy-MM-dd).
    data object ReportRevenue : ScreenDestination("report_revenue?from={from}&to={to}") {
        fun createRoute(range: ReportRange) = "report_revenue?${periodQuery(range)}"
    }
    data object ReportProfitLoss : ScreenDestination("report_profit_loss?from={from}&to={to}") {
        fun createRoute(range: ReportRange) = "report_profit_loss?${periodQuery(range)}"
    }
    data object ReportCashflow : ScreenDestination("report_cashflow?from={from}&to={to}") {
        fun createRoute(range: ReportRange) = "report_cashflow?${periodQuery(range)}"
    }
    data object ReportProducts : ScreenDestination("report_products?from={from}&to={to}") {
        fun createRoute(range: ReportRange) = "report_products?${periodQuery(range)}"
    }
    data object ReportInventory : ScreenDestination("report_inventory")
    data object ReportProductInvoices : ScreenDestination("report_product_invoices/{productId}?productName={productName}&from={from}&to={to}") {
        fun createRoute(productId: String, productName: String, range: ReportRange) =
            "report_product_invoices/${android.net.Uri.encode(productId)}?productName=${android.net.Uri.encode(productName)}&${periodQuery(range)}"
    }
    data object Tax : ScreenDestination("tax")
    data object TaxProfile : ScreenDestination("tax_profile/{year}") {
        fun createRoute(year: Int) = "tax_profile/$year"
    }
    data object TaxDeclarations : ScreenDestination("tax_declarations?year={year}") {
        fun createRoute(year: Int? = null) = if (year == null) "tax_declarations" else "tax_declarations?year=$year"
    }
    data object TaxDeclaration : ScreenDestination("tax_declaration/{declarationId}?notice={notice}") {
        fun createRoute(id: String, notice: String? = null): String =
            "tax_declaration/${android.net.Uri.encode(id)}" + (notice?.let { "?notice=${android.net.Uri.encode(it)}" } ?: "")
    }
    data object TaxDeclarationPreview : ScreenDestination("tax_declaration_preview?year={year}&type={type}&no={no}") {
        fun createRoute(year: Int, type: String, no: Int) = "tax_declaration_preview?year=$year&type=${android.net.Uri.encode(type)}&no=$no"
    }
    data object TaxEinvoices : ScreenDestination("tax_einvoices?status={status}") {
        fun createRoute(status: String? = null) = if (status.isNullOrBlank()) "tax_einvoices" else "tax_einvoices?status=${android.net.Uri.encode(status)}"
    }
    data object TaxEinvoice : ScreenDestination("tax_einvoice/{einvoiceId}") {
        fun createRoute(id: String) = "tax_einvoice/${android.net.Uri.encode(id)}"
    }
    data object TaxEinvoiceMissing : ScreenDestination("tax_einvoice_missing?year={year}") {
        fun createRoute(year: Int? = null) = if (year == null) "tax_einvoice_missing" else "tax_einvoice_missing?year=$year"
    }
    data object TaxBooks : ScreenDestination("tax_books")
    data object TaxBook : ScreenDestination("tax_book/{code}") {
        fun createRoute(code: String) = "tax_book/${android.net.Uri.encode(code)}"
    }
    data object TaxEinvoiceSetup : ScreenDestination("tax_einvoice_setup")
    data object TaxEinvoiceReconcile : ScreenDestination("tax_einvoice_reconcile")
    data object AiChat : ScreenDestination("ai_chat")
    data object Notifications : ScreenDestination("notifications")

    /** Màn Đối soát độc lập (có nút Back), mở từ tab thanh dưới hoặc từ thông báo; tab "reconciliation" chỉ là lối vào. */
    data object ReconciliationPage : ScreenDestination("reconciliation_page")
    data object MoreMenu : ScreenDestination("more_menu")
}

/** `from=yyyy-MM-dd&to=yyyy-MM-dd` of a report period (Vietnam days), the query of every period-based report route. */
private fun periodQuery(range: ReportRange) = "from=${range.from.toIso()}&to=${range.to.toIso()}"
