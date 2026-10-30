package com.pos.tax.reconciliation.domain.usecase.stockcount

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import javax.inject.Inject

class CancelStockAdjustmentUseCase @Inject constructor(private val repository: StockAdjustmentRepository) {
    suspend operator fun invoke(id: String, reason: String?): AppResult<StockAdjustment> = repository.cancel(id, reason)
}
