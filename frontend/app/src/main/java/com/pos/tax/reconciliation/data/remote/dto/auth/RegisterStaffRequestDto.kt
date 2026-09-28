package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RegisterStaffRequestDto(
    @Json(name = "store_id") val storeId: String = "1",
    @Json(name = "full_name") val fullName: String,
    @Json(name = "username") val username: String,
    @Json(name = "password") val password: String,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "role") val role: String = "STAFF",
    @Json(name = "avatar") val avatar: String? = null
)
