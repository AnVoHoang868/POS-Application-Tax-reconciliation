package com.pos.tax.reconciliation.domain.usecase.reconciliation

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ImportPreview
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.model.reconciliation.PreviewImportParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconPage
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.repository.ReconciliationRepository
import com.pos.tax.reconciliation.domain.repository.StatementImportRepository
import javax.inject.Inject

/** Ghi và đối soát (POST imports, dry_run = false) với cùng `import_batch_id` đã dùng khi xem trước. */
class CommitStatementImportUseCase @Inject constructor(private val repository: StatementImportRepository) {
    suspend operator fun invoke(params: PreviewImportParams): AppResult<ImportPreview> = repository.commit(params)
}

class GetReconDashboardUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(fromIso: String?, toIso: String?): AppResult<ReconDashboard> =
        repository.dashboard(fromIso, toIso)
}

class GetReconListUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(filter: ReconFilter, cursor: String? = null): AppResult<ReconPage> =
        repository.list(filter, cursor)
}

class GetReconDetailUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(id: String): AppResult<ReconDetail> = repository.detail(id)
}

/** Danh sách khoản xác nhận thủ công quá hạn chưa thấy tiền về (S4, chỉ đọc). */
class GetUnverifiedPaymentsUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(cursor: String? = null): AppResult<UnverifiedPage> = repository.unverifiedPayments(cursor)
}

/** Nhập tay một giao dịch ngân hàng (S5). Gửi lại phải dùng đúng [ManualTxnParams] (cùng `id`). */
class CreateManualBankTransactionUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(params: ManualTxnParams): AppResult<ManualTxnResult> =
        repository.createManualTransaction(params)
}

class ResolveReconUseCase @Inject constructor(private val repository: ReconciliationRepository) {
    suspend operator fun invoke(id: String, params: ResolveParams): AppResult<ReconDetail> =
        repository.resolve(id, params)
}
