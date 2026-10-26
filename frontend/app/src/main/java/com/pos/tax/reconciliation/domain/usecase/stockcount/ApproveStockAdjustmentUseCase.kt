package com.pos.tax.reconciliation.domain.usecase.stockcount

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import javax.inject.Inject

class ApproveStockAdjustmentUseCase @Inject constructor(private val repository: StockAdjustmentRepository) {
    suspend operator fun invoke(id: String): AppResult<StockAdjustment> = repository.approve(id)
}
