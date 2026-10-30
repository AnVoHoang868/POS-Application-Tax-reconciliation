package com.pos.tax.reconciliation.domain.usecase.stockcount

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository
import com.pos.tax.reconciliation.domain.model.stockcount.CreateAdjustmentParams
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import javax.inject.Inject

class CreateStockAdjustmentUseCase @Inject constructor(private val repository: StockAdjustmentRepository) {
    suspend operator fun invoke(params: CreateAdjustmentParams): AppResult<StockAdjustment> = repository.create(params)
}
