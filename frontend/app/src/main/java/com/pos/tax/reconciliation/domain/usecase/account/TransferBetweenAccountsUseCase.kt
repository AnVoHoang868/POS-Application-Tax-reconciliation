package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.AccountTransaction
import com.pos.tax.reconciliation.domain.model.account.TransferParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class TransferBetweenAccountsUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(params: TransferParams): AppResult<List<AccountTransaction>> =
        repository.transfer(params)
}
