package com.pos.tax.reconciliation.domain.usecase.supplier

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.SupplierRepository
import javax.inject.Inject

class DeleteSupplierUseCase @Inject constructor(private val repository: SupplierRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.delete(id)
}
