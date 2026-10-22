package com.pos.tax.reconciliation.data.remote.dto.supplier

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** POST /suppliers. Trường null không được gửi. */
@JsonClass(generateAdapter = true)
data class SupplierCreateDto(
    @Json(name = "name") val name: String,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null
)
