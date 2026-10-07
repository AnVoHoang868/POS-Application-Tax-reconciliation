package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class DeleteProductImageUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(productId: String, imageId: String): AppResult<Unit> =
        repo.deleteImage(productId, imageId)
}
