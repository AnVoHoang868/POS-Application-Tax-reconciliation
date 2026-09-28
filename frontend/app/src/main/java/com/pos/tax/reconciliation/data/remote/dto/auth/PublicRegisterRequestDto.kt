package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class PublicRegisterRequestDto(
    @Json(name = "full_name") val fullName: String,
    @Json(name = "username") val username: String,
    @Json(name = "password") val password: String,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "store_name") val storeName: String? = null
)
