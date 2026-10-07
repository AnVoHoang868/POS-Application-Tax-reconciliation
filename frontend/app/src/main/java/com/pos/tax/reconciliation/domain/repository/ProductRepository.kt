package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.Category
import com.pos.tax.reconciliation.domain.model.product.ComboComponentInput
import com.pos.tax.reconciliation.domain.model.product.InventoryBatch
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.domain.model.product.ProductFilter
import com.pos.tax.reconciliation.domain.model.product.ProductForm
import com.pos.tax.reconciliation.domain.model.product.ProductImage
import com.pos.tax.reconciliation.domain.model.product.ProductPage
import com.pos.tax.reconciliation.domain.model.product.StockMovementPage
import java.io.File

interface ProductRepository {
    // Danh mục
    suspend fun getCategories(): AppResult<List<Category>>
    suspend fun createCategory(name: String, description: String?): AppResult<Category>
    suspend fun updateCategory(id: String, name: String?, description: String?, active: Boolean?): AppResult<Category>
    suspend fun deleteCategory(id: String): AppResult<Unit>

    // Sản phẩm
    suspend fun getProducts(filter: ProductFilter, cursor: String?): AppResult<ProductPage>
    suspend fun getProduct(id: String): AppResult<Product>
    suspend fun getProductByBarcode(barcode: String): AppResult<Product>
    suspend fun createProduct(form: ProductForm): AppResult<Product>
    suspend fun updateProduct(id: String, form: ProductForm): AppResult<Product>
    suspend fun deleteProduct(id: String): AppResult<Unit>
    suspend fun setCombo(id: String, components: List<ComboComponentInput>): AppResult<Product>

    // Ảnh
    suspend fun uploadImage(productId: String, file: File): AppResult<ProductImage>
    suspend fun deleteImage(productId: String, imageId: String): AppResult<Unit>

    // Kho
    suspend fun getBatches(productId: String): AppResult<List<InventoryBatch>>
    suspend fun getStockMovements(productId: String, cursor: String?): AppResult<StockMovementPage>
}
