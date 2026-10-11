package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.AccountTransactionPage
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class GetAccountTransactionsUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(accountId: String, cursor: String? = null): AppResult<AccountTransactionPage> =
        repository.getTransactions(accountId, cursor)
}
