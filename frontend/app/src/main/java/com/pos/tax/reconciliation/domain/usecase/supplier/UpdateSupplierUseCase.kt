package com.pos.tax.reconciliation.domain.usecase.supplier

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.domain.model.supplier.UpdateSupplierParams
import com.pos.tax.reconciliation.domain.repository.SupplierRepository
import javax.inject.Inject

class UpdateSupplierUseCase @Inject constructor(private val repository: SupplierRepository) {
    suspend operator fun invoke(id: String, params: UpdateSupplierParams): AppResult<Supplier> =
        repository.update(id, params)
}
