package com.pos.tax.reconciliation.ui.feature.imports.form

/** Bảng phụ đang mở trên màn lập phiếu (chỉ một bảng tại một thời điểm). */
sealed interface ImportFormSheet {
    data object None : ImportFormSheet
    data object Supplier : ImportFormSheet
    data object Product : ImportFormSheet
    data object QuickAdd : ImportFormSheet

    /** Soạn một dòng hàng: [isEdit] = sửa dòng đã có (hiện thêm nút xóa dòng). */
    data class Line(val draft: ImportFormLine, val isEdit: Boolean) : ImportFormSheet
}
