package com.pos.tax.reconciliation.domain.model.supplier

/** Tạo nhà cung cấp; máy chủ cấp mã, trường để trống sẽ không được gửi. */
data class CreateSupplierParams(
    val name: String,
    val phone: String?,
    val email: String?,
    val address: String?,
    val note: String?
)
