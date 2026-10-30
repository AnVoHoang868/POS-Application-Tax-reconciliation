package com.pos.tax.reconciliation.domain.usecase.supplierdebt

import com.pos.tax.reconciliation.core.result.AppResult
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

class GetSupplierDebtsUseCase @Inject constructor(private val repository: SupplierDebtRepository) {
    suspend operator fun invoke(filter: SupplierDebtFilter, cursor: String?): AppResult<PagedResult<SupplierDebt>> =
        repository.list(filter, cursor)
}

class GetDebtSummaryUseCase @Inject constructor(private val repository: SupplierDebtRepository) {
    suspend operator fun invoke(): AppResult<DebtSummary> = repository.summary()
}

class GetSupplierDebtUseCase @Inject constructor(private val repository: SupplierDebtRepository) {
    suspend operator fun invoke(id: String): AppResult<SupplierDebtDetail> = repository.get(id)
}

class GetDebtPayAccountsUseCase @Inject constructor(private val repository: SupplierDebtRepository) {
    suspend operator fun invoke(): AppResult<List<DebtPayAccount>> = repository.paymentAccounts()
}

class PaySupplierDebtUseCase @Inject constructor(private val repository: SupplierDebtRepository) {
    suspend operator fun invoke(params: PayDebtParams): AppResult<DebtPaymentResult> = repository.pay(params)
}
