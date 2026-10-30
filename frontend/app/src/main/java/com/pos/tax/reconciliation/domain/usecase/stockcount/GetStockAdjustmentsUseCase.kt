package com.pos.tax.reconciliation.domain.usecase.stockcount

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentFilter
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import javax.inject.Inject

class GetStockAdjustmentsUseCase @Inject constructor(private val repository: StockAdjustmentRepository) {
    suspend operator fun invoke(filter: AdjustmentFilter, cursor: String?): AppResult<PagedResult<AdjustmentSummary>> = repository.adjustments(filter, cursor)
}
