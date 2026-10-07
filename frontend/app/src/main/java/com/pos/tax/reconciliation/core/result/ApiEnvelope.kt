package com.pos.tax.reconciliation.core.result

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Khung phản hồi chuẩn của máy chủ (SYSTEM_SPECIFICATION 4.3). */
@JsonClass(generateAdapter = true)
data class ApiEnvelope<T>(
    @Json(name = "success") val success: Boolean = false,
    @Json(name = "data") val data: T? = null,
    @Json(name = "message") val message: String? = null,
    @Json(name = "error") val error: ApiError? = null,
    @Json(name = "request_id") val requestId: String? = null
)

@JsonClass(generateAdapter = true)
data class ApiError(
    @Json(name = "code") val code: String,
    @Json(name = "details") val details: Map<String, Any?>? = null
)

/** Phân trang theo cursor (không dùng page/page_size). */
@JsonClass(generateAdapter = true)
data class Page<T>(
    @Json(name = "items") val items: List<T> = emptyList(),
    @Json(name = "next_cursor") val nextCursor: String? = null,
    @Json(name = "total") val total: Long? = null
)
