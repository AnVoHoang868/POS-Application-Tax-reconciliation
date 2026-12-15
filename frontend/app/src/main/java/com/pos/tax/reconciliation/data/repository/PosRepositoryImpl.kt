package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.PosApiService
import com.pos.tax.reconciliation.data.remote.dto.pos.BuyerDto
import com.pos.tax.reconciliation.data.remote.dto.pos.CancelPendingDto
import com.pos.tax.reconciliation.data.remote.dto.pos.CheckoutItemDto
import com.pos.tax.reconciliation.data.remote.dto.pos.CheckoutRequestDto
import com.pos.tax.reconciliation.data.remote.dto.pos.ConfirmPaymentDto
import com.pos.tax.reconciliation.data.remote.dto.pos.ManualDiscountDto
import com.pos.tax.reconciliation.data.remote.dto.pos.PaymentInputDto
import com.pos.tax.reconciliation.data.remote.dto.pos.PriceOverrideDto
import com.pos.tax.reconciliation.domain.model.PagedResult
import com.pos.tax.reconciliation.domain.model.pos.BuyerRules
import com.pos.tax.reconciliation.domain.model.pos.CheckoutParams
import com.pos.tax.reconciliation.domain.model.pos.Invoice
import com.pos.tax.reconciliation.domain.model.pos.InvoiceFilter
import com.pos.tax.reconciliation.domain.model.pos.InvoiceSummary
import com.pos.tax.reconciliation.domain.model.pos.PaymentOption
import com.pos.tax.reconciliation.domain.model.pos.PaymentParams
import com.pos.tax.reconciliation.domain.model.pos.Receipt
import com.pos.tax.reconciliation.domain.model.pos.StockLevel
import com.pos.tax.reconciliation.domain.repository.PosRepository
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PosRepositoryImpl @Inject constructor(
    private val api: PosApiService
) : PosRepository {

    override suspend fun paymentOptions(): AppResult<List<PaymentOption>> =
        safeApiCall { api.paymentOptions() }.map { list -> list.map { it.toDomain() } }

    override suspend fun stockLevels(productIds: List<String>): AppResult<Map<String, StockLevel>> {
        val ids = productIds.distinct()
        if (ids.isEmpty()) return AppResult.Success(emptyMap())
        val levels = mutableMapOf<String, StockLevel>()
        for (chunk in ids.chunked(STOCK_IDS_PER_CALL)) { // the server takes at most 100 ids per call
            when (val result = safeApiCall { api.stock(chunk) }) {
                is AppResult.Success -> result.data.forEach { levels[it.productId] = it.toDomain() }
                is AppResult.Failure -> return result
                AppResult.Loading -> Unit
            }
        }
        return AppResult.Success(levels)
    }

    override suspend fun checkout(params: CheckoutParams): AppResult<Invoice> =
        safeApiCall { api.checkout(params.toDto()) }.map { it.toDomain() }

    override suspend fun invoices(filter: InvoiceFilter, cursor: String?): AppResult<PagedResult<InvoiceSummary>> =
        safeApiCall {
            api.invoices(
                query = filter.query.trim().takeIf { it.isNotEmpty() },
                status = filter.status?.code,
                fromDate = filter.fromDate,
                toDate = filter.toDate,
                cursor = cursor,
                productId = filter.productId,
                paymentMethod = filter.paymentMethod,
                dateBasis = filter.dateBasis
            )
        }.map { page -> PagedResult(page.items.map { it.toDomain() }, page.nextCursor, page.total) }

    override suspend fun invoice(id: String): AppResult<Invoice> =
        safeApiCall { api.invoice(id) }.map { it.toDomain() }

    override suspend fun addPayment(invoiceId: String, payment: PaymentParams): AppResult<Invoice> =
        safeApiCall { api.addPayment(invoiceId, payment.toDto()) }.map { it.toDomain() }

    override suspend fun cancelPayment(invoiceId: String, paymentId: String): AppResult<Invoice> =
        safeApiCall { api.cancelPayment(invoiceId, paymentId) }.map { it.toDomain() }

    override suspend fun confirmPayment(invoiceId: String, paymentId: String, note: String?): AppResult<Invoice> =
        safeApiCall { api.confirmPayment(invoiceId, paymentId, ConfirmPaymentDto(note?.trim()?.takeIf { it.isNotEmpty() })) }
            .map { it.toDomain() }

    override suspend fun cancelPending(invoiceId: String, reason: String): AppResult<Invoice> =
        safeApiCall { api.cancelPending(invoiceId, CancelPendingDto(reason.trim())) }.map { it.toDomain() }

    override suspend fun receipt(invoiceId: String): AppResult<Receipt> =
        safeApiCall { api.receipt(invoiceId) }.map { it.toDomain() }
}

private fun PaymentParams.toDto() = PaymentInputDto(
    id = id,
    method = method.code,
    accountId = accountId,
    amount = amount,
    tenderedAmount = tenderedAmount
)

private fun CheckoutParams.toDto() = CheckoutRequestDto(
    id = id,
    deviceId = deviceId,
    customerId = customerId,
    voucherCode = voucherCode?.trim()?.takeIf { it.isNotEmpty() },
    manualDiscount = manualDiscount?.let { ManualDiscountDto(it.amount, it.reason.trim()) },
    loyaltyPointsToRedeem = loyaltyPointsToRedeem,
    items = items.map {
        CheckoutItemDto(
            productId = it.productId,
            quantity = BigDecimal.valueOf(it.quantity).setScale(QUANTITY_SCALE, RoundingMode.HALF_UP).toPlainString(),
            serial = it.serial?.trim()?.takeIf { s -> s.isNotEmpty() },
            priceOverride = it.priceOverride?.let { o -> PriceOverrideDto(o.price, o.reason.trim()) }
        )
    },
    payments = payments.map { it.toDto() },
    note = note?.trim()?.takeIf { it.isNotEmpty() },
    buyer = buyer?.let {
        BuyerDto(
            type = it.type, name = it.name.trim(), taxCode = it.taxCode?.let { c -> BuyerRules.normalizeTaxCode(c) },
            address = it.address?.trim()?.takeIf { a -> a.isNotEmpty() },
            email = it.email?.trim()?.takeIf { e -> e.isNotEmpty() }
        )
    }
)

private const val QUANTITY_SCALE = 3
private const val STOCK_IDS_PER_CALL = 100
