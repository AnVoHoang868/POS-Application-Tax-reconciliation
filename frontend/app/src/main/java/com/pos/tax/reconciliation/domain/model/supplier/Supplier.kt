package com.pos.tax.reconciliation.domain.model.supplier

data class Supplier(
    /** Mã nhà cung cấp là số nguyên do máy chủ cấp (không phải UUID). */
    val id: String,
    val name: String,
    val phone: String?,
    val email: String?,
    val address: String?,
    val note: String?,
    /** Số tiền cửa hàng đang nợ nhà cung cấp, đồng. */
    val currentDebt: Long,
    val isActive: Boolean,
    val createdAt: String?
) {
    val hasDebt: Boolean get() = currentDebt > 0
}
