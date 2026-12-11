package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.ChangePasswordParams
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.RegisterStoreParams
import com.pos.tax.reconciliation.domain.model.auth.UpdateProfileParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import java.io.File

interface AuthRepository {
    suspend fun login(params: LoginParams): AppResult<UserSession>
    suspend fun registerStore(params: RegisterStoreParams): AppResult<UserSession>
    /** Thành công trả về token mới (tăng tokenVersion); máy hiện tại không bị đăng xuất. */
    suspend fun changePassword(params: ChangePasswordParams): AppResult<UserSession>
    /** Gửi mã xác nhận 6 số về email chủ cửa hàng (máy chủ luôn báo thành công, không lộ email có tồn tại). */
    suspend fun requestPasswordReset(email: String): AppResult<Unit>
    /** Đặt mật khẩu mới bằng mã trong email. Lỗi mã dùng chung `AUTH_RESET_CODE_INVALID`. */
    suspend fun resetPassword(email: String, code: String, newPassword: String): AppResult<Unit>
    suspend fun getCurrentUserProfile(): AppResult<UserProfile>
    /** Tự sửa họ tên, số điện thoại, email (đổi email cần mật khẩu hiện tại). Trả hồ sơ mới. */
    suspend fun updateProfile(params: UpdateProfileParams): AppResult<UserProfile>
    /** Tải ảnh đại diện (đã được thu nhỏ ở máy). Trả hồ sơ mới có đường dẫn ảnh. */
    suspend fun uploadAvatar(file: File): AppResult<UserProfile>
    suspend fun logout()
}
