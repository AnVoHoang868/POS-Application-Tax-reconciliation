package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.warranty.WarrantyItemDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/** M6: ba endpoint GET dưới `/warranty`, cần `sale.create`. Không có ghi. */
interface WarrantyApiService {
    @GET("warranty/search")
    suspend fun search(
        @Query("q") query: String,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<WarrantyItemDto>>>

    @GET("warranty")
    suspend fun list(
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<WarrantyItemDto>>>

    @GET("warranty/{id}")
    suspend fun get(@Path("id") invoiceDetailId: String): Response<ApiEnvelope<WarrantyItemDto>>
}
