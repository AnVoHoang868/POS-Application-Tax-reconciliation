package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

class LogoutUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke() {
        repository.logout()
    }
}
