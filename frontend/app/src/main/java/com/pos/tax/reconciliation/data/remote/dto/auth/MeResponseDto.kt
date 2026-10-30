package com.pos.tax.reconciliation.data.remote.dto.auth

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/** Phản hồi của GET /auth/me. */
@JsonClass(generateAdapter = true)
data class MeResponseDto(
    @Json(name = "user") val user: UserProfileDto,
    @Json(name = "permissions") val permissions: List<String> = emptyList(),
    /** Máy chủ quyết định ai xem được số dư (ADR-M9-0001 D-08); thiếu trường thì coi là không xem được. */
    @Json(name = "can_view_balances") val canViewBalances: Boolean = false,
    @Json(name = "can_manage_expense_categories") val canManageExpenseCategories: Boolean = false,
    @Json(name = "subscription") val subscription: SubscriptionDto? = null
)

/** Trạng thái gói dịch vụ trong /auth/me; chỉ đọc `read_only` để vô hiệu thao tác ghi. */
@JsonClass(generateAdapter = true)
data class SubscriptionDto(
    @Json(name = "status") val status: String? = null,
    @Json(name = "read_only") val readOnly: Boolean = false
)
