package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.RegisterStaffParams
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

class RegisterStaffUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(params: RegisterStaffParams): AppResult<UserProfile> {
        return repository.registerStaff(params)
    }
}
