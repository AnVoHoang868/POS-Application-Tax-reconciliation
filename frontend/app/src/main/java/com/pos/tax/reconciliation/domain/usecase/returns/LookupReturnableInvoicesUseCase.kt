package com.pos.tax.reconciliation.domain.usecase.returns

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.ReturnRepository
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import javax.inject.Inject

class LookupReturnableInvoicesUseCase @Inject constructor(private val repository: ReturnRepository) {
    suspend operator fun invoke(query: String): AppResult<List<ReturnableInvoice>> = repository.lookup(query)
}
