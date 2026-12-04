package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

/** Đặt mật khẩu mới bằng mã 6 số trong email. */
class ResetPasswordUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(email: String, code: String, newPassword: String): AppResult<Unit> =
        repository.resetPassword(email, code, newPassword)
}
