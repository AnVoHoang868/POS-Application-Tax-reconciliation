package com.pos.tax.reconciliation.domain.usecase.returns

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.repository.ReturnRepository
import com.pos.tax.reconciliation.domain.model.returns.ReturnableInvoice
import javax.inject.Inject

class LookupReturnableInvoicesUseCase @Inject constructor(private val repository: ReturnRepository) {
    suspend operator fun invoke(query: String): AppResult<List<ReturnableInvoice>> = repository.lookup(query)
}

/** Tài khoản hoàn tiền khi lập phiếu trả: không số dư (thay /pos/payment-options). */
class GetReturnRefundAccountsUseCase @javax.inject.Inject constructor(
    private val repository: com.pos.tax.reconciliation.domain.repository.ReturnRepository
) {
    suspend operator fun invoke(): com.pos.tax.reconciliation.core.result.AppResult<List<com.pos.tax.reconciliation.domain.model.pos.PaymentOption>> =
        repository.refundAccounts()
}
