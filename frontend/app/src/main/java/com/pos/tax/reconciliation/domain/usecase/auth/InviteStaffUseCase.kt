package com.pos.tax.reconciliation.domain.usecase.auth

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.auth.InviteStaffParams
import com.pos.tax.reconciliation.domain.model.auth.InviteStaffResult
import com.pos.tax.reconciliation.domain.repository.AuthRepository
import javax.inject.Inject

class InviteStaffUseCase @Inject constructor(
    private val repository: AuthRepository
) {
    suspend operator fun invoke(params: InviteStaffParams): AppResult<InviteStaffResult> {
        return repository.inviteStaff(params)
    }
}
