package com.pos.tax.reconciliation.domain.model.supplier

/** Cập nhật nhà cung cấp: chuỗi rỗng nghĩa là xóa trường đó. */
data class UpdateSupplierParams(
    val name: String,
    val phone: String,
    val email: String,
    val address: String,
    val note: String,
    val isActive: Boolean
)
