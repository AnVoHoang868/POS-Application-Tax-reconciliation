package com.pos.tax.reconciliation.data.repository

import com.pos.tax.reconciliation.core.network.resolveMediaUrl
import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.util.toSearchKey
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.local.room.ProductCacheDao
import com.pos.tax.reconciliation.data.local.room.ProductCacheEntity
import com.pos.tax.reconciliation.data.remote.api.ProductApiService
import com.pos.tax.reconciliation.data.remote.dto.product.ProductDto
import com.pos.tax.reconciliation.data.sync.CatalogSyncManager
import com.pos.tax.reconciliation.domain.model.product.BusinessStatus
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.domain.repository.CatalogRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatalogRepositoryImpl @Inject constructor(
    private val dao: ProductCacheDao,
    private val productApi: ProductApiService,
    private val syncManager: CatalogSyncManager,
    private val tokenManager: TokenManager
) : CatalogRepository {

    override fun search(query: String, limit: Int): Flow<List<CatalogProduct>> = flow {
        val storeId = tokenManager.getStoreId()
        if (storeId == null) {
            emit(emptyList())
            return@flow
        }
        val key = query.toSearchKey()
        val source = if (key.isEmpty()) {
            dao.listAll(storeId, limit)
        } else {
            dao.search(storeId, "%${escapeLike(key)}%", query.trim(), limit)
        }
        emitAll(source.map { rows -> rows.map { it.toDomain() } })
    }

    override suspend fun findByBarcode(barcode: String): AppResult<CatalogProduct> {
        val code = barcode.trim()
        val storeId = tokenManager.getStoreId()
        if (storeId != null) {
            dao.findByBarcode(storeId, code)?.takeIf { it.businessStatus == BusinessStatus.ON_SALE.value }
                ?.let { return AppResult.Success(it.toDomain()) }
        }
        return when (val remote = safeApiCall { productApi.getByBarcode(code) }) {
            is AppResult.Success -> cacheRemote(storeId, remote.data)
            is AppResult.Failure -> remote
            is AppResult.Loading -> remote
        }
    }

    override suspend fun searchRemote(query: String): AppResult<Int> {
        val storeId = tokenManager.getStoreId() ?: return AppResult.Success(0)
        val text = query.trim()
        if (text.isEmpty()) return AppResult.Success(0)
        return when (
            val remote = safeApiCall {
                productApi.listProducts(query = text, businessStatus = BusinessStatus.ON_SALE.value, limit = REMOTE_LIMIT)
            }
        ) {
            is AppResult.Success -> {
                val rows = remote.data.items
                    .filter { BusinessStatus.fromValue(it.businessStatus) == BusinessStatus.ON_SALE }
                    .map { it.toCacheEntity(storeId) }
                if (rows.isNotEmpty()) dao.upsertAll(rows)
                AppResult.Success(rows.size)
            }
            is AppResult.Failure -> remote
            is AppResult.Loading -> remote
        }
    }

    override suspend fun sync(force: Boolean): AppResult<Unit> =
        if (force) syncManager.sync() else syncManager.syncIfStale()

    override suspend fun refreshProduct(productId: String): AppResult<CatalogProduct> {
        val storeId = tokenManager.getStoreId()
        return when (val remote = safeApiCall { productApi.getProduct(productId) }) {
            is AppResult.Success -> cacheRemote(storeId, remote.data)
            is AppResult.Failure -> remote
            is AppResult.Loading -> remote
        }
    }

    override suspend fun clear() = syncManager.clear()

    /** Chỉ sản phẩm đang bán mới vào bộ đệm; ngừng bán thì gỡ khỏi bộ đệm và báo không bán được. */
    private suspend fun cacheRemote(storeId: String?, dto: ProductDto): AppResult<CatalogProduct> {
        if (BusinessStatus.fromValue(dto.businessStatus) != BusinessStatus.ON_SALE) {
            dao.deleteByIds(listOf(dto.id))
            return AppResult.Failure(
                AppError.Api(httpStatus = 422, code = "PRODUCT_NOT_SELLABLE", message = "Sản phẩm đã ngừng bán.")
            )
        }
        val entity = dto.toCacheEntity(storeId.orEmpty())
        if (storeId != null) dao.upsertAll(listOf(entity))
        return AppResult.Success(entity.toDomain())
    }

    private companion object {
        const val REMOTE_LIMIT = 30
    }

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}

private fun ProductCacheEntity.toDomain() = CatalogProduct(
    id = productId,
    sku = sku,
    barcode = barcode,
    name = name,
    unit = unit,
    productType = ProductType.fromValue(productType),
    sellingPrice = sellingPrice,
    trackWarranty = trackWarranty,
    warrantyDays = warrantyDays,
    trackExpiry = trackExpiry,
    imageUrl = imageUrl
)

private fun ProductDto.toCacheEntity(storeId: String): ProductCacheEntity {
    val primary = images.firstOrNull { it.isPrimary } ?: images.firstOrNull()
    return ProductCacheEntity(
        productId = id,
        storeId = storeId,
        sku = sku,
        barcode = barcode?.takeIf { it.isNotBlank() },
        name = name,
        searchKey = "$name $sku".toSearchKey(),
        unit = unit,
        productType = productType,
        sellingPrice = sellingPrice,
        trackWarranty = trackWarranty,
        warrantyDays = warrantyDays,
        trackExpiry = trackExpiry,
        categoryId = categoryId,
        imageUrl = resolveMediaUrl(primary?.url),
        businessStatus = businessStatus,
        updatedAt = null
    )
}
