package com.pos.tax.reconciliation.domain.usecase.importreceipt

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter
import com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository
import javax.inject.Inject

class GetImportReceiptsUseCase @Inject constructor(private val repository: ImportReceiptRepository) {
    suspend operator fun invoke(filter: ImportReceiptFilter, cursor: String?): AppResult<PagedResult<ImportReceipt>> =
        repository.list(filter, cursor)
}
