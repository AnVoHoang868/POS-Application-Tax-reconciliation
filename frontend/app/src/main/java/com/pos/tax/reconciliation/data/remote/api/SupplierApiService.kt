package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.supplier.SupplierCreateDto
import com.pos.tax.reconciliation.data.remote.dto.supplier.SupplierDetailDto
import com.pos.tax.reconciliation.data.remote.dto.supplier.SupplierDto
import com.pos.tax.reconciliation.data.remote.dto.supplier.SupplierUpdateDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface SupplierApiService {
    /** Cần import.create hoặc debt.pay. */
    @GET("suppliers")
    suspend fun list(
        @Query("q") query: String? = null,
        @Query("status") status: String? = null,
        @Query("has_debt") hasDebt: Boolean? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<SupplierDto>>>

    /** Cần import.create. 201 khi tạo mới. */
    @POST("suppliers")
    suspend fun create(@Body body: SupplierCreateDto): Response<ApiEnvelope<SupplierDto>>

    @GET("suppliers/{id}")
    suspend fun get(@Path("id") id: String): Response<ApiEnvelope<SupplierDetailDto>>

    /** Cần import.create. */
    @PATCH("suppliers/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Body body: SupplierUpdateDto
    ): Response<ApiEnvelope<SupplierDto>>

    /** Cần import.create. 204 không có thân; 422 SUPPLIER_HAS_DEBT / SUPPLIER_HAS_RECEIPTS khi bị chặn. */
    @DELETE("suppliers/{id}")
    suspend fun delete(@Path("id") id: String): Response<Unit>
}
