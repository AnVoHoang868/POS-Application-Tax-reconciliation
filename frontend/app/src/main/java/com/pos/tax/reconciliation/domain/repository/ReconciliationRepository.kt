package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconPage
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams

/** M10: đọc tổng quan, danh sách, chi tiết đối soát và xử lý sai lệch. Không có bộ đệm: mọi lời gọi đi tới máy chủ. */
interface ReconciliationRepository {
    /** GET /reconciliation/dashboard. [fromIso], [toIso] yyyy-MM-dd (giờ Việt Nam), null = tất cả. */
    suspend fun dashboard(fromIso: String?, toIso: String?): AppResult<ReconDashboard>

    /** GET /reconciliation (phân trang cursor; `total` luôn null). */
    suspend fun list(filter: ReconFilter, cursor: String?): AppResult<ReconPage>

    /** GET /reconciliation/{id}. */
    suspend fun detail(id: String): AppResult<ReconDetail>

    /** POST /reconciliation/{id}/resolve; trả chi tiết sau xử lý. Không tự gửi lại (BR-M10-20). */
    suspend fun resolve(id: String, params: ResolveParams): AppResult<ReconDetail>

    /** GET /reconciliation/unverified-payments (chỉ đọc, cursor). */
    suspend fun unverifiedPayments(cursor: String?): AppResult<UnverifiedPage>

    /**
     * POST /bank-transactions. Gửi lại sau lỗi mạng dùng ĐÚNG [ManualTxnParams] (cùng `id`): máy chủ trả bản đã ghi với
     * `replayed = true`. Không bao giờ tự gửi lại ở tầng này.
     */
    suspend fun createManualTransaction(params: ManualTxnParams): AppResult<ManualTxnResult>
}
