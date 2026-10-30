package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.WarrantyApiService
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.repository.WarrantyRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Chỉ GET, không đệm bền. `q` đã được lớp trên cắt và lọc ký tự; không ghi vào log. */
@Singleton
class WarrantyRepositoryImpl @Inject constructor(
    private val api: WarrantyApiService
) : WarrantyRepository {

    override suspend fun search(query: String, cursor: String?): AppResult<PagedResult<WarrantyItem>> =
        safeApiCall { api.search(query, PAGE_SIZE, cursor) }
            .map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun list(status: WarrantyStatus, cursor: String?): AppResult<PagedResult<WarrantyItem>> =
        safeApiCall { api.list(status.code, PAGE_SIZE, cursor) }
            .map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun get(invoiceDetailId: String): AppResult<WarrantyItem> =
        safeApiCall { api.get(invoiceDetailId) }.map { it.toDomain() }

    companion object {
        const val PAGE_SIZE = 50
    }
}
