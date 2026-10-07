package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.account.AccountAdjustBalanceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountCreateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountSummaryResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransactionDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransferRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountTransferResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountUpdateRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Tài khoản & sổ quỹ (M1). Id là UUID dạng chuỗi. */
interface AccountApiService {

    @GET("accounts")
    suspend fun listAccounts(
        @Query("account_type") accountType: String? = null,
        @Query("status") status: String? = null
    ): Response<ApiEnvelope<List<AccountResponseDto>>>

    @POST("accounts")
    suspend fun createAccount(@Body request: AccountCreateRequestDto): Response<ApiEnvelope<AccountResponseDto>>

    @GET("accounts/summary")
    suspend fun getAccountsSummary(): Response<ApiEnvelope<AccountSummaryResponseDto>>

    @GET("accounts/{account_id}")
    suspend fun getAccount(@Path("account_id") accountId: String): Response<ApiEnvelope<AccountResponseDto>>

    @PATCH("accounts/{account_id}")
    suspend fun patchAccount(
        @Path("account_id") accountId: String,
        @Body request: AccountUpdateRequestDto
    ): Response<ApiEnvelope<AccountResponseDto>>

    @POST("accounts/{account_id}/close")
    suspend fun closeAccount(@Path("account_id") accountId: String): Response<ApiEnvelope<AccountResponseDto>>

    @POST("accounts/{account_id}/adjust")
    suspend fun adjustAccountBalance(
        @Path("account_id") accountId: String,
        @Body request: AccountAdjustBalanceRequestDto
    ): Response<ApiEnvelope<AccountTransactionDto>>

    @POST("accounts/transfer")
    suspend fun transfer(@Body request: AccountTransferRequestDto): Response<ApiEnvelope<AccountTransferResponseDto>>

    @GET("accounts/{account_id}/transactions")
    suspend fun listTransactions(
        @Path("account_id") accountId: String,
        @Query("txn_type") txnType: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<AccountTransactionDto>>>
}
