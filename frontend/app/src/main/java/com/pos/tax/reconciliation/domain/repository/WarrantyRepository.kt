package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus

/** M6: chỉ đọc. Không có đệm bền (BR-M6-21). */
interface WarrantyRepository {
    suspend fun search(query: String, cursor: String?): AppResult<PagedResult<WarrantyItem>>
    suspend fun list(status: WarrantyStatus, cursor: String?): AppResult<PagedResult<WarrantyItem>>
    suspend fun get(invoiceDetailId: String): AppResult<WarrantyItem>
}
