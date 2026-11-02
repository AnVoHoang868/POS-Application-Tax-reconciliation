package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.DebtPayAccountDto
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.DebtPayRequestDto
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.DebtPaymentResultDto
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.DebtSummaryDto
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.SupplierDebtDetailDto
import com.pos.tax.reconciliation.data.remote.dto.supplierdebt.SupplierDebtDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Mọi endpoint cần quyền debt.pay (ADMIN, MANAGER). */
interface SupplierDebtApiService {
    /** Khoản quá hạn đứng đầu; mặc định không gồm khoản CANCELLED. */
    @GET("supplier-debts")
    suspend fun list(
        @Query("supplier_id") supplierId: String? = null,
        @Query("status") status: String? = null,
        @Query("overdue") overdue: Boolean? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<SupplierDebtDto>>>

    @GET("supplier-debts/summary")
    suspend fun summary(): Response<ApiEnvelope<DebtSummaryDto>>

    /** Tài khoản đang hoạt động, không kèm số dư. */
    @GET("supplier-debts/payment-accounts")
    suspend fun paymentAccounts(): Response<ApiEnvelope<List<DebtPayAccountDto>>>

    @GET("supplier-debts/{id}")
    suspend fun get(@Path("id") id: String): Response<ApiEnvelope<SupplierDebtDetailDto>>

    /**
     * 201 khi ghi mới, 200 khi gửi lại cùng id và cùng nội dung, 409 DUPLICATE_REQUEST khi khác nội dung.
     * Lỗi nghiệp vụ: 422 DEBT_PAYMENT_EXCEEDS_REMAIN / ACCOUNT_CLOSED / ACCOUNT_BALANCE_INSUFFICIENT,
     * 409 DEBT_ALREADY_PAID / STATE_CONFLICT.
     */
    @POST("supplier-debts/{id}/payments")
    suspend fun pay(
        @Path("id") id: String,
        @Body body: DebtPayRequestDto
    ): Response<ApiEnvelope<DebtPaymentResultDto>>
}
