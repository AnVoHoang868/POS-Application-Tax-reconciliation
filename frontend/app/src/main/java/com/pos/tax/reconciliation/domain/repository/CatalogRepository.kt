package com.pos.tax.reconciliation.domain.repository

import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.domain.model.product.CatalogProduct
import kotlinx.coroutines.flow.Flow

/** Bộ đệm danh mục sản phẩm: bản sao chỉ đọc để tìm kiếm và quét mã nhanh. */
interface CatalogRepository {
    /** Tìm theo tên, SKU (bỏ dấu, không phân biệt hoa thường) hoặc mã vạch; rỗng thì liệt kê theo tên. */
    fun search(query: String, limit: Int = SEARCH_LIMIT): Flow<List<CatalogProduct>>

    /**
     * Tìm trên máy chủ theo tên/SKU/mã vạch và ghi kết quả (chỉ hàng đang bán) vào bộ đệm. Kết quả hiện ra
     * qua luồng của [search] vì luồng đó theo dõi bộ đệm. Dùng khi bộ đệm không có kết quả.
     */
    suspend fun searchRemote(query: String): AppResult<Int>

    /** Tra bộ đệm trước; không có thì hỏi máy chủ rồi ghi vào bộ đệm. */
    suspend fun findByBarcode(barcode: String): AppResult<CatalogProduct>

    /** Đồng bộ tăng dần. [force] bỏ qua kiểm tra độ cũ. Lỗi mạng giữ nguyên bộ đệm. */
    suspend fun sync(force: Boolean = false): AppResult<Unit>

    /** Làm mới một sản phẩm từ máy chủ (sau khi tạo/sửa, hoặc khi nghi lệch dữ liệu). */
    suspend fun refreshProduct(productId: String): AppResult<CatalogProduct>

    /** Xóa sạch (đăng xuất, đổi tài khoản). */
    suspend fun clear()

    companion object {
        const val SEARCH_LIMIT = 50
    }
}
