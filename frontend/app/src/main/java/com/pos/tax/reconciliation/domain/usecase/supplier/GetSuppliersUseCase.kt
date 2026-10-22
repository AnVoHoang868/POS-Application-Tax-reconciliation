package com.pos.tax.reconciliation.domain.usecase.supplier

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.domain.model.supplier.SupplierFilter
import com.pos.tax.reconciliation.domain.repository.SupplierRepository
import javax.inject.Inject

class GetSuppliersUseCase @Inject constructor(private val repository: SupplierRepository) {
    suspend operator fun invoke(filter: SupplierFilter, cursor: String?): AppResult<PagedResult<Supplier>> =
        repository.list(filter, cursor)
}
