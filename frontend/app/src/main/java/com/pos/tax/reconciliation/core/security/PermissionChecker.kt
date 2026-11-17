package com.pos.tax.reconciliation.core.security

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    const val TAX_VIEW = "tax.view"
    const val TAX_MANAGE = "tax.manage"
    const val AI_USE = "ai.use"
    const val USER_MANAGE = "user.manage"
}

/**
 * Giữ cờ quyền của người dùng hiện tại; cập nhật sau đăng nhập và mỗi lần gọi /auth/me.
 * [canViewBalances] do máy chủ trả (ADR-M9-0001 D-08), ứng dụng không tự suy từ vai trò.
 * [subscriptionReadOnly] lấy từ `subscription.read_only` của /auth/me hoặc khi nhận 403 SUBSCRIPTION_READ_ONLY.
 */
@Singleton
class PermissionChecker @Inject constructor() {
    private val _permissions = MutableStateFlow<Set<String>>(emptySet())
    val permissions: StateFlow<Set<String>> = _permissions.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    /** true khi cờ quyền đã được nạp từ máy chủ (đăng nhập hoặc /auth/me) trong tiến trình này; false sau khởi động lại tiến trình. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _canViewBalances = MutableStateFlow(false)
    val canViewBalances: StateFlow<Boolean> = _canViewBalances.asStateFlow()

    private val _canManageExpenseCategories = MutableStateFlow(false)
    /** Máy chủ trả (ADMIN/MANAGER): thêm, sửa, ngừng dùng danh mục thu chi. STAFF được cấp cashbook.write chỉ xem danh sách. */
    val canManageExpenseCategories: StateFlow<Boolean> = _canManageExpenseCategories.asStateFlow()

    private val _subscriptionReadOnly = MutableStateFlow(false)
    val subscriptionReadOnly: StateFlow<Boolean> = _subscriptionReadOnly.asStateFlow()

    /** Tham số null nghĩa là giữ nguyên giá trị cũ (đăng nhập chưa có thông tin số dư, /auth/me sẽ bổ sung). */
    fun update(
        flags: Collection<String>,
        canViewBalances: Boolean? = null,
        subscriptionReadOnly: Boolean? = null,
        canManageExpenseCategories: Boolean? = null
    ) {
        // Thứ tự: cờ phụ trước, rồi permissions, cuối cùng loaded; người quan sát thấy loaded=true thì mọi cờ đã sẵn sàng.
        if (canViewBalances != null) _canViewBalances.value = canViewBalances
        if (subscriptionReadOnly != null) _subscriptionReadOnly.value = subscriptionReadOnly
        if (canManageExpenseCategories != null) _canManageExpenseCategories.value = canManageExpenseCategories
        _permissions.value = flags.toSet()
        _loaded.value = true
    }

    fun setSubscriptionReadOnly(readOnly: Boolean) {
        _subscriptionReadOnly.value = readOnly
    }

    fun clear() {
        _permissions.value = emptySet()
        _loaded.value = false
        _canViewBalances.value = false
        _subscriptionReadOnly.value = false
        _canManageExpenseCategories.value = false
    }

    fun has(flag: String): Boolean = flag in _permissions.value

    fun hasAny(vararg flags: String): Boolean = flags.any { it in _permissions.value }

    fun hasAll(vararg flags: String): Boolean = flags.all { it in _permissions.value }

    /** M11: xem dữ liệu thuế (tax.view hoặc tax.manage; ADR-M11 mục 7.1). */
    fun canViewTax(): Boolean = hasAny(Permissions.TAX_VIEW, Permissions.TAX_MANAGE)

    /** M11: lập, chốt, sửa hồ sơ và tờ khai thuế (chỉ tax.manage). */
    fun canManageTax(): Boolean = has(Permissions.TAX_MANAGE)

    /** Được dùng thu chi (phiếu, danh mục). */
    fun canUseCashbook(): Boolean = has(Permissions.CASHBOOK_WRITE)

    /** Chỉ ADMIN (account.manage) được hủy phiếu thu chi. */
    fun canVoidExpense(): Boolean = has(Permissions.ACCOUNT_MANAGE)

    /** Báo cáo sổ quỹ: cần cashbook.write và can_view_balances do máy chủ trả. */
    fun canViewCashbookReport(): Boolean = has(Permissions.CASHBOOK_WRITE) && _canViewBalances.value

    /** Thêm, sửa, ngừng dùng danh mục thu chi: cờ do máy chủ trả, cần cả cashbook.write. */
    fun canManageCategories(): Boolean = has(Permissions.CASHBOOK_WRITE) && _canManageExpenseCategories.value
}

/**
 * Giữ trạng thái màn hình đồng bộ với cờ quyền (thay cho việc chụp quyền một lần lúc khởi tạo ViewModel).
 * Sau am kill cờ quyền nạp muộn hơn ViewModel; mỗi lần cờ đổi, [apply] chạy lại với giá trị mới nhất.
 * Chỉ áp dụng sau khi quyền đã nạp xong để không ghi đè bằng tập quyền rỗng.
 */
fun <S> PermissionChecker.bindTo(scope: CoroutineScope, state: MutableStateFlow<S>, apply: S.() -> S) {
    scope.launch {
        combine(loaded, permissions, canViewBalances, canManageExpenseCategories) { l, _, _, _ -> l }
            .filter { it }
            .collect { state.update { s -> s.apply() } }
    }
}
