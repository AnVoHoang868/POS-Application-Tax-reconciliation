package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class ForgotPasswordRequestDto(
    val email: String
)

@JsonClass(generateAdapter = true)
data class ResetPasswordRequestDto(
    val email: String,
    val code: String,
    @Json(name = "new_password") val newPassword: String
)

/** Phản hồi `{message}` của các endpoint chỉ trả thông báo. */
@JsonClass(generateAdapter = true)
data class MessageResponseDto(
    val message: String? = null
)
