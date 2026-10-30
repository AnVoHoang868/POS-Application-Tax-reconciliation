package com.pos.tax.reconciliation.domain.usecase.returns

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.ReturnRepository
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.returns.ReturnFilter
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import javax.inject.Inject

class GetReturnsUseCase @Inject constructor(private val repository: ReturnRepository) {
    suspend operator fun invoke(filter: ReturnFilter, cursor: String?): AppResult<PagedResult<ReturnSummary>> = repository.returns(filter, cursor)
}
