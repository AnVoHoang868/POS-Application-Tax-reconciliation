package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.returns.CreateReturnRequestDto
import com.pos.tax.reconciliation.data.remote.dto.returns.LookupInvoiceDto
import com.pos.tax.reconciliation.data.remote.dto.returns.RejectReturnRequestDto
import com.pos.tax.reconciliation.data.remote.dto.returns.ReturnDto
import com.pos.tax.reconciliation.data.remote.dto.returns.ReturnSummaryDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** M8 trả hàng, mọi đường dẫn dưới `/returns`. Tạo/tra cứu cần `return.create`; duyệt/từ chối cần `return.approve`. */
interface ReturnApiService {
    /** Cần return.create. Tài khoản hoàn tiền, KHÔNG có số dư (cùng schema account-options). */
    @GET("returns/refund-accounts")
    suspend fun refundAccounts(): Response<ApiEnvelope<List<com.pos.tax.reconciliation.data.remote.dto.cashbook.AccountOptionDto>>>

    @GET("returns/lookup")
    suspend fun lookup(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20
    ): Response<ApiEnvelope<List<LookupInvoiceDto>>>

    /** 201 khi tạo mới, 200 khi gửi lại cùng id và cùng nội dung, 409 DUPLICATE_REQUEST khi khác nội dung. */
    @POST("returns")
    suspend fun create(@Body body: CreateReturnRequestDto): Response<ApiEnvelope<ReturnDto>>

    @GET("returns")
    suspend fun returns(
        @Query("status") status: String? = null,
        @Query("invoice_id") invoiceId: String? = null,
        @Query("from") fromDate: String? = null,
        @Query("to") toDate: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<ReturnSummaryDto>>>

    @GET("returns/{id}")
    suspend fun returnOrder(@Path("id") id: String): Response<ApiEnvelope<ReturnDto>>

    /** Người lập phiếu không tự duyệt: 403 RETURN_SELF_APPROVAL. */
    @POST("returns/{id}/approve")
    suspend fun approve(@Path("id") id: String): Response<ApiEnvelope<ReturnDto>>

    @POST("returns/{id}/reject")
    suspend fun reject(
        @Path("id") id: String,
        @Body body: RejectReturnRequestDto
    ): Response<ApiEnvelope<ReturnDto>>
}
