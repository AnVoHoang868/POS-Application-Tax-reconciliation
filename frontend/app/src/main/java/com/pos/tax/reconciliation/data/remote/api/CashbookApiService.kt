package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.cashbook.AccountOptionDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CashbookReportDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CreateExpenseCategoryRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.CreateExpenseRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseCategoryDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.ExpenseListDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.UpdateExpenseCategoryRequestDto
import com.pos.tax.reconciliation.data.remote.dto.cashbook.VoidExpenseRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** M9 thu chi và sổ quỹ (ADR-M9-0001 mục 6.3). Mọi đường dẫn tương đối với `/api/v1/`. */
interface CashbookApiService {

    @GET("expense-categories")
    suspend fun categories(
        @Query("type") type: String? = null,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 200,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<ExpenseCategoryDto>>>

    @POST("expense-categories")
    suspend fun createCategory(@Body body: CreateExpenseCategoryRequestDto): Response<ApiEnvelope<ExpenseCategoryDto>>

    @PATCH("expense-categories/{id}")
    suspend fun updateCategory(
        @Path("id") id: String,
        @Body body: UpdateExpenseCategoryRequestDto
    ): Response<ApiEnvelope<ExpenseCategoryDto>>

    /** Không số dư với mọi vai trò (D-09). */
    @GET("cashbook/account-options")
    suspend fun accountOptions(
        @Query("include_inactive") includeInactive: Boolean = false
    ): Response<ApiEnvelope<List<AccountOptionDto>>>

    /** 201 khi lập mới, 200 khi gửi lại cùng `id` và cùng nội dung, 409 DUPLICATE_REQUEST khi khác nội dung. */
    @POST("expenses")
    suspend fun createExpense(@Body body: CreateExpenseRequestDto): Response<ApiEnvelope<ExpenseDto>>

    @GET("expenses")
    suspend fun expenses(
        @Query("from") from: String? = null,
        @Query("to") to: String? = null,
        @Query("category_id") categoryId: String? = null,
        @Query("account_id") accountId: String? = null,
        @Query("type") type: String? = null,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<ExpenseListDto>>

    @GET("expenses/{id}")
    suspend fun expense(@Path("id") id: String): Response<ApiEnvelope<ExpenseDto>>

    @POST("expenses/{id}/void")
    suspend fun voidExpense(
        @Path("id") id: String,
        @Body body: VoidExpenseRequestDto
    ): Response<ApiEnvelope<ExpenseDto>>

    /** Chỉ người có can_view_balances (ADMIN, MANAGER); STAFF nhận 403 PERMISSION_DENIED. */
    @GET("cashbook/report")
    suspend fun report(
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("account_id") accountId: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<CashbookReportDto>>
}
