package com.pos.tax.reconciliation.domain.usecase.product

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductPage
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import javax.inject.Inject

class GetProductsUseCase @Inject constructor(private val repo: ProductRepository) {
    suspend operator fun invoke(filter: ProductFilter, cursor: String? = null): AppResult<ProductPage> =
        repo.getProducts(filter, cursor)
}
