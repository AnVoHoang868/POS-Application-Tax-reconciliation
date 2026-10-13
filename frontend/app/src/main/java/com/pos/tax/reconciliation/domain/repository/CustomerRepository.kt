package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.customer.CreateCustomerParams
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.pos.tax.reconciliation.domain.model.customer.UpdateCustomerParams

interface CustomerRepository {
    suspend fun list(filter: CustomerFilter, cursor: String?): AppResult<PagedResult<Customer>>
    suspend fun get(id: String): AppResult<CustomerDetail>
    suspend fun create(params: CreateCustomerParams): AppResult<Customer>
    suspend fun update(id: String, params: UpdateCustomerParams): AppResult<Customer>
    suspend fun delete(id: String): AppResult<Unit>
    suspend fun invoices(id: String, cursor: String?): AppResult<PagedResult<CustomerInvoice>>
}
