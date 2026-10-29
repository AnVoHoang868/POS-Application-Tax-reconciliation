package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.returns.CreateReturnParams
import com.pos.tax.reconciliation.domain.model.returns.ReturnFilter
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice

/** Trả hàng theo hóa đơn gốc (M8). Giá hoàn, kho và quỹ do máy chủ tính. */
interface ReturnRepository {
    /** Tài khoản hoàn tiền không số dư (GET /returns/refund-accounts). */
    suspend fun refundAccounts(): AppResult<List<com.pos.tax.reconciliation.domain.model.pos.PaymentOption>>

    /** Tra theo mã hóa đơn, số điện thoại khách hoặc serial. */
    suspend fun lookup(query: String): AppResult<List<ReturnableInvoice>>

    /** 201 khi tạo mới, 200 khi gửi lại cùng id: cả hai đều trả về phiếu. */
    suspend fun create(params: CreateReturnParams): AppResult<ReturnOrder>

    suspend fun returns(filter: ReturnFilter, cursor: String?): AppResult<PagedResult<ReturnSummary>>
    suspend fun returnOrder(id: String): AppResult<ReturnOrder>
    suspend fun approve(id: String): AppResult<ReturnOrder>
    suspend fun reject(id: String, reason: String): AppResult<ReturnOrder>
}
