package com.pos.tax.reconciliation.domain.usecase.importreceipt

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository
import javax.inject.Inject

class GetImportReceiptUseCase @Inject constructor(private val repository: ImportReceiptRepository) {
    suspend operator fun invoke(id: String): AppResult<ImportReceiptDetail> = repository.get(id)
}
