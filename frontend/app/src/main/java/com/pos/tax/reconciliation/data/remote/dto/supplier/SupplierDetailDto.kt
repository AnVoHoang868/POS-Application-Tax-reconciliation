package com.pos.tax.reconciliation.data.remote.dto.supplier

import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** GET /suppliers/{id}: thêm phiếu nhập gần đây và các khoản nợ đang mở. */
@JsonClass(generateAdapter = true)
data class SupplierDetailDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "status") val status: String = "ACTIVE",
    @Json(name = "current_debt") val currentDebt: Long = 0L,
    @Json(name = "created_at") val createdAt: String? = null,
    @Json(name = "recent_receipts") val recentReceipts: List<SupplierReceiptBriefDto> = emptyList(),
    @Json(name = "open_debts") val openDebts: List<SupplierDebtBriefDto> = emptyList()
) {
    fun toDomain() = SupplierDetail(
        supplier = Supplier(
            id = id, name = name, phone = phone, email = email, address = address, note = note,
            currentDebt = currentDebt, isActive = status == "ACTIVE", createdAt = createdAt
        ),
        recentReceipts = recentReceipts.map { it.toDomain() },
        openDebts = openDebts.map { it.toDomain() }
    )
}
