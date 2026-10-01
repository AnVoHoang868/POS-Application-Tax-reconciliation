package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.AccountSummary
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class GetAccountSummaryUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(): AppResult<AccountSummary> {
        return repository.getAccountSummary()
    }
}
