package com.pos.tax.reconciliation.ui.feature.stockcount.form

import com.pos.tax.reconciliation.domain.model.stockcount.AdjustmentType
import com.pos.tax.reconciliation.domain.model.stockcount.LineKey
import com.pos.tax.reconciliation.ui.common.FieldError

data class StockCountFormUiState(
    /** Khác null khi sửa phiếu nháp có sẵn. */
    val editingId: String? = null,
    val type: AdjustmentType = AdjustmentType.COUNT,
    val reason: String = "",
    val lines: List<CountLineDraft> = emptyList(),
    /** Đang tải phiếu nháp cần sửa. */
    val isLoading: Boolean = false,
    val loadError: FieldError? = null,
    val isSaving: Boolean = false,
    /** Đã có thay đổi chưa lưu: thoát màn thì hỏi xác nhận. */
    val isDirty: Boolean = false,
    /** Có quyền thao tác (lập phiếu: stock.count; sửa: stock.count hoặc stock.adjust.approve). */
    val canWrite: Boolean = false,
    val sheet: StockCountFormSheet = StockCountFormSheet.None,
    /** Dòng đang chờ xác nhận xóa. */
    val pendingRemoveKey: LineKey? = null
) {
    val isEditing: Boolean get() = editingId != null

    /** Nút Lưu chỉ bật khi có ít nhất một dòng và không đang tải/lưu. */
    val canSave: Boolean
        get() = canWrite && !isLoading && loadError == null && !isSaving && lines.isNotEmpty()
}
