package com.pos.tax.reconciliation.domain.usecase.importreceipt

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository
import javax.inject.Inject

class CancelImportReceiptUseCase @Inject constructor(private val repository: ImportReceiptRepository) {
    suspend operator fun invoke(id: String, reason: String): AppResult<ImportReceipt> =
        repository.cancel(id, reason)
}
