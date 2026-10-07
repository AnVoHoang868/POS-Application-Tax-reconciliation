package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.auth.ChangePasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.LoginRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.MeResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.RegisterStoreRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.TokenResponseDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApiService {

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequestDto): Response<ApiEnvelope<TokenResponseDto>>

    @POST("auth/register-store")
    suspend fun registerStore(@Body request: RegisterStoreRequestDto): Response<ApiEnvelope<TokenResponseDto>>

    @POST("auth/change-password")
    suspend fun changePassword(@Body request: ChangePasswordRequestDto): Response<ApiEnvelope<TokenResponseDto>>

    @GET("auth/me")
    suspend fun getCurrentUserProfile(): Response<ApiEnvelope<MeResponseDto>>
}
