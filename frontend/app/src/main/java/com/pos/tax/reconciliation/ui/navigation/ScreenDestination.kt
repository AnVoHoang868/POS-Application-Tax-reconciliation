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
        fun createRoute(supplierId: Long) = "suppliers/$supplierId"
    }
    data object SupplierForm : ScreenDestination("supplier_form?supplierId={supplierId}") {
        fun createRoute(supplierId: Long? = null): String =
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
    data object PosInvoices : ScreenDestination("pos_invoices")
    data object PosInvoiceDetail : ScreenDestination("pos_invoices/{invoiceId}") {
        fun createRoute(invoiceId: String) = "pos_invoices/${android.net.Uri.encode(invoiceId)}"
    }

    // Internal Dashboard Tabs
    data object Overview : ScreenDestination("overview")
    data object Pos : ScreenDestination("pos")
    data object Warranty : ScreenDestination("warranty")
    data object SupplierDebts : ScreenDestination("supplier_debts")
    data object Reconciliation : ScreenDestination("reconciliation")
    data object Reports : ScreenDestination("reports")
    data object Tax : ScreenDestination("tax")
    data object AiChat : ScreenDestination("ai_chat")
    data object MoreMenu : ScreenDestination("more_menu")
}
