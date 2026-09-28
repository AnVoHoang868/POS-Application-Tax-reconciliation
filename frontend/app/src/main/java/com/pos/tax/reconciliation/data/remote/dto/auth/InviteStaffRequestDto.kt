package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class InviteStaffRequestDto(
    @Json(name = "full_name") val fullName: String,
    @Json(name = "username") val username: String,
    @Json(name = "phone_number") val phoneNumber: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "avatar") val avatar: String? = null
)
