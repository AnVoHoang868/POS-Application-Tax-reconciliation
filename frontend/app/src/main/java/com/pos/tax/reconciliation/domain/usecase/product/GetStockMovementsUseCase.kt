package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.StockMovementPage
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class GetStockMovementsUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(productId: String, cursor: String? = null): AppResult<StockMovementPage> =
        repo.getStockMovements(productId, cursor)
}
