package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class TokenResponseDto(
    @Json(name = "access_token") val accessToken: String,
    @Json(name = "token_type") val tokenType: String = "bearer",
    @Json(name = "expires_at") val expiresAt: String? = null,
    @Json(name = "must_change_password") val mustChangePassword: Boolean = false,
    @Json(name = "user") val user: UserProfileDto
)
