package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.data.remote.dto.account.AccountAdjustBalanceRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountCreateRequestDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountDeleteResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountSummaryResponseDto
import com.pos.tax.reconciliation.data.remote.dto.account.AccountUpdateRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit API Service for Accounts & Cashbook endpoints.
 */
interface AccountApiService {

    @GET("accounts/")
    suspend fun listAccounts(
        @Query("account_type") accountType: String? = null,
        @Query("status") status: String? = null
    ): Response<List<AccountResponseDto>>

    @POST("accounts/")
    suspend fun createAccount(
        @Body request: AccountCreateRequestDto
    ): Response<AccountResponseDto>

    @GET("accounts/summary")
    suspend fun getAccountsSummary(): Response<AccountSummaryResponseDto>

    @GET("accounts/{account_id}")
    suspend fun getAccount(
        @Path("account_id") accountId: Long
    ): Response<AccountResponseDto>

    @PATCH("accounts/{account_id}")
    suspend fun patchAccount(
        @Path("account_id") accountId: Long,
        @Body request: AccountUpdateRequestDto
    ): Response<AccountResponseDto>

    @PUT("accounts/{account_id}")
    suspend fun putAccount(
        @Path("account_id") accountId: Long,
        @Body request: AccountUpdateRequestDto
    ): Response<AccountResponseDto>

    @DELETE("accounts/{account_id}")
    suspend fun closeAccount(
        @Path("account_id") accountId: Long
    ): Response<AccountDeleteResponseDto>

    @POST("accounts/{account_id}/adjust")
    suspend fun adjustAccountBalance(
        @Path("account_id") accountId: Long,
        @Body request: AccountAdjustBalanceRequestDto
    ): Response<AccountResponseDto>
}
