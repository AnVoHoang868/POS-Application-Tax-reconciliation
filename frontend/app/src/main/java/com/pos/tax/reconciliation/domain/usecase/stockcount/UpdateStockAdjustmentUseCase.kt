package com.pos.tax.reconciliation.domain.usecase.stockcount

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.domain.model.stockcount.UpdateAdjustmentParams
import javax.inject.Inject

class UpdateStockAdjustmentUseCase @Inject constructor(private val repository: StockAdjustmentRepository) {
    suspend operator fun invoke(id: String, params: UpdateAdjustmentParams): AppResult<StockAdjustment> = repository.update(id, params)
}
