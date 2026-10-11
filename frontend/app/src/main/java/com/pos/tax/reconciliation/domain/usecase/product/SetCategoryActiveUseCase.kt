package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class SetCategoryActiveUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(id: String, active: Boolean): AppResult<Category> =
        repo.updateCategory(id, null, null, active)
}
