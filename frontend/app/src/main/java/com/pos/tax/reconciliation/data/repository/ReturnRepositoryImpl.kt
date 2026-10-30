package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.core.util.toQuantityString
import com.pos.tax.reconciliation.data.remote.api.ReturnApiService
import com.pos.tax.reconciliation.data.remote.dto.returns.CreateReturnRequestDto
import com.pos.tax.reconciliation.data.remote.dto.returns.RejectReturnRequestDto
import com.pos.tax.reconciliation.data.remote.dto.returns.ReturnLineRequestDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.returns.CreateReturnParams
import com.pos.tax.reconciliation.domain.model.returns.ReturnFilter
import com.pos.tax.reconciliation.domain.model.returns.ReturnOrder
import com.pos.tax.reconciliation.domain.model.returns.ReturnSummary
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import com.pos.tax.reconciliation.domain.repository.ReturnRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReturnRepositoryImpl @Inject constructor(
    private val api: ReturnApiService
) : ReturnRepository {

    override suspend fun refundAccounts(): AppResult<List<com.pos.tax.reconciliation.domain.model.pos.PaymentOption>> =
        safeApiCall { api.refundAccounts() }.map { list ->
            list.map { o ->
                com.pos.tax.reconciliation.domain.model.pos.PaymentOption(
                    id = o.id, name = o.name, accountType = o.accountType, bankName = o.bankName,
                    supportsQr = false, methods = emptyList()
                )
            }
        }

    override suspend fun lookup(query: String): AppResult<List<ReturnableInvoice>> =
        safeApiCall { api.lookup(query.trim()) }.map { list -> list.map { it.toDomain() } }

    override suspend fun create(params: CreateReturnParams): AppResult<ReturnOrder> =
        safeApiCall { api.create(params.toDto()) }.map { it.toDomain() }

    override suspend fun returns(filter: ReturnFilter, cursor: String?): AppResult<PagedResult<ReturnSummary>> =
        safeApiCall {
            api.returns(
                status = filter.status?.code,
                invoiceId = filter.invoiceId,
                fromDate = filter.fromDate,
                toDate = filter.toDate,
                cursor = cursor
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun returnOrder(id: String): AppResult<ReturnOrder> =
        safeApiCall { api.returnOrder(id) }.map { it.toDomain() }

    override suspend fun approve(id: String): AppResult<ReturnOrder> =
        safeApiCall { api.approve(id) }.map { it.toDomain() }

    override suspend fun reject(id: String, reason: String): AppResult<ReturnOrder> =
        safeApiCall { api.reject(id, RejectReturnRequestDto(reason.trim())) }.map { it.toDomain() }
}

private fun CreateReturnParams.toDto() = CreateReturnRequestDto(
    id = id,
    invoiceId = invoiceId,
    lines = lines.map {
        ReturnLineRequestDto(
            invoiceDetailId = it.invoiceDetailId,
            quantity = it.quantity.toQuantityString(),
            serial = it.serial?.trim()?.takeIf { s -> s.isNotEmpty() },
            restock = it.restock,
            reason = it.reason?.trim()?.takeIf { r -> r.isNotEmpty() }
        )
    },
    refundMethod = refundMethod.code,
    accountId = accountId,
    reason = reason?.trim()?.takeIf { it.isNotEmpty() }
)
