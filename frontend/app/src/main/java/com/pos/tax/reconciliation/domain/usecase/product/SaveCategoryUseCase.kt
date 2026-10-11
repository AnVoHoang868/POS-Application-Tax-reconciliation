package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class SaveCategoryUseCase @Inject constructor(private val repo: ProductRepository) {
    /** [id] null = tạo mới. */
    suspend operator fun invoke(id: String?, name: String, description: String?): AppResult<Category> =
        if (id == null) repo.createCategory(name.trim(), description?.trim()?.ifEmpty { null })
        else repo.updateCategory(id, name.trim(), description?.trim().orEmpty(), null)
}
