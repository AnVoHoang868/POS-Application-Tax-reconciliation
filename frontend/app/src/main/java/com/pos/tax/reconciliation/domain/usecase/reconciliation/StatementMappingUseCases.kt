package com.pos.tax.reconciliation.domain.usecase.reconciliation

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reconciliation.SaveMappingParams
import com.pos.tax.reconciliation.domain.model.reconciliation.SavedColumnMapping
import com.pos.tax.reconciliation.domain.repository.StatementImportRepository
import javax.inject.Inject

/** Cấu hình cột đã lưu của tài khoản (null khi chưa lưu), dùng để gợi ý sẵn ở bước chọn cột. */
class GetSavedStatementMappingUseCase @Inject constructor(private val repository: StatementImportRepository) {
    suspend operator fun invoke(accountId: String): AppResult<SavedColumnMapping?> = repository.savedMapping(accountId)
}

/** Lưu cách chọn cột cho tài khoản để lần nhập sau không phải chọn lại. */
class SaveStatementMappingUseCase @Inject constructor(private val repository: StatementImportRepository) {
    suspend operator fun invoke(params: SaveMappingParams): AppResult<SavedColumnMapping> = repository.saveMapping(params)
}
