package com.pos.tax.reconciliation.ui.feature.staff

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.security.Permissions

@Composable
fun permissionLabel(flag: String): String {
    val res = when (flag) {
        "sale.create" -> R.string.m1_perm_sale_create
        "price.override" -> R.string.m1_perm_price_override
        "discount.manual" -> R.string.m1_perm_discount_manual
        "payment.confirm_manual" -> R.string.m1_perm_payment_confirm_manual
        "return.create" -> R.string.m1_perm_return_create
        "return.approve" -> R.string.m1_perm_return_approve
        "product.write" -> R.string.m1_perm_product_write
        "customer.manage" -> R.string.m1_perm_customer_manage
        "import.create" -> R.string.m1_perm_import_create
        "debt.pay" -> R.string.m1_perm_debt_pay
        "stock.count" -> R.string.m1_perm_stock_count
        "stock.adjust.approve" -> R.string.m1_perm_stock_adjust_approve
        "cashbook.write" -> R.string.m1_perm_cashbook_write
        "account.manage" -> R.string.m1_perm_account_manage
        "reconciliation.manage" -> R.string.m1_perm_reconciliation_manage
        "report.view" -> R.string.m1_perm_report_view
        Permissions.TAX_VIEW -> R.string.m1_perm_tax_view
        Permissions.TAX_MANAGE -> R.string.m1_perm_tax_manage
        "ai.use" -> R.string.m1_perm_ai_use
        "user.manage" -> R.string.m1_perm_user_manage
        else -> null
    }
    return if (res != null) stringResource(id = res) else flag
}
