package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptCancelDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptCreateDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptDetailDto
import com.pos.tax.reconciliation.data.remote.dto.importreceipt.ImportReceiptDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ImportReceiptApiService {
    /** Cần import.create. Tài khoản để chọn chi tiền trả NCC, KHÔNG có số dư (cùng schema account-options). */
    @GET("import-receipts/payment-accounts")
    suspend fun paymentAccounts(): Response<ApiEnvelope<List<com.pos.tax.reconciliation.data.remote.dto.cashbook.AccountOptionDto>>>

    /** Cần import.create hoặc debt.pay. Mới nhất trước. */
    @GET("import-receipts")
    suspend fun list(
        @Query("q") query: String? = null,
        @Query("supplier_id") supplierId: String? = null,
        @Query("status") status: String? = null,
        @Query("from") fromDate: String? = null,
        @Query("to") toDate: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<ImportReceiptDto>>>

    /** Cần import.create. 201 khi tạo mới, 200 khi gửi lại cùng id và cùng nội dung, 409 DUPLICATE_REQUEST khi khác nội dung. */
    @POST("import-receipts")
    suspend fun create(@Body body: ImportReceiptCreateDto): Response<ApiEnvelope<ImportReceiptDto>>

    @GET("import-receipts/{id}")
    suspend fun get(@Path("id") id: String): Response<ApiEnvelope<ImportReceiptDetailDto>>

    /** Cần import.create. 422 IMPORT_CANNOT_CANCEL (details.reason), 409 STATE_CONFLICT nếu đã hủy. */
    @POST("import-receipts/{id}/cancel")
    suspend fun cancel(
        @Path("id") id: String,
        @Body body: ImportReceiptCancelDto
    ): Response<ApiEnvelope<ImportReceiptDto>>
}
