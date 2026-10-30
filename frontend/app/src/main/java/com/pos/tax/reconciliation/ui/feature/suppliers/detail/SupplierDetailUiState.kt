package com.pos.tax.reconciliation.ui.feature.suppliers.detail

import com.pos.tax.reconciliation.domain.model.supplier.SupplierDetail

data class SupplierDetailUiState(
    /** import.create: được sửa nhà cung cấp. */
    val canEdit: Boolean = false,
    /** import.create: được xóa nhà cung cấp (máy chủ vẫn chặn khi còn nợ hoặc đã có phiếu nhập). */
    val canDelete: Boolean = false,
    /** debt.pay: được mở chi tiết khoản nợ để trả. */
    val canOpenDebt: Boolean = false,
    val detail: SupplierDetail? = null,
    val isLoading: Boolean = false,
    val loadError: String? = null,
    val confirmDelete: Boolean = false,
    val isDeleting: Boolean = false
)
