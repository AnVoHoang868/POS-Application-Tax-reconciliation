package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.InventoryBatch
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class GetBatchesUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(productId: String): AppResult<List<InventoryBatch>> = repo.getBatches(productId)
}
