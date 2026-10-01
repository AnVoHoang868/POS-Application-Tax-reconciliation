package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.AccountDeleteResult
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class CloseAccountUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(accountId: Long): AppResult<AccountDeleteResult> {
        return repository.closeAccount(accountId)
    }
}
