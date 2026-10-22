package com.pos.tax.reconciliation.ui.feature.suppliers.list

import com.pos.tax.reconciliation.domain.model.supplier.SupplierFilter

/** Bộ lọc nhanh trên danh sách; chọn một cái tại một thời điểm. */
enum class SupplierQuickFilter(val status: String?, val hasDebt: Boolean?) {
    ALL(null, null),
    ACTIVE("ACTIVE", null),
    INACTIVE("INACTIVE", null),
    HAS_DEBT(null, true);

    fun toFilter(query: String) = SupplierFilter(query = query, status = status, hasDebt = hasDebt)
}
