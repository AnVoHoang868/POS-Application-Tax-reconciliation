package com.pos.tax.reconciliation.domain.usecase.returns

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.ReturnRepository
import com.pos.tax.reconciliation.domain.model.returns.CreateReturnParams
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import javax.inject.Inject

class CreateReturnUseCase @Inject constructor(private val repository: ReturnRepository) {
    suspend operator fun invoke(params: CreateReturnParams): AppResult<ReturnOrder> = repository.create(params)
}
