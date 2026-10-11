package com.pos.tax.reconciliation.domain.usecase.account

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.account.Account
import com.pos.tax.reconciliation.domain.model.account.UpdateAccountParams
import com.pos.tax.reconciliation.domain.repository.AccountRepository
import javax.inject.Inject

class UpdateAccountUseCase @Inject constructor(
    private val repository: AccountRepository
) {
    suspend operator fun invoke(accountId: String, params: UpdateAccountParams): AppResult<Account> =
        repository.updateAccount(accountId, params)
}
