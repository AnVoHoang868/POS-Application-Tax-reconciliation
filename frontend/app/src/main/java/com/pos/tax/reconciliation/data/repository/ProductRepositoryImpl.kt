package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.BuildConfig
import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.network.safeApiCallNoContent
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.result.map
import com.pos.tax.reconciliation.data.remote.api.ProductApiService
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryCreateDto
import com.pos.tax.reconciliation.data.remote.dto.product.CategoryUpdateDto
import com.pos.tax.reconciliation.data.remote.dto.product.ComboComponentInDto
import com.pos.tax.reconciliation.data.remote.dto.product.ComboUpdateDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductCreateDto
import com.pos.tax.reconciliation.data.remote.dto.product.ProductPatchBody
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.model.product.ComboComponentInput
import com.pos.tax.reconciliation.domain.model.product.InventoryBatch
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductImage
import com.pos.tax.reconciliation.domain.model.product.ProductPage
import com.pos.tax.reconciliation.domain.model.product.StockMovementPage
import com.pos.tax.reconciliation.domain.repository.ProductRepository
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

@Singleton
class ProductRepositoryImpl @Inject constructor(
    private val api: ProductApiService
) : ProductRepository {

    /** Máy chủ trả đường dẫn tương đối (/media/...): ghép với địa chỉ gốc rút từ BASE_URL (bỏ /api/v1/). */
    private val origin: String = BuildConfig.BASE_URL.substringBefore("/api/").trimEnd('/')

    private val resolveUrl: (String) -> String = { url ->
        if (url.startsWith("http://") || url.startsWith("https://")) url
        else origin + "/" + url.trimStart('/')
    }

    // ---- Danh mục
    override suspend fun getCategories(): AppResult<List<Category>> =
        safeApiCall { api.listCategories() }.map { dto -> dto.items.map { it.toDomain() } }

    override suspend fun createCategory(name: String, description: String?): AppResult<Category> =
        safeApiCall { api.createCategory(CategoryCreateDto(name, description)) }.map { it.toDomain() }

    override suspend fun updateCategory(
        id: String,
        name: String?,
        description: String?,
        active: Boolean?
    ): AppResult<Category> {
        val status = active?.let { if (it) "ACTIVE" else "INACTIVE" }
        return safeApiCall { api.updateCategory(id, CategoryUpdateDto(name, description, status)) }
            .map { it.toDomain() }
    }

    override suspend fun deleteCategory(id: String): AppResult<Unit> =
        safeApiCallNoContent { api.deleteCategory(id) }

    // ---- Sản phẩm
    override suspend fun getProducts(filter: ProductFilter, cursor: String?): AppResult<ProductPage> =
        safeApiCall {
            api.listProducts(
                query = filter.query.trim().ifEmpty { null },
                categoryId = filter.categoryId,
                productType = filter.productType?.value,
                businessStatus = if (filter.includeStopSelling) null else BusinessStatus.ON_SALE.value,
                lowStock = if (filter.lowStock) true else null,
                nearExpiry = if (filter.nearExpiry) true else null,
                cursor = cursor
            )
        }.map { page ->
            ProductPage(page.items.map { it.toDomain(resolveUrl) }, page.nextCursor, page.total)
        }

    override suspend fun getProduct(id: String): AppResult<Product> =
        safeApiCall { api.getProduct(id) }.map { it.toDomain(resolveUrl) }

    override suspend fun getProductByBarcode(barcode: String): AppResult<Product> =
        safeApiCall { api.getByBarcode(barcode) }.map { it.toDomain(resolveUrl) }

    override suspend fun createProduct(form: ProductForm): AppResult<Product> {
        val dto = ProductCreateDto(
            id = form.id,
            sku = form.sku,
            barcode = form.barcode,
            name = form.name,
            unit = form.unit,
            productType = form.productType.value,
            sellingPrice = form.sellingPrice,
            purchasePrice = form.purchasePrice,
            minStockAlert = form.minStockAlert,
            taxCategoryCode = form.taxCategoryCode,
            trackWarranty = form.trackWarranty,
            warrantyDays = form.warrantyDays,
            trackExpiry = form.trackExpiry,
            categoryId = form.categoryId,
            businessStatus = form.businessStatus.value
        )
        return safeApiCall { api.createProduct(dto) }.map { it.toDomain(resolveUrl) }
    }

    override suspend fun updateProduct(id: String, form: ProductForm): AppResult<Product> =
        safeApiCall { api.updateProduct(id, ProductPatchBody.fromForm(form)) }.map { it.toDomain(resolveUrl) }

    override suspend fun deleteProduct(id: String): AppResult<Unit> =
        safeApiCallNoContent { api.deleteProduct(id) }

    override suspend fun setCombo(id: String, components: List<ComboComponentInput>): AppResult<Product> {
        val body = ComboUpdateDto(components.map { ComboComponentInDto(it.productId, it.quantity) })
        return safeApiCall { api.setCombo(id, body) }.map { it.toDomain(resolveUrl) }
    }

    // ---- Ảnh
    override suspend fun uploadImage(productId: String, file: File): AppResult<ProductImage> {
        val part = MultipartBody.Part.createFormData(
            name = "file",
            filename = file.name,
            body = file.asRequestBody("image/jpeg".toMediaType())
        )
        return safeApiCall { api.uploadImage(productId, part) }.map { it.toDomain(resolveUrl) }
    }

    override suspend fun deleteImage(productId: String, imageId: String): AppResult<Unit> =
        safeApiCallNoContent { api.deleteImage(productId, imageId) }

    // ---- Kho
    override suspend fun getBatches(productId: String): AppResult<List<InventoryBatch>> =
        safeApiCall { api.listBatches(productId) }.map { list -> list.map { it.toDomain() } }

    override suspend fun getStockMovements(productId: String, cursor: String?): AppResult<StockMovementPage> =
        safeApiCall { api.listStockMovements(productId, cursor = cursor) }.map { page ->
            StockMovementPage(page.items.map { it.toDomain() }, page.nextCursor)
        }
}
