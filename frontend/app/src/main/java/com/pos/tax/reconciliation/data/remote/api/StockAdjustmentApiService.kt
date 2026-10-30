package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.stockcount.AdjustmentDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.AdjustmentSummaryDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.CancelAdjustmentRequestDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.CreateAdjustmentRequestDto
import com.pos.tax.reconciliation.data.remote.dto.stockcount.UpdateAdjustmentRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** M8 kiểm kê, mọi đường dẫn dưới `/stock-adjustments`. Đếm cần `stock.count`; duyệt cần `stock.adjust.approve`. */
interface StockAdjustmentApiService {
    /** 201 khi tạo mới, 200 khi gửi lại cùng id và cùng nội dung. */
    @POST("stock-adjustments")
    suspend fun create(@Body body: CreateAdjustmentRequestDto): Response<ApiEnvelope<AdjustmentDto>>

    @PATCH("stock-adjustments/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Body body: UpdateAdjustmentRequestDto
    ): Response<ApiEnvelope<AdjustmentDto>>

    @GET("stock-adjustments")
    suspend fun adjustments(
        @Query("status") status: String? = null,
        @Query("from") fromDate: String? = null,
        @Query("to") toDate: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<AdjustmentSummaryDto>>>

    @GET("stock-adjustments/{id}")
    suspend fun adjustment(@Path("id") id: String): Response<ApiEnvelope<AdjustmentDto>>

    /** 409 ADJUSTMENT_NOT_DRAFT nếu đã duyệt hoặc đã hủy. */
    @POST("stock-adjustments/{id}/approve")
    suspend fun approve(@Path("id") id: String): Response<ApiEnvelope<AdjustmentDto>>

    @POST("stock-adjustments/{id}/cancel")
    suspend fun cancel(
        @Path("id") id: String,
        @Body body: CancelAdjustmentRequestDto
    ): Response<ApiEnvelope<AdjustmentDto>>
}
