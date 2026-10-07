package com.pos.tax.reconciliation.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Cờ quyền khớp SYSTEM_SPECIFICATION 3.1. Giao diện kiểm tra cờ, không so tên vai trò. */
object Permissions {
    const val SALE_CREATE = "sale.create"
    const val PRICE_OVERRIDE = "price.override"
    const val DISCOUNT_MANUAL = "discount.manual"
    const val PAYMENT_CONFIRM_MANUAL = "payment.confirm_manual"
    const val RETURN_CREATE = "return.create"
    const val RETURN_APPROVE = "return.approve"
    const val PRODUCT_WRITE = "product.write"
    const val CUSTOMER_MANAGE = "customer.manage"
    const val IMPORT_CREATE = "import.create"
    const val DEBT_PAY = "debt.pay"
    const val STOCK_COUNT = "stock.count"
    const val STOCK_ADJUST_APPROVE = "stock.adjust.approve"
    const val CASHBOOK_WRITE = "cashbook.write"
    const val ACCOUNT_MANAGE = "account.manage"
    const val RECONCILIATION_MANAGE = "reconciliation.manage"
    const val REPORT_VIEW = "report.view"
    const val TAX_MANAGE = "tax.manage"
    const val AI_USE = "ai.use"
    const val USER_MANAGE = "user.manage"
}

/** Giữ tập cờ quyền của người dùng hiện tại; cập nhật sau đăng nhập và mỗi lần gọi /auth/me. */
@Singleton
class PermissionChecker @Inject constructor() {
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions: StateFlow<Set<String>> = _permissions.asStateFlow()

    fun update(flags: Collection<String>) {
        _permissions.value = flags.toSet()
    }

    fun clear() {
        _permissions.value = emptySet()
    }

    fun has(flag: String): Boolean = flag in _permissions.value

    fun hasAny(vararg flags: String): Boolean = flags.any { it in _permissions.value }

    fun hasAll(vararg flags: String): Boolean = flags.all { it in _permissions.value }
}
