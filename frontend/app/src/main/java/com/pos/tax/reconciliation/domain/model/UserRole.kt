package com.pos.tax.reconciliation.domain.model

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

enum class AppFeature(val key: String, val titleResName: String) {
    POS("pos", "Bán hàng POS"),
    WARRANTY("warranty", "Tra cứu bảo hành"),
    PRODUCTS("products", "Danh mục sản phẩm"),
    IMPORTS("imports", "Nhập kho hàng hóa"),
    SUPPLIER_DEBTS("supplier_debts", "Sổ nợ nhà cung cấp"),
    RECONCILIATION("reconciliation", "Đối soát ngân hàng"),
    REPORTS("reports", "Báo cáo doanh thu & dòng tiền"),
    TAX("tax", "Kê khai thuế"),
    STAFF_MANAGEMENT("staff_management", "Quản lý nhân viên"),
    AI_ASSISTANT("ai_assistant", "Trợ lý thông minh AI"),
    ACCOUNTS_AND_CASHBOOK("accounts", "Tài khoản & Sổ quỹ")
}

/**
 * Đóng vai trò là Bộ quy tắc Phân quyền Role trên UI (Role-Based Visibility)
 * Tuân thủ tuyệt đối Section 2.3 của AGENT_FRONTEND.md
 */
object RoleAccessPolicy {
    fun isFeatureVisible(feature: AppFeature, role: UserRole): Boolean {
        return when (role) {
            UserRole.ADMIN -> true
            UserRole.MANAGER -> when (feature) {
                AppFeature.STAFF_MANAGEMENT -> false
                else -> true
            }
            UserRole.STAFF -> when (feature) {
                AppFeature.POS,
                AppFeature.WARRANTY,
                AppFeature.PRODUCTS -> true

                AppFeature.IMPORTS,
                AppFeature.SUPPLIER_DEBTS,
                AppFeature.RECONCILIATION,
                AppFeature.REPORTS,
                AppFeature.TAX,
                AppFeature.STAFF_MANAGEMENT,
                AppFeature.AI_ASSISTANT,
                AppFeature.ACCOUNTS_AND_CASHBOOK -> false
            }
        }
    }

    fun canCreateOrEditStock(role: UserRole): Boolean {
        // Tồn kho ban đầu luôn = 0 tại danh mục sản phẩm (Quy tắc 1).
        // Chỉ cho phép nhập kho qua phiếu nhập đối với MANAGER và ADMIN.
        return role == UserRole.ADMIN || role == UserRole.MANAGER
    }
}
