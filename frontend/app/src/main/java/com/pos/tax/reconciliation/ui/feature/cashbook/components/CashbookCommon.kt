package com.pos.tax.reconciliation.ui.feature.cashbook.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppStatusBanners

/*
 * Thành phần dùng chung của thu chi (M9). Các thành phần không riêng M9 (ô chọn ngày, bảng đáy, biểu ngữ chỉ đọc,
 * khung xương, nút thử lại, chip lọc) đã chuyển lên `ui/common` để M11 dùng lại.
 */

/** Dấu trừ thật (U+2212) cho số tiền chi, khác dấu gạch nối. */
private const val MINUS = "−"

/** "−1.500.000 đ" cho chi, "+300.000 đ" cho thu khác (thiết kế M9 mục 2.6a). */
fun formatSignedAmount(type: ExpenseType, amount: Long): String =
    (if (type == ExpenseType.EXPENSE) MINUS else "+") + MoneyInput.format(amount)

/** Số có dấu theo chiều của dòng sổ cái: âm = "−", dương = "+". */
fun formatSignedLedger(signed: Long): String =
    (if (signed < 0) MINUS else "+") + MoneyInput.format(Math.abs(signed))

/**
 * Hai biểu ngữ cố định dưới hero (thiết kế M9 mục 2.4): chỉ đọc (thuê bao hết hạn) rồi cần mạng.
 * Không đóng được, không phải phần tử chạm.
 */
@Composable
fun CashbookBanners(isReadOnly: Boolean, isOnline: Boolean, modifier: Modifier = Modifier) {
    AppStatusBanners(
        isReadOnly = isReadOnly,
        isOnline = isOnline,
        readOnlyText = stringResource(R.string.m9_banner_read_only),
        offlineText = stringResource(R.string.m9_banner_offline),
        modifier = modifier
    )
}

/** Màu chữ cho số tiền theo loại: thu = xanh, chi = trung tính (đỏ chỉ dành cho lỗi, xóa, hủy; C-7). */
@Composable
fun amountColor(type: ExpenseType, voided: Boolean): Color = when {
    voided -> MaterialTheme.colorScheme.onSurfaceVariant
    type == ExpenseType.OTHER_INCOME -> com.pos.tax.reconciliation.ui.theme.successContent()
    else -> MaterialTheme.colorScheme.onSurface
}
