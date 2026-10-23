package com.pos.tax.reconciliation.data.local.room

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Bản sao chỉ đọc của danh mục sản phẩm để tra cứu nhanh (AGENT_FRONTEND 5.2).
 * Không lưu tồn kho, giá nhập, giá vốn, lô, thành phần combo, dữ liệu khách hàng hay hóa đơn.
 */
@Entity(
    tableName = "product_cache",
    indices = [Index("storeId"), Index("barcode"), Index("sku"), Index("searchKey")]
)
data class ProductCacheEntity(
    @PrimaryKey val productId: String,
    val storeId: String,
    val sku: String,
    val barcode: String?,
    val name: String,
    /** Tên và SKU đã bỏ dấu, chữ thường: cột để tìm kiếm. */
    val searchKey: String,
    val unit: String?,
    val productType: String,
    /** Giá niêm yết, chỉ tham khảo; giá chốt do máy chủ tính. */
    val sellingPrice: Long,
    val trackWarranty: Boolean,
    val warrantyDays: Int,
    val trackExpiry: Boolean,
    val categoryId: String?,
    val imageUrl: String?,
    val businessStatus: String,
    /** ISO-8601 UTC. */
    val updatedAt: String?
)
