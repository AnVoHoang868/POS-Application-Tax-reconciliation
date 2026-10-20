package com.pos.tax.reconciliation.data.remote.dto.customer

import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CustomerDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "loyalty_points") val loyaltyPoints: Int = 0,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "updated_at") val updatedAt: String? = null
) {
    fun toDomain() = Customer(
        id = id, name = name, phone = phone, email = email, address = address, note = note,
        loyaltyPoints = loyaltyPoints, isActive = status == "ACTIVE"
    )
}

/** GET /customers/{id}: thêm số đơn và tổng chi tiêu (đồng). */
@JsonClass(generateAdapter = true)
data class CustomerDetailDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "loyalty_points") val loyaltyPoints: Int = 0,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "order_count") val orderCount: Int = 0,
    @Json(name = "total_spent") val totalSpent: Long = 0L
) {
    fun toDomain() = CustomerDetail(
        customer = Customer(
            id = id, name = name, phone = phone, email = email, address = address, note = note,
            loyaltyPoints = loyaltyPoints, isActive = status == "ACTIVE"
        ),
        orderCount = orderCount,
        totalSpent = totalSpent,
        createdAt = createdAt
    )
}

@JsonClass(generateAdapter = true)
data class CustomerInvoiceDto(
    @Json(name = "id") val id: String,
    @Json(name = "code") val code: String,
    @Json(name = "total_amount") val totalAmount: Long = 0L,
    @Json(name = "status") val status: String = "",
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "completed_at") val completedAt: String? = null
) {
    fun toDomain() = CustomerInvoice(
        id = id, code = code, totalAmount = totalAmount, status = status,
        createdAt = createdAt, completedAt = completedAt
    )
}

/** POST /customers. [id] là UUIDv7 do client sinh (idempotency). */
@JsonClass(generateAdapter = true)
data class CustomerCreateDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null
)

/** PATCH: trường null không được gửi; để xóa một trường, gửi chuỗi rỗng. */
@JsonClass(generateAdapter = true)
data class CustomerUpdateDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "status") val status: String? = null
)
