package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.network.LongReadTimeout
import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.DashboardDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportPreviewDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ManualTxnResponseDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconDetailDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconItemDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ResolveRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SaveMappingRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.SavedMappingDto
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag

/** M10: đối soát ngân hàng bằng nhập sao kê. Đường dẫn tương đối với `/api/v1/`. Tên tệp không đi vào URL. */
interface ReconciliationApiService {

    /**
     * Thân multipart dựng sẵn (file, account_id, import_batch_id, dry_run) và bọc [OneShotRequestBody] để bộ ghi log
     * HTTP của bản debug bỏ qua thân (không ghi tên tệp hay nội dung sao kê vào log). [timeout] đánh dấu lời gọi này
     * dùng thời gian chờ đọc 60 giây (chỉ riêng tải và ghi sao kê, không đổi thời gian chờ chung của ứng dụng).
     */
    @POST("reconciliation/imports")
    suspend fun importStatement(
        @Body body: RequestBody,
        @Tag timeout: LongReadTimeout
    ): Response<ApiEnvelope<ImportPreviewDto>>

    /** Cấu hình cột đã lưu của tài khoản; `data = null` khi chưa lưu (m10-spec 7.6.6). */
    @GET("reconciliation/import-mapping")
    suspend fun importMapping(@Query("account_id") accountId: String): Response<ApiEnvelope<SavedMappingDto>>

    /** Lưu cấu hình cột cho tài khoản (chỉ ADMIN, cần thuê bao còn hiệu lực). */
    @PUT("reconciliation/import-mapping")
    suspend fun saveImportMapping(@Body body: SaveMappingRequestDto): Response<ApiEnvelope<SavedMappingDto>>

    @GET("reconciliation/dashboard")
    suspend fun dashboard(
        @Query("from") from: String? = null,
        @Query("to") to: String? = null
    ): Response<ApiEnvelope<DashboardDto>>

    /** [result] và [processingStatus]: nhiều giá trị phân cách bằng dấu phẩy (m10-spec 7.0). */
    @GET("reconciliation")
    suspend fun list(
        @Query("result") result: String? = null,
        @Query("processing_status") processingStatus: String? = null,
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<ReconItemDto>>>

    @GET("reconciliation/{id}")
    suspend fun detail(@Path("id") id: String): Response<ApiEnvelope<ReconDetailDto>>

    @POST("reconciliation/{id}/resolve")
    suspend fun resolve(
        @Path("id") id: String,
        @Body body: ResolveRequestDto
    ): Response<ApiEnvelope<ReconDetailDto>>

    /** Khoản xác nhận thủ công quá hạn chưa thấy tiền về (chỉ đọc, phân trang cursor; m10-spec 7.6.8). */
    @GET("reconciliation/unverified-payments")
    suspend fun unverifiedPayments(
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<UnverifiedPageDto>>

    /** Nhập tay một giao dịch ngân hàng: 201 khi tạo mới, 200 kèm `replayed = true` khi gửi lại (m10-spec 7.6.2). */
    @POST("bank-transactions")
    suspend fun createBankTransaction(@Body body: ManualTxnRequestDto): Response<ApiEnvelope<ManualTxnResponseDto>>
}
