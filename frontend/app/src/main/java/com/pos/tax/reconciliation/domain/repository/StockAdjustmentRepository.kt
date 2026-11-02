package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentFilter
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import com.pos.tax.reconciliation.domain.model.stockcount.CreateAdjustmentParams
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.domain.model.stockcount.UpdateAdjustmentParams

/** Kiểm kê kho (M8): nháp, sửa, duyệt, hủy. */
interface StockAdjustmentRepository {
    /** 201 khi tạo mới, 200 khi gửi lại cùng id: cả hai đều trả về phiếu. */
    suspend fun create(params: CreateAdjustmentParams): AppResult<StockAdjustment>

    suspend fun update(id: String, params: UpdateAdjustmentParams): AppResult<StockAdjustment>
    suspend fun adjustments(filter: AdjustmentFilter, cursor: String?): AppResult<PagedResult<AdjustmentSummary>>
    suspend fun adjustment(id: String): AppResult<StockAdjustment>
    suspend fun approve(id: String): AppResult<StockAdjustment>
    suspend fun cancel(id: String, reason: String?): AppResult<StockAdjustment>
}
