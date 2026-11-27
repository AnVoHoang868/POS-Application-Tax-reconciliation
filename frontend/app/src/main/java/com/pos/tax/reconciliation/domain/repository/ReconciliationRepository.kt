package com.pos.tax.reconciliation.domain.repository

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

/** M10 đối soát ngân hàng. Mọi hàm cần cờ `reconciliation.manage`; ghi cần gói còn hiệu lực. */
interface ReconciliationRepository {
    suspend fun dashboard(): AppResult<ReconDashboard>
    suspend fun list(filter: ReconListFilter, cursor: String?, limit: Int = PAGE_SIZE): AppResult<PagedResult<BankTransaction>>
    suspend fun unverified(cursor: String?, limit: Int = PAGE_SIZE): AppResult<UnverifiedPage>
    suspend fun detail(id: String): AppResult<ReconDetail>
    suspend fun resolve(id: String, params: ResolveParams): AppResult<ReconDetail>
    suspend fun importStatement(request: ImportRequest): AppResult<ImportSummary>

    /** Cấu hình cột đã lưu của tài khoản; `Success(null)` khi chưa lưu. */
    suspend fun getMapping(accountId: String): AppResult<ColumnMapping?>
    suspend fun saveMapping(accountId: String, mapping: ColumnMapping): AppResult<ColumnMapping>

    companion object {
        const val PAGE_SIZE = 30
    }
}
