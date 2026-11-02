package com.pos.tax.reconciliation.domain.model.auth

import com.pos.tax.reconciliation.domain.model.UserRole

data class UserProfile(
    val id: String,
    val storeId: String,
    val fullName: String,
    val username: String,
    val phoneNumber: String? = null,
    val email: String? = null,
    val role: UserRole,
    val status: String,
    val avatar: String? = null,
    val lastLoginAt: String? = null,
    val permissions: Set<String> = emptySet(),
    val mustChangePassword: Boolean = false,
    /** Máy chủ cho phép xem số dư tài khoản (ADR-M9-0001 D-08). */
    val canViewBalances: Boolean = false,
    /** Máy chủ cho phép thêm, sửa, ngừng dùng danh mục thu chi. */
    val canManageExpenseCategories: Boolean = false,
    /** Gói dịch vụ hết hạn: chỉ xem, không ghi. */
    val subscriptionReadOnly: Boolean = false
)
