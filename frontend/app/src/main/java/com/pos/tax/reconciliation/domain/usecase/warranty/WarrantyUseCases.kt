package com.pos.tax.reconciliation.domain.usecase.warranty

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.repository.WarrantyRepository
import javax.inject.Inject

class SearchWarrantyUseCase @Inject constructor(private val repository: WarrantyRepository) {
    suspend operator fun invoke(query: String, cursor: String?): AppResult<PagedResult<WarrantyItem>> =
        repository.search(query, cursor)
}

class ListWarrantyUseCase @Inject constructor(private val repository: WarrantyRepository) {
    suspend operator fun invoke(status: WarrantyStatus, cursor: String?): AppResult<PagedResult<WarrantyItem>> =
        repository.list(status, cursor)
}

class GetWarrantyUseCase @Inject constructor(private val repository: WarrantyRepository) {
    suspend operator fun invoke(invoiceDetailId: String): AppResult<WarrantyItem> = repository.get(invoiceDetailId)
}
