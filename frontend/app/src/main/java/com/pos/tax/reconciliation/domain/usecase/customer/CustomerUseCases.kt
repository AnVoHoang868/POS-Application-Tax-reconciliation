package com.pos.tax.reconciliation.domain.usecase.customer

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.customer.CreateCustomerParams
import com.pos.tax.reconciliation.domain.model.customer.Customer
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerFilter
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.pos.tax.reconciliation.domain.model.customer.UpdateCustomerParams
import com.pos.tax.reconciliation.domain.repository.CustomerRepository
import javax.inject.Inject

class GetCustomersUseCase @Inject constructor(private val repository: CustomerRepository) {
    suspend operator fun invoke(filter: CustomerFilter, cursor: String?): AppResult<PagedResult<Customer>> =
        repository.list(filter, cursor)
}

class GetCustomerUseCase @Inject constructor(private val repository: CustomerRepository) {
    suspend operator fun invoke(id: String): AppResult<CustomerDetail> = repository.get(id)
}

class CreateCustomerUseCase @Inject constructor(private val repository: CustomerRepository) {
    suspend operator fun invoke(params: CreateCustomerParams): AppResult<Customer> = repository.create(params)
}

class UpdateCustomerUseCase @Inject constructor(private val repository: CustomerRepository) {
    suspend operator fun invoke(id: String, params: UpdateCustomerParams): AppResult<Customer> =
        repository.update(id, params)
}

class DeleteCustomerUseCase @Inject constructor(private val repository: CustomerRepository) {
    suspend operator fun invoke(id: String): AppResult<Unit> = repository.delete(id)
}

class GetCustomerInvoicesUseCase @Inject constructor(private val repository: CustomerRepository) {
    suspend operator fun invoke(id: String, cursor: String?): AppResult<PagedResult<CustomerInvoice>> =
        repository.invoices(id, cursor)
}
