package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Phản hồi của GET /auth/me. */
@JsonClass(generateAdapter = true)
data class MeResponseDto(
    @Json(name = "user") val user: UserProfileDto,
    @Json(name = "permissions") val permissions: List<String> = emptyList()
)
