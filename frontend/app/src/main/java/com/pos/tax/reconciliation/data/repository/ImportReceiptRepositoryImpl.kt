package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.ImportReceiptApiService
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptCancelDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptCreateDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptLineCreateDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.importreceipt.CreateImportReceiptParams
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceipt
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptFilter
import com.pos.tax.reconciliation.domain.repository.ImportReceiptRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ImportReceiptRepositoryImpl @Inject constructor(
    private val api: ImportReceiptApiService
) : ImportReceiptRepository {

    override suspend fun paymentAccounts(): AppResult<List<com.pos.tax.reconciliation.domain.model.cashbook.CashbookAccountOption>> =
        safeApiCall { api.paymentAccounts() }.map { list -> list.map { it.toDomain() } }

    override suspend fun list(filter: ImportReceiptFilter, cursor: String?): AppResult<PagedResult<ImportReceipt>> =
        safeApiCall {
            api.list(
                query = filter.query.trim().takeIf { it.isNotEmpty() },
                supplierId = filter.supplierId,
                status = filter.status?.code,
                fromDate = filter.fromDate,
                toDate = filter.toDate,
                cursor = cursor
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun get(id: String): AppResult<ImportReceiptDetail> =
        safeApiCall { api.get(id) }.map { it.toDomain() }

    override suspend fun create(params: CreateImportReceiptParams): AppResult<ImportReceipt> {
        val dto = ImportReceiptCreateDto(
            id = params.id,
            supplierId = params.supplierId,
            importTime = params.importTime,
            lines = params.lines.map {
                ImportReceiptLineCreateDto(
                    productId = it.productId,
                    quantity = it.quantity,
                    unitPrice = it.unitPrice,
                    batchCode = it.batchCode?.trim()?.takeIf { code -> code.isNotEmpty() },
                    expiryDate = it.expiryDate
                )
            },
            paidAmount = params.paidAmount,
            // Không trả ngay thì không gửi tài khoản (máy chủ chỉ cần khi paid_amount > 0).
            accountId = params.accountId?.takeIf { params.paidAmount > 0 },
            dueDate = params.dueDate,
            note = params.note?.trim()?.takeIf { it.isNotEmpty() }
        )
        return safeApiCall { api.create(dto) }.map { it.toDomain() }
    }

    override suspend fun cancel(id: String, reason: String): AppResult<ImportReceipt> =
        safeApiCall { api.cancel(id, ImportReceiptCancelDto(reason.trim())) }.map { it.toDomain() }
}
