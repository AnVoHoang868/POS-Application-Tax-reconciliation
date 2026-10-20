package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallNoContent
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.CustomerApiService
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerCreateDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerUpdateDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.customer.CreateCustomerParams
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.pos.tax.reconciliation.domain.model.customer.UpdateCustomerParams
import com.pos.tax.reconciliation.domain.repository.CustomerRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CustomerRepositoryImpl @Inject constructor(
    private val api: CustomerApiService
) : CustomerRepository {

    override suspend fun list(filter: CustomerFilter, cursor: String?): AppResult<PagedResult<Customer>> =
        safeApiCall {
            api.list(
                query = filter.query.trim().takeIf { it.isNotEmpty() },
                status = filter.status,
                cursor = cursor
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun get(id: String): AppResult<CustomerDetail> =
        safeApiCall { api.get(id) }.map { it.toDomain() }

    override suspend fun create(params: CreateCustomerParams): AppResult<Customer> {
        val dto = CustomerCreateDto(
            id = params.id,
            name = params.name.trim(),
            phone = params.phone?.trim()?.takeIf { it.isNotEmpty() },
            email = params.email?.trim()?.takeIf { it.isNotEmpty() },
            address = params.address?.trim()?.takeIf { it.isNotEmpty() },
            note = params.note?.trim()?.takeIf { it.isNotEmpty() }
        )
        return safeApiCall { api.create(dto) }.map { it.toDomain() }
    }

    override suspend fun update(id: String, params: UpdateCustomerParams): AppResult<Customer> {
        // Chuỗi rỗng = xóa trường (máy chủ chuẩn hóa về null).
        val dto = CustomerUpdateDto(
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

    override suspend fun invoices(id: String, cursor: String?): AppResult<PagedResult<CustomerInvoice>> =
        safeApiCall { api.invoices(id, cursor = cursor) }
            .map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }
}
