package com.pos.tax.reconciliation.data.sync

import androidx.room.withTransaction
import com.pos.tax.reconciliation.core.network.safeApiCall
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.data.local.datastore.TokenManager
import com.pos.tax.reconciliation.data.local.room.CatalogDatabase
import com.pos.tax.reconciliation.data.local.room.ProductCacheDao
import com.pos.tax.reconciliation.data.remote.api.CatalogApiService
import com.pos.tax.reconciliation.data.remote.dto.catalog.CatalogSyncDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Đồng bộ danh mục theo AGENT_FRONTEND 5.2: lần đầu tải đủ, các lần sau chỉ lấy phần đổi
 * (`updated_since`). Mốc chỉ được ghi sau khi Room ghi thành công.
 */
@Singleton
class CatalogSyncManager @Inject constructor(
    private val api: CatalogApiService,
    private val database: CatalogDatabase,
    private val dao: ProductCacheDao,
    private val tokenManager: TokenManager
) {
    private val mutex = Mutex()
    private var lastAttemptAt = 0L

    /** Chạy khi quá [STALE_AFTER_MS] kể từ lần thử trước (kể cả lần lỗi, để khỏi dồn gọi khi mất mạng). */
    suspend fun syncIfStale(): AppResult<Unit> {
        val storeId = tokenManager.getStoreId() ?: return AppResult.Success(Unit)
        val fresh = System.currentTimeMillis() - lastAttemptAt < STALE_AFTER_MS
        // Bộ đệm đang rỗng (mới đăng nhập, lần tải trước lỗi) thì luôn thử tải lại.
        return if (fresh && dao.count(storeId) > 0) AppResult.Success(Unit) else sync()
    }

    suspend fun sync(): AppResult<Unit> = mutex.withLock {
        val storeId = tokenManager.getStoreId() ?: return@withLock AppResult.Success(Unit)
        lastAttemptAt = System.currentTimeMillis()

        val since = readSince(storeId)
        val result = safeApiCall { api.catalog(since) }
        when (result) {
            is AppResult.Success -> {
                apply(storeId, result.data)
                tokenManager.saveCatalogLastSync("$storeId$SEPARATOR${result.data.serverTime}")
                AppResult.Success(Unit)
            }
            is AppResult.Failure -> result
            is AppResult.Loading -> result
        }
    }

    suspend fun clear() = mutex.withLock {
        dao.clearAll()
        tokenManager.clearCatalogLastSync()
        lastAttemptAt = 0L
    }

    /** Mốc cũ của cửa hàng khác (hoặc hỏng) thì bỏ, tải lại từ đầu. */
    private suspend fun readSince(storeId: String): String? {
        val saved = tokenManager.getCatalogLastSync()
        val (owner, time) = saved?.split(SEPARATOR, limit = 2)?.takeIf { it.size == 2 } ?: listOf(null, null)
        if (owner == storeId && !time.isNullOrBlank() && dao.count(storeId) > 0) return time
        dao.clearAll()
        return null
    }

    private suspend fun apply(storeId: String, data: CatalogSyncDto) {
        database.withTransaction {
            dao.deleteOtherStores(storeId)
            if (data.deletedProductIds.isNotEmpty()) data.deletedProductIds.chunked(SQL_CHUNK).forEach { dao.deleteByIds(it) }
            dao.upsertAll(data.products.map { it.toEntity(storeId) })
        }
    }

    private companion object {
        const val SEPARATOR = "|"
        const val STALE_AFTER_MS = 15 * 60 * 1000L
        const val SQL_CHUNK = 500
    }
}
