package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

/** Xin mã xác nhận đặt lại mật khẩu gửi về email chủ cửa hàng. */
class RequestPasswordResetUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(email: String): AppResult<Unit> = repository.requestPasswordReset(email)
}
