package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.auth.ChangePasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.ForgotPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.MessageResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.ResetPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.LoginRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.MeResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.RegisterStoreRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.TokenResponseDto
import com.pos.tax.reconciliation.data.remote.dto.auth.UpdateProfileRequestDto
import com.pos.tax.reconciliation.data.remote.dto.auth.UserProfileDto
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part

interface AuthApiService {

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequestDto): Response<ApiEnvelope<TokenResponseDto>>

    @POST("auth/register-store")
    suspend fun registerStore(@Body request: RegisterStoreRequestDto): Response<ApiEnvelope<TokenResponseDto>>

    @POST("auth/change-password")
    suspend fun changePassword(@Body request: ChangePasswordRequestDto): Response<ApiEnvelope<TokenResponseDto>>

    /** Gửi mã 6 số về email chủ cửa hàng; luôn trả 200 dù email có tồn tại hay không. */
    @POST("auth/forgot-password")
    suspend fun forgotPassword(@Body request: ForgotPasswordRequestDto): Response<ApiEnvelope<MessageResponseDto>>

    /** Đặt mật khẩu mới bằng mã trong email; không trả token, người dùng đăng nhập lại. */
    @POST("auth/reset-password")
    suspend fun resetPassword(@Body request: ResetPasswordRequestDto): Response<ApiEnvelope<MessageResponseDto>>

    @GET("auth/me")
    suspend fun getCurrentUserProfile(): Response<ApiEnvelope<MeResponseDto>>

    /** Tự sửa hồ sơ (họ tên, số điện thoại, email). */
    @PATCH("auth/me")
    suspend fun updateProfile(@Body request: UpdateProfileRequestDto): Response<ApiEnvelope<UserProfileDto>>

    /** Tải ảnh đại diện của chính mình (multipart, trường `file`). */
    @Multipart
    @POST("auth/me/avatar")
    suspend fun uploadAvatar(@Part file: MultipartBody.Part): Response<ApiEnvelope<UserProfileDto>>
}
