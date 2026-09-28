package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.data.remote.dto.auth.*
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApiService {

    @POST("auth/login")
    suspend fun login(
        @Body request: LoginRequestDto
    ): Response<TokenResponseDto>

    @POST("auth/register")
    suspend fun publicRegister(
        @Body request: PublicRegisterRequestDto
    ): Response<TokenResponseDto>

    @POST("auth/register-staff")
    suspend fun registerStaff(
        @Body request: RegisterStaffRequestDto
    ): Response<UserProfileDto>

    @POST("auth/invite-staff")
    suspend fun inviteStaff(
        @Body request: InviteStaffRequestDto
    ): Response<InviteStaffResponseDto>

    @POST("auth/activate")
    suspend fun activateAccount(
        @Body request: ActivateAccountRequestDto
    ): Response<TokenResponseDto>

    @GET("auth/me")
    suspend fun getCurrentUserProfile(): Response<UserProfileDto>
}
