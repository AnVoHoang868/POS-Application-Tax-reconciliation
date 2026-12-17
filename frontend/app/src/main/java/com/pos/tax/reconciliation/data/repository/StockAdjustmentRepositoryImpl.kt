package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.core.util.toQuantityString
import com.pos.tax.reconciliation.data.remote.api.StockAdjustmentApiService
import com.pos.tax.reconciliation.data.remote.dto.stockcount.CancelAdjustmentRequestDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.CountLineRequestDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.CreateAdjustmentRequestDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.LineKeyDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.NewBatchRequestDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.UpdateAdjustmentRequestDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentFilter
import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentSummary
import com.pos.tax.reconciliation.domain.model.stockcount.CountLineParams
import com.pos.tax.reconciliation.domain.model.stockcount.CreateAdjustmentParams
import com.pos.tax.reconciliation.domain.model.stockcount.StockAdjustment
import com.pos.tax.reconciliation.domain.model.stockcount.UpdateAdjustmentParams
import com.pos.tax.reconciliation.domain.repository.StockAdjustmentRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StockAdjustmentRepositoryImpl @Inject constructor(
    private val api: StockAdjustmentApiService
) : StockAdjustmentRepository {

    override suspend fun create(params: CreateAdjustmentParams): AppResult<StockAdjustment> =
        safeApiCall {
            api.create(
                CreateAdjustmentRequestDto(
                    id = params.id,
                    adjustmentType = params.type.code,
                    reason = params.reason.cleaned(),
                    lines = params.lines.map { it.toDto() }
                )
            )
        }.map { it.toDomain() }

    override suspend fun update(id: String, params: UpdateAdjustmentParams): AppResult<StockAdjustment> =
        safeApiCall {
            api.update(
                id,
                UpdateAdjustmentRequestDto(
                    reason = params.reason.cleaned(),
                    lines = params.lines.map { it.toDto() },
                    removeLines = params.removeLines.map { LineKeyDto(it.productId, it.batchId) }
                )
            )
        }.map { it.toDomain() }

    override suspend fun adjustments(
        filter: AdjustmentFilter,
        cursor: String?
    ): AppResult<PagedResult<AdjustmentSummary>> =
        safeApiCall {
            api.adjustments(status = filter.status?.code, fromDate = filter.fromDate, toDate = filter.toDate, cursor = cursor)
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun adjustment(id: String): AppResult<StockAdjustment> =
        safeApiCall { api.adjustment(id) }.map { it.toDomain() }

    override suspend fun approve(id: String): AppResult<StockAdjustment> =
        safeApiCall { api.approve(id) }.map { it.toDomain() }

    override suspend fun cancel(id: String, reason: String?): AppResult<StockAdjustment> =
        safeApiCall { api.cancel(id, CancelAdjustmentRequestDto(reason.cleaned())) }.map { it.toDomain() }
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

private fun CountLineParams.toDto() = CountLineRequestDto(
    productId = productId,
    batchId = batchId,
    newBatch = newBatch?.let { NewBatchRequestDto(it.batchCode, it.expiryDate) },
    actualQuantity = actualQuantity.toQuantityString(),
    countedAt = countedAt
)
