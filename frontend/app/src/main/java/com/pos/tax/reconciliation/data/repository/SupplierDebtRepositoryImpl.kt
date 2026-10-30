package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.SupplierDebtApiService
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.DebtPayRequestDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayAccount
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPaymentResult
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtSummary
import com.pos.tax.reconciliation.domain.model.supplierdebt.PayDebtParams
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtDetail
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtFilter
import com.pos.tax.reconciliation.domain.repository.SupplierDebtRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupplierDebtRepositoryImpl @Inject constructor(
    private val api: SupplierDebtApiService
) : SupplierDebtRepository {

    override suspend fun list(filter: SupplierDebtFilter, cursor: String?): AppResult<PagedResult<SupplierDebt>> =
        safeApiCall {
            api.list(
                supplierId = filter.supplierId,
                status = filter.status?.code,
                overdue = filter.overdue,
                cursor = cursor
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun summary(): AppResult<DebtSummary> = safeApiCall { api.summary() }.map { it.toDomain() }

    override suspend fun paymentAccounts(): AppResult<List<DebtPayAccount>> =
        safeApiCall { api.paymentAccounts() }.map { list -> list.map { it.toDomain() } }

    override suspend fun get(id: String): AppResult<SupplierDebtDetail> =
        safeApiCall { api.get(id) }.map { it.toDomain() }

    override suspend fun pay(params: PayDebtParams): AppResult<DebtPaymentResult> =
        safeApiCall {
            api.pay(
                params.debtId,
                DebtPayRequestDto(
                    id = params.id,
                    amount = params.amount,
                    accountId = params.accountId,
                    note = params.note?.trim()?.takeIf { it.isNotEmpty() }
                )
            )
        }.map { it.toDomain() }
}
