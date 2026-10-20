package com.pos.tax.reconciliation.domain.model.auth

/**
 * Tự sửa hồ sơ. [email] và [currentPassword] chỉ điền khi đổi email (máy chủ bắt nhập lại mật khẩu hiện tại);
 * [phone] rỗng nghĩa là xóa số điện thoại.
 */
data class UpdateProfileParams(
    val fullName: String,
    val phone: String,
    val email: String? = null,
    val currentPassword: String? = null
)
