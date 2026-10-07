package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class AdjustAccountBalanceUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(
        accountId: String,
        params: AdjustAccountBalanceParams
    ): AppResult<AccountTransaction> = repository.adjustAccountBalance(accountId, params)
}
