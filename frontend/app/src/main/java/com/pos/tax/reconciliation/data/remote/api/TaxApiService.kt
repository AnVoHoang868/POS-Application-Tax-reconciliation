package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.tax.FinalizeRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.SubmittedRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxDeclarationDto
import com.pos.tax.reconciliation.data.remote.dto.tax.DeclarationPageDto
import com.pos.tax.reconciliation.data.remote.dto.tax.DeclarationRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxProfileDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxProfileUpdateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.TaxSummaryDto
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** M11 thuế hộ kinh doanh (backend `/api/v1/tax`). Lát F1: tổng quan, hồ sơ, danh sách và lập tờ khai. */
interface TaxApiService {

    @GET("tax/summary")
    suspend fun summary(@Query("year") year: Int): Response<ApiEnvelope<TaxSummaryDto>>

    @GET("tax/profiles/{year}")
    suspend fun profile(@Path("year") year: Int): Response<ApiEnvelope<TaxProfileDto>>

    @PUT("tax/profiles/{year}")
    suspend fun saveProfile(
        @Path("year") year: Int,
        @Body body: TaxProfileUpdateRequestDto
    ): Response<ApiEnvelope<TaxProfileDto>>

    @GET("tax/declarations")
    suspend fun declarations(
        @Query("tax_year") taxYear: Int?,
        @Query("period_type") periodType: String? = null,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<DeclarationPageDto>>

    @POST("tax/declarations/preview")
    suspend fun preview(@Body body: DeclarationRequestDto): Response<ApiEnvelope<TaxDeclarationDto>>

    /** 201 khi lập mới, 200 khi tính lại bản nháp đang có. */
    @POST("tax/declarations")
    suspend fun createDeclaration(@Body body: DeclarationRequestDto): Response<ApiEnvelope<TaxDeclarationDto>>

    @GET("tax/declarations/{id}")
    suspend fun declaration(@Path("id") id: String): Response<ApiEnvelope<TaxDeclarationDto>>

    @POST("tax/declarations/{id}/finalize")
    suspend fun finalizeDeclaration(
        @Path("id") id: String,
        @Body body: FinalizeRequestDto
    ): Response<ApiEnvelope<TaxDeclarationDto>>

    /** 201: bản nháp bổ sung mới (amendment_no + 1). */
    @POST("tax/declarations/{id}/amend")
    suspend fun amendDeclaration(@Path("id") id: String): Response<ApiEnvelope<TaxDeclarationDto>>

    @POST("tax/declarations/{id}/submitted")
    suspend fun markSubmitted(
        @Path("id") id: String,
        @Body body: SubmittedRequestDto
    ): Response<ApiEnvelope<TaxDeclarationDto>>

    /** Trả nhị phân .xlsx (200); lỗi vẫn là JSON bọc envelope. */
    @GET("tax/declarations/{id}/export")
    suspend fun exportDeclaration(
        @Path("id") id: String,
        @Query("format") format: String = "xlsx"
    ): Response<ResponseBody>
}
