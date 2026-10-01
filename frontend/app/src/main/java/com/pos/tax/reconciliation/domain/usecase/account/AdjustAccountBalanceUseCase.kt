package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.AdjustAccountBalanceParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class AdjustAccountBalanceUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(
        accountId: Long,
        params: AdjustAccountBalanceParams
    ): AppResult<Account> {
        return repository.adjustAccountBalance(accountId, params)
    }
}
