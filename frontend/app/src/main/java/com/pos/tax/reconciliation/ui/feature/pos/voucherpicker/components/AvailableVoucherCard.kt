package com.pos.tax.reconciliation.ui.feature.pos.voucherpicker.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.voucher.AvailableVoucher
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.vouchers.compactVnd
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherTicket
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherTicketData
import com.pos.tax.reconciliation.ui.feature.vouchers.voucherReasonRes

private const val REASON_MIN_ORDER = "VOUCHER_MIN_ORDER_NOT_MET"

/**
 * Thẻ voucher trong bảng chọn của màn bán hàng. Dùng được thì chạm để áp dụng; chưa đủ điều kiện thì mờ
 * và ghi lý do. Dấu tích cho thẻ đang áp dụng, vòng xoay cho thẻ đang được máy chủ kiểm tra.
 */
@Composable
internal fun AvailableVoucherCard(
    voucher: AvailableVoucher,
    isCurrent: Boolean,
    isApplying: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    VoucherTicket(
        data = voucher.toTicketData(),
        modifier = modifier.clickable(enabled = voucher.eligible && enabled, role = Role.Button, onClick = onClick),
        trailing = when {
            isApplying -> {
                { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
            }
            isCurrent -> {
                {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.pos_voucher_picker_selected),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            else -> null
        }
    )
}

@Composable
private fun AvailableVoucher.toTicketData(): VoucherTicketData {
    val percent = discountType == DiscountType.PERCENT
    val details = buildList {
        if (percent) maxDiscountAmount?.let { add(stringResource(R.string.m4_voucher_max_discount, compactVnd(it))) }
        if (minOrderAmount > 0) add(stringResource(R.string.m4_voucher_min_order, compactVnd(minOrderAmount)))
    }
    val note = if (eligible) {
        stringResource(R.string.pos_voucher_picker_estimate, CurrencyFormatter.formatVnd(estimatedDiscount))
    } else if (reason == REASON_MIN_ORDER) {
        stringResource(R.string.pos_voucher_picker_need_order, CurrencyFormatter.formatVnd(minOrderAmount))
    } else {
        stringResource(voucherReasonRes(reason))
    }
    return VoucherTicketData(
        stubText = if (percent) "$discountValue%" else compactVnd(discountValue),
        code = code,
        name = name,
        details = details,
        usageText = null,
        usageProgress = null,
        period = endDate?.let { stringResource(R.string.pos_voucher_picker_expires, IsoDate.formatDate(it)) },
        statusLabel = null,
        statusTone = ChipTone.Neutral,
        dimmed = !eligible,
        note = note,
        noteIsWarning = !eligible
    )
}
