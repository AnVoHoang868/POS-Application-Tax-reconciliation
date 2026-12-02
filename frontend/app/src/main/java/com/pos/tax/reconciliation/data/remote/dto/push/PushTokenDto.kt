package com.pos.tax.reconciliation.data.remote.dto.push

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Đăng ký / hủy token FCM của máy này (POST /devices/push-token và /devices/push-token/remove). */
@JsonClass(generateAdapter = true)
data class PushTokenDto(
    @Json(name = "token") val token: String,
    @Json(name = "device_id") val deviceId: String? = null,
    @Json(name = "app_version") val appVersion: String? = null
)
