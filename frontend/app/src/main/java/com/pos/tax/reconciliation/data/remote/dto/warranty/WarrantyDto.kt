package com.pos.tax.reconciliation.data.remote.dto.warranty

import com.pos.tax.reconciliation.domain.model.warranty.WarrantyCustomer
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyMatchType
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class WarrantyCustomerDto(
    @Json(name = "id") val id: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "is_deleted") val isDeleted: Boolean = false
) {
    fun toDomain() = WarrantyCustomer(id, name, phone?.takeIf { it.isNotBlank() }, isDeleted)
}

/** Chỉ đọc các trường allow-list của `WarrantyItem` (m6-spec 6.5); trường thừa bị Moshi bỏ qua. */
@JsonClass(generateAdapter = true)
data class WarrantyItemDto(
    @Json(name = "invoice_detail_id") val invoiceDetailId: String,
    @Json(name = "invoice_code") val invoiceCode: String = "",
    @Json(name = "sold_at") val soldAt: String = "",
    @Json(name = "product_name") val productName: String = "",
    @Json(name = "serial") val serial: String = "",
    @Json(name = "combo_parent_product_name") val comboParentProductName: String? = null,
    @Json(name = "warranty_days") val warrantyDays: Int = 0,
    @Json(name = "warranty_end_date") val warrantyEndDate: String? = null,
    @Json(name = "status") val status: String = "",
    @Json(name = "days_remaining") val daysRemaining: Int? = null,
    @Json(name = "customer") val customer: WarrantyCustomerDto? = null,
    @Json(name = "match_type") val matchType: String? = null
) {
    fun toDomain() = WarrantyItem(
        invoiceDetailId = invoiceDetailId,
        invoiceCode = invoiceCode,
        soldAt = soldAt,
        productName = productName,
        serial = serial,
        comboParentProductName = comboParentProductName?.takeIf { it.isNotBlank() },
        warrantyDays = warrantyDays,
        warrantyEndDate = warrantyEndDate,
        status = WarrantyStatus.fromCode(status),
        daysRemaining = daysRemaining,
        customer = customer?.toDomain(),
        matchType = WarrantyMatchType.fromCode(matchType)
    )
}
