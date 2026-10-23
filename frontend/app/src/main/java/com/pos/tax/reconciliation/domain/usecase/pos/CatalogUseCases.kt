package com.pos.tax.reconciliation.domain.usecase.pos

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.repository.CatalogRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class SearchCatalogUseCase @Inject constructor(private val repository: CatalogRepository) {
    operator fun invoke(query: String): Flow<List<CatalogProduct>> = repository.search(query)
}

class FindCatalogByBarcodeUseCase @Inject constructor(private val repository: CatalogRepository) {
    suspend operator fun invoke(barcode: String): AppResult<CatalogProduct> = repository.findByBarcode(barcode)
}

class SyncCatalogUseCase @Inject constructor(private val repository: CatalogRepository) {
    suspend operator fun invoke(force: Boolean = false): AppResult<Unit> = repository.sync(force)
}

class RefreshCatalogProductUseCase @Inject constructor(private val repository: CatalogRepository) {
    suspend operator fun invoke(productId: String): AppResult<CatalogProduct> = repository.refreshProduct(productId)
}

class SearchCatalogRemoteUseCase @Inject constructor(private val repository: CatalogRepository) {
    suspend operator fun invoke(query: String): AppResult<Int> = repository.searchRemote(query)
}
