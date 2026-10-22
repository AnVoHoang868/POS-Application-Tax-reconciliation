package com.pos.tax.reconciliation.ui.feature.imports.detail

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R

/** Lý do máy chủ từ chối hủy phiếu (IMPORT_CANNOT_CANCEL, details.reason). */
enum class ImportCancelBlock(val code: String, @StringRes val messageRes: Int) {
    DEBT_PAID("DEBT_PAID", R.string.m3i_block_debt_paid),
    STOCK_CONSUMED("STOCK_CONSUMED", R.string.m3i_block_stock_consumed),
    ACCOUNT_CLOSED("ACCOUNT_CLOSED", R.string.m3i_block_account_closed),
    TRACK_EXPIRY_CHANGED("TRACK_EXPIRY_CHANGED", R.string.m3i_block_expiry_changed),
    OTHER("", R.string.m3i_block_other);

    companion object {
        fun fromCode(code: String?): ImportCancelBlock =
            entries.firstOrNull { it != OTHER && it.code.equals(code, ignoreCase = true) } ?: OTHER
    }
}
