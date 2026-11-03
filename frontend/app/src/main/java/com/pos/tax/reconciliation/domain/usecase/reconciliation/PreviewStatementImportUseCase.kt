package com.pos.tax.reconciliation.domain.usecase.reconciliation

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.repository.StatementImportRepository
import javax.inject.Inject

/** Xem trước một lần nhập sao kê (dry-run, không ghi). */
class PreviewStatementImportUseCase @Inject constructor(private val repository: StatementImportRepository) {
    suspend operator fun invoke(params: PreviewImportParams): AppResult<ImportPreview> = repository.preview(params)
}
