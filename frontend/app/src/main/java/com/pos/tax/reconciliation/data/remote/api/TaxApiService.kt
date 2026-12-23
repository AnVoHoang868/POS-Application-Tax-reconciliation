package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.network.LongTimeout
import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.tax.AccountSelectionRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.BookDto
import com.pos.tax.reconciliation.data.remote.dto.tax.CredentialsRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.NoticePeriodsDto
import com.pos.tax.reconciliation.data.remote.dto.tax.EinvoiceDetailDto
import com.pos.tax.reconciliation.data.remote.dto.tax.OverpaidDto
import com.pos.tax.reconciliation.data.remote.dto.tax.ProviderAccountsDto
import com.pos.tax.reconciliation.data.remote.dto.tax.ReconciliationDto
import com.pos.tax.reconciliation.data.remote.dto.tax.UsageDto
import com.pos.tax.reconciliation.data.remote.dto.tax.EinvoicePageDto
import com.pos.tax.reconciliation.data.remote.dto.tax.FinalizeRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.MissingDto
import com.pos.tax.reconciliation.data.remote.dto.tax.RegistrationDto
import com.pos.tax.reconciliation.data.remote.dto.tax.AdjustInfoRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.ReplaceEinvoiceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.tax.RetryDto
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
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming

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

    /** Trả nhị phân (200): `format=docx` là tờ khai quý theo mẫu 01/CNKD, `xlsx` là bảng đối chiếu; lỗi vẫn là JSON bọc envelope. */
    @GET("tax/declarations/{id}/export")
    suspend fun exportDeclaration(
        @Path("id") id: String,
        @Query("format") format: String = "xlsx",
        /** Chỉ cho thông báo năm: `refund` ghi số nộp thừa vào [49], `offset` vào [50]. */
        @Query("overpaid_action") overpaidAction: String? = null,
        /** Chỉ cho thông báo năm của hộ mới ra kinh doanh: 1 là 6 tháng đầu năm, 2 là 6 tháng cuối năm. */
        @Query("half") half: Int? = null
    ): Response<ResponseBody>

    /** Các thông báo nửa năm hộ mới ra kinh doanh phải nộp; rỗng với hộ khác và với tờ khai không phải thông báo năm. */
    @GET("tax/declarations/{id}/notice-periods")
    suspend fun noticePeriods(@Path("id") id: String): Response<ApiEnvelope<NoticePeriodsDto>>

    /** Số nộp thừa của năm cho thông báo năm; các loại khác trả 0. */
    @GET("tax/declarations/{id}/overpaid")
    suspend fun declarationOverpaid(@Path("id") id: String): Response<ApiEnvelope<OverpaidDto>>
    /** Danh sách hóa đơn điện tử, keyset theo thời điểm tạo giảm dần; `status`, `kind` là mã máy chủ. */
    @GET("tax/einvoices")
    suspend fun einvoices(
        @Query("status") status: String? = null,
        @Query("kind") kind: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<EinvoicePageDto>>

    @GET("tax/einvoices/{id}")
    suspend fun einvoice(@Path("id") id: String): Response<ApiEnvelope<EinvoiceDetailDto>>

    /** Gửi lại; cần tax.manage và gói còn hiệu lực. */
    @POST("tax/einvoices/{id}/retry")
    suspend fun retryEinvoice(@Path("id") id: String): Response<ApiEnvelope<RetryDto>>

    /** Lập hóa đơn thay thế cho hóa đơn đã phát hành (id mới do máy khách sinh); cần tax.manage. 201 mới, 200 gửi lại cùng id. */
    @POST("tax/einvoices/{id}/replace")
    suspend fun replaceEinvoice(
        @Path("id") id: String,
        @Body body: ReplaceEinvoiceRequestDto
    ): Response<ApiEnvelope<EinvoiceDetailDto>>

    /** Điều chỉnh thông tin người mua (số tiền 0, hóa đơn gốc vẫn hiệu lực); id mới do máy khách sinh; cần tax.manage. 201 mới, 200 gửi lại cùng id. */
    @POST("tax/einvoices/{id}/adjust-info")
    suspend fun adjustInfoEinvoice(
        @Path("id") id: String,
        @Body body: AdjustInfoRequestDto
    ): Response<ApiEnvelope<EinvoiceDetailDto>>

    /** Hóa đơn bán chưa có hóa đơn điện tử đã phát hành trong khoảng ngày (yyyy-MM-dd), tối đa 366 ngày. */
    @GET("tax/einvoices/missing")
    suspend fun missingEinvoices(
        @Query("from") from: String? = null,
        @Query("to") to: String? = null
    ): Response<ApiEnvelope<MissingDto>>

    @GET("tax/einvoices/registration")
    suspend fun einvoiceRegistration(): Response<ApiEnvelope<RegistrationDto>>

    /** Đăng ký hóa đơn điện tử với nhà cung cấp (cần tax.manage). */
    @POST("tax/einvoices/registration")
    suspend fun registerEinvoice(): Response<ApiEnvelope<RegistrationDto>>

    /** SePay: nhập khóa; máy chủ kiểm với SePay trước khi lưu và không bao giờ trả lại khóa bí mật. */
    @PUT("tax/einvoices/registration/credentials")
    suspend fun saveEinvoiceCredentials(@Body body: CredentialsRequestDto): Response<ApiEnvelope<RegistrationDto>>

    @DELETE("tax/einvoices/registration/credentials")
    suspend fun deleteEinvoiceCredentials(): Response<ApiEnvelope<RegistrationDto>>

    /** SePay: chọn tài khoản, mẫu và ký hiệu khi `setup_status = NEEDS_SELECTION`. */
    @POST("tax/einvoices/registration")
    suspend fun selectEinvoiceAccount(@Body body: AccountSelectionRequestDto): Response<ApiEnvelope<RegistrationDto>>

    @GET("tax/einvoices/registration/provider-accounts")
    suspend fun einvoiceProviderAccounts(): Response<ApiEnvelope<ProviderAccountsDto>>

    @GET("tax/einvoices/usage")
    suspend fun einvoiceUsage(): Response<ApiEnvelope<UsageDto>>

    @GET("tax/einvoices/reconciliation")
    suspend fun einvoiceReconciliation(
        @Query("tax_year") taxYear: Int,
        @Query("quarter") quarter: Int
    ): Response<ApiEnvelope<ReconciliationDto>>

    /** Tải PDF hoặc XML qua máy chủ (kind = pdf | xml), cùng token như mọi API; không mở link SePay trực tiếp. */
    @LongTimeout
    @Streaming
    @GET("tax/einvoices/{id}/files/{kind}")
    suspend fun einvoiceFile(@Path("id") id: String, @Path("kind") kind: String): Response<ResponseBody>

    /** Book as JSON (S1A, S2A). `from`/`to` are yyyy-MM-dd; `limit` caps the rows (server default 1000). */
    @GET("tax/books/{code}")
    suspend fun book(
        @Path("code") code: String,
        @Query("from") from: String?,
        @Query("to") to: String?,
        @Query("limit") limit: Int? = null
    ): Response<ApiEnvelope<BookDto>>

    /** Same book as an .xlsx (200); errors are still JSON envelopes. Building the file can be slow, so a long read timeout. */
    @LongTimeout
    @Streaming
    @GET("tax/books/{code}")
    suspend fun bookXlsx(
        @Path("code") code: String,
        @Query("from") from: String?,
        @Query("to") to: String?,
        @Query("format") format: String = "xlsx"
    ): Response<ResponseBody>
}
