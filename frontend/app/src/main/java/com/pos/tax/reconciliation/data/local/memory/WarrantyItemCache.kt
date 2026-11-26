package com.pos.tax.reconciliation.data.local.memory

import android.content.Context
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Một máy kèm thời điểm dữ liệu được tải (epoch ms), để ảnh chia sẻ ghi đúng thời điểm. */
data class CachedWarranty(val item: WarrantyItem, val loadedAtMillis: Long)

/**
 * Kho trong bộ nhớ để W1 chuyển `WarrantyItem` sang W2 (hiện ngay, rồi làm mới). Không bền, không vào Bundle
 * (dữ liệu có tên và SĐT khách), mất khi tiến trình bị thu hồi và bị xóa khi đăng xuất hoặc phiên bị thu hồi.
 */
@Singleton
class WarrantyItemCache @Inject constructor() {
    private val items = LinkedHashMap<String, CachedWarranty>()

    @Synchronized
    fun put(item: WarrantyItem, loadedAtMillis: Long) {
        items.remove(item.invoiceDetailId)
        items[item.invoiceDetailId] = CachedWarranty(item, loadedAtMillis)
        while (items.size > MAX) items.remove(items.keys.first())
    }

    @Synchronized
    fun get(invoiceDetailId: String): CachedWarranty? = items[invoiceDetailId]

    @Synchronized
    fun remove(invoiceDetailId: String) {
        items.remove(invoiceDetailId)
    }

    @Synchronized
    fun clear() = items.clear()

    private companion object {
        const val MAX = 20
    }
}

/** Xóa mọi dữ liệu M6 còn nằm trên máy: kho trong bộ nhớ và ảnh chia sẻ `cache/warranty/` (đăng xuất, thu hồi phiên). */
@Singleton
class WarrantyLocalData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cache: WarrantyItemCache
) {
    fun clear() {
        cache.clear()
        runCatching { File(context.cacheDir, SHARE_DIR).deleteRecursively() }
        // M11: bảng đối chiếu thuế đã xuất (cache/tax_export/) cũng bị xóa khi đăng xuất hoặc đổi phiên.
        runCatching { File(context.cacheDir, com.pos.tax.reconciliation.core.share.TaxExportSharer.DIR_NAME).deleteRecursively() }
        // M11 SePay: PDF/XML hóa đơn điện tử đã tải cũng bị xóa khi đăng xuất hoặc đổi phiên.
        runCatching { File(context.cacheDir, com.pos.tax.reconciliation.core.share.EinvoiceFileSharer.DIR_NAME).deleteRecursively() }
    }

    companion object {
        const val SHARE_DIR = "warranty"
    }
}
