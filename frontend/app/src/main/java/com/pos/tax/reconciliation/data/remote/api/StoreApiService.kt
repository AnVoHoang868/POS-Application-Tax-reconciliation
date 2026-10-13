package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.store.StoreDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreSettingsDto
import com.pos.tax.reconciliation.data.remote.dto.store.StoreUpdateRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH

interface StoreApiService {
    @GET("store")
    suspend fun getStore(): Response<ApiEnvelope<StoreDto>>

    /** Cần cờ user.manage. */
    @PATCH("store")
    suspend fun updateStore(@Body request: StoreUpdateRequestDto): Response<ApiEnvelope<StoreDto>>

    /** Mọi người dùng đăng nhập đều đọc được. */
    @GET("store/settings")
    suspend fun getSettings(): Response<ApiEnvelope<StoreSettingsDto>>
}
