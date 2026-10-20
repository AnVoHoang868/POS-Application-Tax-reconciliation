package com.pos.tax.reconciliation.domain.model.customer

data class Customer(
    val id: String,
    val name: String,
    val phone: String?,
    val email: String?,
    val address: String?,
    val note: String?,
    val loyaltyPoints: Int,
    val isActive: Boolean
)

data class CustomerDetail(
    val customer: Customer,
    val orderCount: Int,
    /** Tổng chi tiêu, đồng. */
    val totalSpent: Long,
    val createdAt: String?
)

data class CustomerInvoice(
    val id: String,
    val code: String,
    val totalAmount: Long,
    val status: String,
    val createdAt: String?,
    val completedAt: String?
)

data class CustomerFilter(
    val query: String = "",
    /** null = tất cả; "ACTIVE" hoặc "INACTIVE". */
    val status: String? = null
)

/** Tạo khách hàng; [id] là UUIDv7 sinh một lần ở ViewModel để gửi lại không tạo trùng. */
data class CreateCustomerParams(
    val id: String,
    val name: String,
    val phone: String?,
    val email: String?,
    val address: String?,
    val note: String?
)

/** Cập nhật khách hàng: chuỗi rỗng nghĩa là xóa trường đó. */
data class UpdateCustomerParams(
    val name: String,
    val phone: String,
    val email: String,
    val address: String,
    val note: String,
    val isActive: Boolean
)
