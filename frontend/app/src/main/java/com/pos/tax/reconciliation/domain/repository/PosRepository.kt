package com.pos.tax.reconciliation.domain.repository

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

/** Bán hàng và thanh toán (M5). Giá, tồn, giảm giá do máy chủ tính; ứng dụng chỉ hiển thị kết quả. */
interface PosRepository {
    suspend fun paymentOptions(): AppResult<List<PaymentOption>>

    /** Tồn bán được theo máy chủ, theo mã sản phẩm; mã không thuộc cửa hàng không có trong kết quả. */
    suspend fun stockLevels(productIds: List<String>): AppResult<Map<String, StockLevel>>

    /** 201 khi tạo mới, 200 khi gửi lại cùng id: cả hai đều trả về hóa đơn. */
    suspend fun checkout(params: CheckoutParams): AppResult<Invoice>

    suspend fun invoices(filter: InvoiceFilter, cursor: String?): AppResult<PagedResult<InvoiceSummary>>
    suspend fun invoice(id: String): AppResult<Invoice>

    /** Thêm khoản cho phần còn thiếu của hóa đơn đang chờ. */
    suspend fun addPayment(invoiceId: String, payment: PaymentParams): AppResult<Invoice>
    suspend fun cancelPayment(invoiceId: String, paymentId: String): AppResult<Invoice>
    suspend fun confirmPayment(invoiceId: String, paymentId: String, note: String?): AppResult<Invoice>
    suspend fun cancelPending(invoiceId: String, reason: String): AppResult<Invoice>
    suspend fun receipt(invoiceId: String): AppResult<Receipt>
}
