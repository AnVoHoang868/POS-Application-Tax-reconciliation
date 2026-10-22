package com.pos.tax.reconciliation.data.remote.dto.supplier

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** PATCH: trường null không được gửi; để xóa một trường, gửi chuỗi rỗng (máy chủ lưu NULL). */
@JsonClass(generateAdapter = true)
data class SupplierUpdateDto(
    @Json(name = "name") val name: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "note") val note: String? = null,
    @Json(name = "status") val status: String? = null
)
