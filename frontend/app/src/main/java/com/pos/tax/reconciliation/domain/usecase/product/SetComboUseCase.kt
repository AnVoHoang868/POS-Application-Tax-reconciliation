package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.ComboComponentInput
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class SetComboUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(id: String, components: List<ComboComponentInput>): AppResult<Product> =
        repo.setCombo(id, components)
}
