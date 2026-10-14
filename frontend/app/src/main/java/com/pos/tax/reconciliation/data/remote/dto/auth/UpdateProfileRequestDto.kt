package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Thân PATCH /auth/me: trường nào null thì không gửi (máy chủ giữ nguyên); phone rỗng nghĩa là xóa số. */
@JsonClass(generateAdapter = true)
data class UpdateProfileRequestDto(
    @Json(name = "full_name") val fullName: String? = null,
    @Json(name = "phone") val phone: String? = null,
    @Json(name = "email") val email: String? = null,
    @Json(name = "current_password") val currentPassword: String? = null
)
