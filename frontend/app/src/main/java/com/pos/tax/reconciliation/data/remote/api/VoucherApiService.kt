package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.voucher.AvailableVoucherDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherCreateDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherValidateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.voucher.VoucherValidateResponseDto
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface VoucherApiService {
    /** Các lời gọi CRUD cần discount.manual. */
    @GET("vouchers")
    suspend fun list(
        @Query("status") status: String? = null,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<VoucherDto>>>

    @POST("vouchers")
    suspend fun create(@Body body: VoucherCreateDto): Response<ApiEnvelope<VoucherDto>>

    @GET("vouchers/{id}")
    suspend fun get(@Path("id") id: String): Response<ApiEnvelope<VoucherDto>>

    /**
     * Thân JSON dựng tay (xem VoucherRepositoryImpl): cần gửi null tường minh để bỏ giới hạn
     * (usage_limit, per_customer_limit, max_discount_amount), điều Moshi mặc định không làm.
     */
    @PATCH("vouchers/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Body body: RequestBody
    ): Response<ApiEnvelope<VoucherDto>>

    /** Cần discount.manual. 204; 409 VOUCHER_IN_USE nếu voucher đã từng được dùng. */
    @DELETE("vouchers/{id}")
    suspend fun delete(@Path("id") id: String): Response<Unit>

    /**
     * Cần sale.create (STAFF dùng được). Voucher đang hiệu lực kèm số giảm ước tính cho giỏ hiện tại;
     * voucher chưa đủ điều kiện vẫn có trong danh sách với `eligible = false` và `reason`.
     */
    @GET("vouchers/available")
    suspend fun available(
        @Query("order_amount") orderAmount: Long,
        @Query("customer_id") customerId: String? = null
    ): Response<ApiEnvelope<List<AvailableVoucherDto>>>

    /** Cần sale.create. Luôn 200; đọc valid/reason. Chỉ tính toán, không trừ lượt dùng. */
    @POST("vouchers/validate")
    suspend fun validate(@Body body: VoucherValidateRequestDto): Response<ApiEnvelope<VoucherValidateResponseDto>>
}
