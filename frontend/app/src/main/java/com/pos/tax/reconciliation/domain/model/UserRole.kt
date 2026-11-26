package com.pos.tax.reconciliation.domain.model

import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions

/** Vai trò chỉ dùng để hiển thị nhãn; quyết định hiện/ẩn chức năng dựa vào cờ quyền. */
enum class UserRole(val value: String) {
    ADMIN("ADMIN"),
    MANAGER("MANAGER"),
    STAFF("STAFF");

    companion object {
        fun fromString(role: String?): UserRole {
            return entries.find { it.value.equals(role, ignoreCase = true) } ?: STAFF
        }
    }
}

/**
 * Chức năng trên giao diện và cờ quyền cần có (chỉ cần một trong các cờ; rỗng = ai cũng thấy).
 * Khớp SYSTEM_SPECIFICATION 3.2.
 */
enum class AppFeature(
    val key: String,
    val titleResName: String,
    val anyOf: List<String>,
    /** Cần thêm cờ can_view_balances do máy chủ trả (không suy từ vai trò). */
    val needsBalanceView: Boolean = false
) {
    MORE_MENU("more_menu", "Thêm", emptyList()),
    POS("pos", "Bán hàng POS", listOf(Permissions.SALE_CREATE)),
    WARRANTY("warranty", "Tra cứu bảo hành", listOf(Permissions.SALE_CREATE)),
    PRODUCTS("products", "Danh mục sản phẩm", emptyList()),
    IMPORTS("imports", "Nhập kho hàng hóa", listOf(Permissions.IMPORT_CREATE)),
    SUPPLIER_DEBTS("supplier_debts", "Sổ nợ nhà cung cấp", listOf(Permissions.DEBT_PAY)),
    RECONCILIATION("reconciliation", "Đối soát ngân hàng", listOf(Permissions.RECONCILIATION_MANAGE)),
    REPORTS("reports", "Báo cáo doanh thu & dòng tiền", listOf(Permissions.REPORT_VIEW)),
    TAX("tax", "Kê khai thuế", listOf(Permissions.TAX_VIEW, Permissions.TAX_MANAGE)),
    CUSTOMERS("customers", "Khách hàng", listOf(Permissions.SALE_CREATE, Permissions.CUSTOMER_MANAGE)),
    VOUCHERS("vouchers", "Voucher", listOf(Permissions.DISCOUNT_MANUAL)),
    SUPPLIERS("suppliers", "Nhà cung cấp", listOf(Permissions.IMPORT_CREATE, Permissions.DEBT_PAY)),
    STAFF_MANAGEMENT("staff_management", "Quản lý nhân viên", listOf(Permissions.USER_MANAGE)),
    AI_ASSISTANT("ai_assistant", "Trợ lý thông minh AI", listOf(Permissions.AI_USE)),
    // Màn tài khoản có số dư: chỉ người can_view_balances (ADR-M9-0001 D-08, thiết kế M9 C-3), không còn theo cashbook.write.
    ACCOUNTS_AND_CASHBOOK(
        "accounts", "Tài khoản & Sổ quỹ",
        listOf(Permissions.ACCOUNT_MANAGE, Permissions.CASHBOOK_WRITE), needsBalanceView = true
    ),
    // M9: phiếu thu chi, danh mục thu chi (cờ cashbook.write).
    CASHBOOK_EXPENSES("cashbook_expenses", "Thu chi", listOf(Permissions.CASHBOOK_WRITE)),
    // M9: báo cáo sổ quỹ có số dư: cashbook.write và can_view_balances.
    CASHBOOK_REPORT("cashbook_report", "Báo cáo sổ quỹ", listOf(Permissions.CASHBOOK_WRITE), needsBalanceView = true),
    RETURNS("returns", "Đổi trả hàng", listOf(Permissions.RETURN_CREATE)),
    STOCK_COUNT("stock_count", "Kiểm kê kho", listOf(Permissions.STOCK_COUNT))
}

fun AppFeature.isVisibleFor(permissions: Set<String>, canViewBalances: Boolean = false): Boolean =
    (anyOf.isEmpty() || anyOf.any { it in permissions }) && (!needsBalanceView || canViewBalances)

fun PermissionChecker.canSee(feature: AppFeature): Boolean =
    feature.isVisibleFor(permissions.value, canViewBalances.value)
