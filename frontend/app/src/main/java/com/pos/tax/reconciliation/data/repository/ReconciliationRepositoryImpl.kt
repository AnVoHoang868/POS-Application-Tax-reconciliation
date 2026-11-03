package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.ReconciliationApiService
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ResolveRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnRequestDto
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnParams
import com.pos.tax.reconciliation.domain.model.reconciliation.ManualTxnResult
import com.pos.tax.reconciliation.domain.model.reconciliation.UnverifiedPage
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDashboard
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconFilter
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconPage
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolveParams
import com.pos.tax.reconciliation.domain.repository.ReconciliationRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ReconciliationRepositoryImpl @Inject constructor(
    private val api: ReconciliationApiService
) : ReconciliationRepository {

    override suspend fun dashboard(fromIso: String?, toIso: String?): AppResult<ReconDashboard> =
        safeApiCall { api.dashboard(fromIso, toIso) }.map { it.toDomain() }

    override suspend fun list(filter: ReconFilter, cursor: String?): AppResult<ReconPage> =
        safeApiCall {
            api.list(
                result = filter.results.toCsv { it.code },
                processingStatus = filter.statuses.toCsv { it.code },
                from = filter.fromIso,
                to = filter.toIso,
                cursor = cursor
            )
        }.map { page -> ReconPage(page.items.map { it.toDomain() }, page.nextCursor) }

    override suspend fun detail(id: String): AppResult<ReconDetail> =
        safeApiCall { api.detail(id) }.map { it.toDomain() }

    override suspend fun resolve(id: String, params: ResolveParams): AppResult<ReconDetail> =
        safeApiCall {
            api.resolve(
                id,
                ResolveRequestDto(
                    action = params.action.code,
                    paymentId = params.paymentId,
                    categoryId = params.categoryId,
                    note = params.note
                )
            )
        }.map { it.toDomain() }

    override suspend fun unverifiedPayments(cursor: String?): AppResult<UnverifiedPage> =
        safeApiCall { api.unverifiedPayments(cursor = cursor) }.map { it.toDomain() }

    override suspend fun createManualTransaction(params: ManualTxnParams): AppResult<ManualTxnResult> =
        safeApiCall {
            api.createBankTransaction(
                ManualTxnRequestDto(
                    id = params.id,
                    accountId = params.accountId,
                    transactionTime = params.transactionTimeIso,
                    amount = params.amount,
                    transactionType = params.type.code,
                    description = params.description,
                    sourceTransactionId = params.sourceTransactionId,
                    counterpartyName = params.counterpartyName,
                    counterpartyAccount = params.counterpartyAccount
                )
            )
        }.map { it.toDomain() }

    /** Nhiều giá trị phân cách bằng dấu phẩy theo thứ tự ổn định; rỗng thì không gửi tham số (không lọc). */
    private fun <T : Enum<T>> Set<T>.toCsv(code: (T) -> String): String? =
        if (isEmpty()) null else sortedBy { it.ordinal }.joinToString(",") { code(it) }
}
