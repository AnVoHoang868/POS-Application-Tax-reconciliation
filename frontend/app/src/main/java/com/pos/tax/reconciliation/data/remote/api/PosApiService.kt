package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.pos.CancelPendingDto
import com.pos.tax.reconciliation.data.remote.dto.pos.CheckoutRequestDto
import com.pos.tax.reconciliation.data.remote.dto.pos.ConfirmPaymentDto
import com.pos.tax.reconciliation.data.remote.dto.pos.InvoiceDto
import com.pos.tax.reconciliation.data.remote.dto.pos.InvoiceSummaryDto
import com.pos.tax.reconciliation.data.remote.dto.pos.PaymentInputDto
import com.pos.tax.reconciliation.data.remote.dto.pos.PaymentOptionDto
import com.pos.tax.reconciliation.data.remote.dto.pos.ReceiptDto
import com.pos.tax.reconciliation.data.remote.dto.pos.StockLevelDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** M5, mọi đường dẫn dưới `/pos`. Quyền `sale.create` trừ xác nhận thủ công (`payment.confirm_manual`). */
interface PosApiService {
    /** Tài khoản nhận tiền đang hoạt động, không kèm số dư. */
    @GET("pos/payment-options")
    suspend fun paymentOptions(): Response<ApiEnvelope<List<PaymentOptionDto>>>

    /** Tồn bán được (1..100 mã, lặp tham số `product_ids`); mã không thuộc cửa hàng bị bỏ qua. */
    @GET("pos/stock")
    suspend fun stock(@Query("product_ids") productIds: List<String>): Response<ApiEnvelope<List<StockLevelDto>>>

    /** 201 khi tạo mới, 200 khi gửi lại cùng id và cùng nội dung, 409 DUPLICATE_REQUEST khi khác nội dung. */
    @POST("pos/checkout")
    suspend fun checkout(@Body body: CheckoutRequestDto): Response<ApiEnvelope<InvoiceDto>>

    @GET("pos/invoices")
    suspend fun invoices(
        @Query("q") query: String? = null,
        @Query("status") status: String? = null,
        @Query("from") fromDate: String? = null,
        @Query("to") toDate: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null,
        @Query("product_id") productId: String? = null,
        @Query("payment_method") paymentMethod: String? = null,
        /** `completed` filters and sorts by completion day (Vietnam time), as `/reports/revenue` does; null = server default. */
        @Query("date_basis") dateBasis: String? = null
    ): Response<ApiEnvelope<Page<InvoiceSummaryDto>>>

    /** Hóa đơn chờ quá hạn được máy chủ hủy ngay khi truy cập. */
    @GET("pos/invoices/{id}")
    suspend fun invoice(@Path("id") id: String): Response<ApiEnvelope<InvoiceDto>>

    /** Chỉ khi PENDING_PAYMENT; số tiền không vượt phần còn thiếu. */
    @POST("pos/invoices/{id}/payments")
    suspend fun addPayment(
        @Path("id") invoiceId: String,
        @Body body: PaymentInputDto
    ): Response<ApiEnvelope<InvoiceDto>>

    @POST("pos/invoices/{id}/payments/{paymentId}/cancel")
    suspend fun cancelPayment(
        @Path("id") invoiceId: String,
        @Path("paymentId") paymentId: String
    ): Response<ApiEnvelope<InvoiceDto>>

    /** Cần `payment.confirm_manual`. Đủ 100% thì hóa đơn hoàn tất. */
    @POST("pos/invoices/{id}/payments/{paymentId}/confirm")
    suspend fun confirmPayment(
        @Path("id") invoiceId: String,
        @Path("paymentId") paymentId: String,
        @Body body: ConfirmPaymentDto
    ): Response<ApiEnvelope<InvoiceDto>>

    /** 409 INVOICE_COMPLETED_IMMUTABLE nếu đã hoàn tất. */
    @POST("pos/invoices/{id}/cancel-pending")
    suspend fun cancelPending(
        @Path("id") invoiceId: String,
        @Body body: CancelPendingDto
    ): Response<ApiEnvelope<InvoiceDto>>

    @GET("pos/invoices/{id}/receipt")
    suspend fun receipt(@Path("id") invoiceId: String): Response<ApiEnvelope<ReceiptDto>>
}
