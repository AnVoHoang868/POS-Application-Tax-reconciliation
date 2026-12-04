package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.annotation.StringRes

/** Trạng thái bảng nhập số đếm của một sản phẩm (và lô nếu sản phẩm theo dõi hạn dùng). */
data class CountLineEditor(
    val productId: String,
    val productName: String,
    val sku: String,
    val unit: String?,
    val trackExpiry: Boolean,
    val imageUrl: String? = null,
    /** true khi sửa dòng có sẵn (đổi tiêu đề và nhãn nút). */
    val isEdit: Boolean,
    val batches: List<CountBatchChoice> = emptyList(),
    val isLoadingBatches: Boolean = false,
    val batchLoadError: String? = null,
    val selectedBatchId: String? = null,
    val quantityText: String = ""
) {
    val quantityResult: CountQuantityResult get() = CountQuantityRules.parse(quantityText)

    /** Lỗi hiện dưới ô nhập; ô còn trống thì chưa báo lỗi (nút vẫn khóa). */
    @StringRes
    fun quantityErrorRes(): Int? =
        if (quantityText.isBlank()) null else (quantityResult as? CountQuantityResult.Invalid)?.messageRes

    val needsBatchChoice: Boolean get() = trackExpiry && selectedBatchId == null

    val canConfirm: Boolean
        get() = quantityResult is CountQuantityResult.Valid && !needsBatchChoice && !isLoadingBatches
}
