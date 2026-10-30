package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallNoContent
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.SupplierApiService
import com.pos.tax.reconciliation.data.remote.dto.supplier.SupplierCreateDto
import com.pos.tax.reconciliation.data.remote.dto.supplier.SupplierUpdateDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.supplier.CreateSupplierParams
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail
import com.pos.tax.reconciliation.domain.model.supplier.SupplierFilter
import com.pos.tax.reconciliation.domain.model.supplier.UpdateSupplierParams
import com.pos.tax.reconciliation.domain.repository.SupplierRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SupplierRepositoryImpl @Inject constructor(
    private val api: SupplierApiService
) : SupplierRepository {

    override suspend fun list(filter: SupplierFilter, cursor: String?): AppResult<PagedResult<Supplier>> =
        safeApiCall {
            api.list(
                query = filter.query.trim().takeIf { it.isNotEmpty() },
                status = filter.status,
                hasDebt = filter.hasDebt,
                cursor = cursor
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun get(id: String): AppResult<SupplierDetail> =
        safeApiCall { api.get(id) }.map { it.toDomain() }

    override suspend fun create(params: CreateSupplierParams): AppResult<Supplier> {
        val dto = SupplierCreateDto(
            name = params.name.trim(),
            phone = params.phone?.trim()?.takeIf { it.isNotEmpty() },
            email = params.email?.trim()?.takeIf { it.isNotEmpty() },
            address = params.address?.trim()?.takeIf { it.isNotEmpty() },
            note = params.note?.trim()?.takeIf { it.isNotEmpty() }
        )
        return safeApiCall { api.create(dto) }.map { it.toDomain() }
    }

    override suspend fun update(id: String, params: UpdateSupplierParams): AppResult<Supplier> {
        // Chuỗi rỗng = xóa trường (máy chủ chuẩn hóa về null).
        val dto = SupplierUpdateDto(
            name = params.name.trim(),
            phone = params.phone.trim(),
            email = params.email.trim(),
            address = params.address.trim(),
            note = params.note.trim(),
            status = if (params.isActive) "ACTIVE" else "INACTIVE"
        )
        return safeApiCall { api.update(id, dto) }.map { it.toDomain() }
    }

    override suspend fun delete(id: String): AppResult<Unit> = safeApiCallNoContent { api.delete(id) }
}
