package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.network.LongTimeout
import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.BankTransactionPageDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ColumnMappingDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportMappingRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ImportSummaryDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconDashboardDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ReconDetailDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.ResolveRequestDto
import com.pos.tax.reconciliation.data.remote.dto.reconciliation.UnverifiedPageDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** M10 bank reconciliation (backend `/api/v1/reconciliation`). All calls need `reconciliation.manage`. */
interface ReconciliationApiService {

    @GET("reconciliation/dashboard")
    suspend fun dashboard(): Response<ApiEnvelope<ReconDashboardDto>>

    @GET("reconciliation")
    suspend fun list(
        @Query("processing_status") processingStatus: String? = null,
        @Query("result") result: String? = null,
        @Query("account_id") accountId: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<BankTransactionPageDto>>

    @GET("reconciliation/unverified-payments")
    suspend fun unverified(
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<UnverifiedPageDto>>

    @GET("reconciliation/{id}")
    suspend fun detail(@Path("id") id: String): Response<ApiEnvelope<ReconDetailDto>>

    @POST("reconciliation/{id}/resolve")
    suspend fun resolve(@Path("id") id: String, @Body body: ResolveRequestDto): Response<ApiEnvelope<ReconDetailDto>>

    /** Parsing a 5 MB statement and matching it can be slow, so the read timeout is longer than the default. */
    @LongTimeout(readSeconds = 90)
    @Multipart
    @POST("reconciliation/imports")
    suspend fun importStatement(
        @Part file: MultipartBody.Part,
        @Part("import_batch_id") importBatchId: RequestBody,
        @Part("account_id") accountId: RequestBody,
        @Part("mapping") mapping: RequestBody,
        @Part("dry_run") dryRun: RequestBody
    ): Response<ApiEnvelope<ImportSummaryDto>>

    /** `data` is null when the account has no saved mapping. */
    @GET("reconciliation/import-mapping")
    suspend fun getMapping(@Query("account_id") accountId: String): Response<ApiEnvelope<ColumnMappingDto>>

    @PUT("reconciliation/import-mapping")
    suspend fun saveMapping(@Body body: ImportMappingRequestDto): Response<ApiEnvelope<ColumnMappingDto>>
}
