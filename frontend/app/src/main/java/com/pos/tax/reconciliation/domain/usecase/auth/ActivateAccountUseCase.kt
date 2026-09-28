package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.ActivateAccountParams
import com.pos.tax.reconciliation.domain.model.auth.UserSession
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

class ActivateAccountUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(params: ActivateAccountParams): AppResult<UserSession> {
        return repository.activateAccount(params)
    }
}
