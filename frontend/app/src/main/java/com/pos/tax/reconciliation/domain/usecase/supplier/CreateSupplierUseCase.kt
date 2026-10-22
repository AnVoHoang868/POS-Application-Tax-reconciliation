package com.pos.tax.reconciliation.domain.usecase.supplier

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.supplier.CreateSupplierParams
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.domain.repository.SupplierRepository
import javax.inject.Inject

class CreateSupplierUseCase @Inject constructor(private val repository: SupplierRepository) {
    suspend operator fun invoke(params: CreateSupplierParams): AppResult<Supplier> = repository.create(params)
}
