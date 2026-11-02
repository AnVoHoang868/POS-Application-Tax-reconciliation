package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.importreceipt.CreateImportReceiptParams
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter

interface ImportReceiptRepository {
    suspend fun paymentAccounts(): AppResult<List<com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption>>
    suspend fun list(filter: ImportReceiptFilter, cursor: String?): AppResult<PagedResult<ImportReceipt>>
    suspend fun get(id: String): AppResult<ImportReceiptDetail>
    /** 201 khi tạo mới, 200 khi gửi lại cùng id: cả hai đều trả về phiếu. */
    suspend fun create(params: CreateImportReceiptParams): AppResult<ImportReceipt>
    /** Chỉ hủy được khi chưa trả nợ đợt nào và hàng chưa bị xuất (IMPORT_CANNOT_CANCEL nếu không). */
    suspend fun cancel(id: String, reason: String): AppResult<ImportReceipt>
}
