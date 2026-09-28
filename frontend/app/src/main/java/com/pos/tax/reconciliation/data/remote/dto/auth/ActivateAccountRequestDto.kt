package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ActivateAccountRequestDto(
    @Json(name = "username_or_phone") val usernameOrPhone: String,
    @Json(name = "activation_token") val activationToken: String,
    @Json(name = "new_password") val newPassword: String
)
