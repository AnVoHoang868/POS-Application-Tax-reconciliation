package com.pos.tax.reconciliation.data.remote.api

import com.pos.tax.reconciliation.core.result.ApiEnvelope
import com.pos.tax.reconciliation.core.result.Page
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryCreateDto
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryDto
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryListDto
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryUpdateDto
import com.pos.tax.reconciliation.data.remote.dto.product.ComboUpdateDto
import com.pos.tax.reconciliation.data.remote.dto.product.InventoryBatchDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductCreateDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductImageUploadedDto
import com.pos.tax.reconciliation.data.remote.dto.product.StockMovementDto
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface ProductApiService {

    // ---- Danh mục
    @GET("categories")
    suspend fun listCategories(): Response<ApiEnvelope<CategoryListDto>>

    @POST("categories")
    suspend fun createCategory(@Body body: CategoryCreateDto): Response<ApiEnvelope<CategoryDto>>

    @PATCH("categories/{id}")
    suspend fun updateCategory(
        @Path("id") id: String,
        @Body body: CategoryUpdateDto
    ): Response<ApiEnvelope<CategoryDto>>

    /** 204 không có thân: dùng Response<Unit>. */
    @DELETE("categories/{id}")
    suspend fun deleteCategory(@Path("id") id: String): Response<Unit>

    // ---- Sản phẩm
    @GET("products")
    suspend fun listProducts(
        @Query("q") query: String? = null,
        @Query("category_id") categoryId: String? = null,
        @Query("product_type") productType: String? = null,
        @Query("business_status") businessStatus: String? = null,
        @Query("low_stock") lowStock: Boolean? = null,
        @Query("near_expiry") nearExpiry: Boolean? = null,
        @Query("limit") limit: Int = 30,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<ProductDto>>>

    @GET("products/{id}")
    suspend fun getProduct(@Path("id") id: String): Response<ApiEnvelope<ProductDto>>

    @GET("products/by-barcode/{barcode}")
    suspend fun getByBarcode(@Path("barcode") barcode: String): Response<ApiEnvelope<ProductDto>>

    @POST("products")
    suspend fun createProduct(@Body body: ProductCreateDto): Response<ApiEnvelope<ProductDto>>

    /** Thân JSON dựng tay để gửi được `null` tường minh (xóa mã vạch, bỏ danh mục). */
    @PATCH("products/{id}")
    suspend fun updateProduct(
        @Path("id") id: String,
        @Body body: RequestBody
    ): Response<ApiEnvelope<ProductDto>>

    @DELETE("products/{id}")
    suspend fun deleteProduct(@Path("id") id: String): Response<Unit>

    @PUT("products/{id}/combo")
    suspend fun setCombo(
        @Path("id") id: String,
        @Body body: ComboUpdateDto
    ): Response<ApiEnvelope<ProductDto>>

    // ---- Ảnh
    @Multipart
    @POST("products/{id}/images")
    suspend fun uploadImage(
        @Path("id") id: String,
        @Part file: MultipartBody.Part
    ): Response<ApiEnvelope<ProductImageUploadedDto>>

    @DELETE("products/{id}/images/{imageId}")
    suspend fun deleteImage(
        @Path("id") id: String,
        @Path("imageId") imageId: String
    ): Response<Unit>

    // ---- Kho
    @GET("products/{id}/batches")
    suspend fun listBatches(
        @Path("id") id: String,
        @Query("only_available") onlyAvailable: Boolean = true
    ): Response<ApiEnvelope<List<InventoryBatchDto>>>

    @GET("products/{id}/stock-movements")
    suspend fun listStockMovements(
        @Path("id") id: String,
        @Query("limit") limit: Int = 50,
        @Query("cursor") cursor: String? = null
    ): Response<ApiEnvelope<Page<StockMovementDto>>>
}
