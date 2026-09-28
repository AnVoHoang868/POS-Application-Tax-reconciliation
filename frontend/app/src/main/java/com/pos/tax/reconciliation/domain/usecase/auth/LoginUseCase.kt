package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.LoginParams
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

class LoginUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(params: LoginParams): AppResult<UserSession> {
        return repository.login(params)
    }
}
