package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class InviteStaffResponseDto(
    @Json(name = "user") val user: UserProfileDto,
    @Json(name = "temporary_password") val temporaryPassword: String,
    @Json(name = "activation_token") val activationToken: String
)
