package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerCreateDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerDetailDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerInvoiceDto
import com.pos.tax.reconciliation.data.remote.dto.customer.CustomerUpdateDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface CustomerApiService {
    @GET("customers")
    suspend fun list(
        @Query("q") query: String? = null,
        @Query("status") status: String? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<CustomerDto>>>

    /** Cần sale.create. 201 khi tạo mới, 200 khi gửi lại cùng id. */
    @POST("customers")
    suspend fun create(@Body body: CustomerCreateDto): Response<ApiEnvelope<CustomerDto>>

    @GET("customers/{id}")
    suspend fun get(@Path("id") id: String): Response<ApiEnvelope<CustomerDetailDto>>

    /** Cần sale.create. */
    @PATCH("customers/{id}")
    suspend fun update(
        @Path("id") id: String,
        @Body body: CustomerUpdateDto
    ): Response<ApiEnvelope<CustomerDto>>

    /** Cần customer.manage. 204 không có thân. */
    @DELETE("customers/{id}")
    suspend fun delete(@Path("id") id: String): Response<Unit>

    @GET("customers/{id}/invoices")
    suspend fun invoices(
        @Path("id") id: String,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<CustomerInvoiceDto>>>
}
