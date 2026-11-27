package com.pos.tax.reconciliation.domain.usecase.reconciliation

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.reconciliation.BankTransaction
import com.pos.tax.reconciliation.domain.model.reconciliation.ColumnMapping
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportRequest
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportSummary
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconListFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.repository.ReconciliationRepository
import javax.inject.Inject

class GetReconDashboardUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(): AppResult<ReconDashboard> = repository.dashboard()
}

class ListReconTransactionsUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(filter: ReconListFilter, cursor: String?): AppResult<PagedResult<BankTransaction>> =
        repository.list(filter, cursor)
}

class ListUnverifiedPaymentsUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(cursor: String?): AppResult<UnverifiedPage> = repository.unverified(cursor)
}

class GetReconDetailUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(id: String): AppResult<ReconDetail> = repository.detail(id)
}

class ResolveReconUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(id: String, params: ResolveParams): AppResult<ReconDetail> = repository.resolve(id, params)
}

class ImportStatementUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(request: ImportRequest): AppResult<ImportSummary> = repository.importStatement(request)
}

class GetImportMappingUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(accountId: String): AppResult<ColumnMapping?> = repository.getMapping(accountId)
}

class SaveImportMappingUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(accountId: String, mapping: ColumnMapping): AppResult<ColumnMapping> =
        repository.saveMapping(accountId, mapping)
}
