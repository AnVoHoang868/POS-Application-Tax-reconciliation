package com.pos.tax.reconciliation.core.result

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Cấu trúc Response chuẩn hóa từ máy chủ Backend
 */
@JsonClass(generateAdapter = true)
data class BaseApiResponse<T>(
    @Json(name = "success") val success: Boolean = true,
    @Json(name = "code") val code: Int = 200,
    @Json(name = "message") val message: String = "",
    @Json(name = "data") val data: T? = null,
    @Json(name = "timestamp") val timestamp: Long = System.currentTimeMillis()
)

/**
 * Cấu trúc phân trang chuẩn hóa cho mọi danh sách
 */
@JsonClass(generateAdapter = true)
data class PagedResponse<T>(
    @Json(name = "items") val items: List<T> = emptyList(),
    @Json(name = "page") val page: Int = 1,
    @Json(name = "page_size") val pageSize: Int = 20,
    @Json(name = "total_items") val totalItems: Long = 0,
    @Json(name = "total_pages") val totalPages: Int = 0
)
