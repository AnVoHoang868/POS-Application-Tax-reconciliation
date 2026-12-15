package com.pos.tax.reconciliation.domain.usecase.pos

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.pos.CheckoutParams
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentParams
import com.pos.tax.reconciliation.domain.model.pos.Receipt
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.repository.PosRepository
import javax.inject.Inject

class GetPaymentOptionsUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(): AppResult<List<PaymentOption>> = repository.paymentOptions()
}

class GetStockLevelsUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(productIds: List<String>): AppResult<Map<String, StockLevel>> =
        repository.stockLevels(productIds)
}

class CheckoutUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(params: CheckoutParams): AppResult<Invoice> = repository.checkout(params)
}

class GetInvoicesUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(filter: InvoiceFilter, cursor: String?): AppResult<PagedResult<InvoiceSummary>> =
        repository.invoices(filter, cursor)
}

class GetInvoiceUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(id: String): AppResult<Invoice> = repository.invoice(id)
}

class AddPaymentUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(invoiceId: String, payment: PaymentParams): AppResult<Invoice> =
        repository.addPayment(invoiceId, payment)
}

class CancelPaymentUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(invoiceId: String, paymentId: String): AppResult<Invoice> =
        repository.cancelPayment(invoiceId, paymentId)
}

class ConfirmPaymentUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(invoiceId: String, paymentId: String, note: String?): AppResult<Invoice> =
        repository.confirmPayment(invoiceId, paymentId, note)
}

class CancelPendingInvoiceUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(invoiceId: String, reason: String): AppResult<Invoice> =
        repository.cancelPending(invoiceId, reason)
}

class GetReceiptUseCase @Inject constructor(private val repository: PosRepository) {
    suspend operator fun invoke(invoiceId: String): AppResult<Receipt> = repository.receipt(invoiceId)
}
