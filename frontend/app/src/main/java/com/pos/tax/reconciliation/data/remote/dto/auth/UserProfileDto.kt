package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class UserProfileDto(
    @Json(name = "id") val id: String,
    @Json(name = "store_id") val storeId: String,
    @Json(name = "full_name") val fullName: String,
    @Json(name = "username") val username: String = "",
    @Json(name = "phone") val phoneNumber: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "role") val role: String,
    @Json(name = "status") val status: String,
    @Json(name = "avatar") val avatar: String? = null,
    @Json(name = "must_change_password") val mustChangePassword: Boolean = false,
    @Json(name = "permissions") val permissions: List<String> = emptyList(),
    @Json(name = "last_login_at") val lastLoginAt: String? = null
)
