package com.pos.tax.reconciliation.ui.feature.stockcount.form

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportDates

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
    val quantityText: String = "",
    /** Phiếu tồn đầu kỳ và hàng theo dõi hạn dùng: cho tạo lô mới thay vì chọn lô có sẵn. */
    val allowNewBatch: Boolean = false,
    val isNewBatch: Boolean = false,
    val newBatchCode: String = "",
    /** Hạn dùng chọn từ lịch: mốc 00:00 UTC của ngày chọn; null khi chưa chọn. */
    val newBatchExpiryMillis: Long? = null
) {
    val quantityResult: CountQuantityResult get() = CountQuantityRules.parse(quantityText)

    /** Hạn dùng của lô mới dạng yyyy-MM-dd; null khi chưa chọn. */
    val newBatchExpiryIso: String? get() = newBatchExpiryMillis?.let(ImportDates::toIsoDate)

    val newBatchValid: Boolean
        get() = allowNewBatch && isNewBatch && newBatchCode.isNotBlank() && newBatchExpiryIso != null

    /** Lỗi hiện dưới ô nhập; ô còn trống thì chưa báo lỗi (nút vẫn khóa). */
    @StringRes
    fun quantityErrorRes(): Int? =
        if (quantityText.isBlank()) null else (quantityResult as? CountQuantityResult.Invalid)?.messageRes

    val needsBatchChoice: Boolean get() = trackExpiry && selectedBatchId == null && !newBatchValid

    val canConfirm: Boolean
        get() = quantityResult is CountQuantityResult.Valid && !needsBatchChoice && !isLoadingBatches
}
