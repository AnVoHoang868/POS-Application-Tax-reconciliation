package com.pos.tax.reconciliation.data.remote.dto.store

import com.pos.tax.reconciliation.domain.model.store.Store
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class StoreDto(
    @Json(name = "id") val id: String,
    @Json(name = "name") val name: String,
    @Json(name = "tax_code") val taxCode: String? = null,
    @Json(name = "business_type") val businessType: String? = null,
    @Json(name = "default_tax_category_code") val defaultTaxCategoryCode: String? = null,
    @Json(name = "tax_filing_period") val taxFilingPeriod: String = "QUARTER",
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "timezone") val timezone: String = "Asia/Ho_Chi_Minh",
    @Json(name = "status") val status: String = "ACTIVE"
) {
    fun toDomain() = Store(
        id = id, name = name, taxCode = taxCode, businessType = businessType,
        taxFilingPeriod = taxFilingPeriod, phone = phone, email = email, address = address
    )
}

/** PATCH: trường null không được gửi; để xóa một trường, gửi chuỗi rỗng. */
@JsonClass(generateAdapter = true)
data class StoreUpdateRequestDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "tax_code") val taxCode: String? = null,
    @Json(name = "business_type") val businessType: String? = null,
    @Json(name = "tax_filing_period") val taxFilingPeriod: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null
)
