package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.data.remote.dto.catalog.CatalogSyncDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

interface CatalogApiService {
    /** Đồng bộ tăng dần; bỏ `updated_since` để tải đầy đủ. Không trả giá nhập, giá vốn, tồn kho. */
    @GET("sync/catalog")
    suspend fun catalog(@Query("updated_since") updatedSince: String? = null): Response<ApiEnvelope<CatalogSyncDto>>
}
