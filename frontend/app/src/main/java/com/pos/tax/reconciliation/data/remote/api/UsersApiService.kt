package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.auth.UserProfileDto
import com.pos.tax.reconciliation.data.remote.dto.staff.CreateUserRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.LockRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.PermissionCatalogDto
import com.pos.tax.reconciliation.data.remote.dto.staff.ResetPasswordRequestDto
import com.pos.tax.reconciliation.data.remote.dto.staff.UpdateUserRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface UsersApiService {

    @GET("users")
    suspend fun listUsers(
        @Query("role") role: String? = null,
        @Query("status") status: String? = null,
        @Query("q") query: String? = null,
        @Query("limit") limit: Int = 200,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<UserProfileDto>>>

    @GET("users/permission-catalog")
    suspend fun getPermissionCatalog(): Response<ApiEnvelope<PermissionCatalogDto>>

    @POST("users")
    suspend fun createUser(@Body request: CreateUserRequestDto): Response<ApiEnvelope<UserProfileDto>>

    @PATCH("users/{id}")
    suspend fun updateUser(
        @Path("id") id: String,
        @Body request: UpdateUserRequestDto
    ): Response<ApiEnvelope<UserProfileDto>>

    @POST("users/{id}/lock")
    suspend fun lockUser(
        @Path("id") id: String,
        @Body request: LockRequestDto
    ): Response<ApiEnvelope<UserProfileDto>>

    @POST("users/{id}/unlock")
    suspend fun unlockUser(
        @Path("id") id: String,
        @Body request: LockRequestDto
    ): Response<ApiEnvelope<UserProfileDto>>

    @POST("users/{id}/reset-password")
    suspend fun resetPassword(
        @Path("id") id: String,
        @Body request: ResetPasswordRequestDto
    ): Response<ApiEnvelope<UserProfileDto>>

    @DELETE("users/{id}")
    suspend fun deleteUser(@Path("id") id: String): Response<ApiEnvelope<Any>>
}
