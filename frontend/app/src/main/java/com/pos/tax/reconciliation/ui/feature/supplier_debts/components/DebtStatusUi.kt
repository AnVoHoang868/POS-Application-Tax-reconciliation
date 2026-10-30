package com.pos.tax.reconciliation.ui.feature.supplier_debts.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebt
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone

/** Sắc thái hiển thị của khoản nợ: quá hạn nổi bật hơn trạng thái thường. */
internal fun debtTone(debt: SupplierDebt): ChipTone = when {
    debt.isOverdue -> ChipTone.Error
    else -> when (debt.status) {
        DebtStatus.UNPAID -> ChipTone.Warning
        DebtStatus.PARTIAL -> ChipTone.Info
        DebtStatus.PAID -> ChipTone.Success
        DebtStatus.CANCELLED, DebtStatus.UNKNOWN -> ChipTone.Neutral
    }
}

/** Nhãn trạng thái của khoản nợ (dùng ở danh sách và màn chi tiết). */
@Composable
internal fun DebtStatusChip(debt: SupplierDebt, modifier: Modifier = Modifier) {
    val text = when {
        debt.isOverdue && debt.overdueDays > 0 -> stringResource(R.string.m7_row_overdue, debt.overdueDays)
        debt.isOverdue -> stringResource(R.string.m7_row_overdue_today)
        else -> stringResource(
            when (debt.status) {
                DebtStatus.UNPAID -> R.string.m3_debt_status_unpaid
                DebtStatus.PARTIAL -> R.string.m3_debt_status_partial
                DebtStatus.PAID -> R.string.m3_debt_status_paid
                DebtStatus.CANCELLED -> R.string.m7_status_cancelled
                DebtStatus.UNKNOWN -> R.string.m3_status_other
            }
        )
    }
    AppStatusChip(text, debtTone(debt), modifier)
}

internal fun formatDebtTime(iso: String?): String = IsoDate.formatDateTime(iso)
