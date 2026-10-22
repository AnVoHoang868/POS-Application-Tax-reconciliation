package com.pos.tax.reconciliation.ui.feature.imports.detail.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.importreceipt.ImportReceiptDetail
import com.pos.tax.reconciliation.ui.common.AppInfoRow
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportDateOnly

/** Thông tin phiếu: nhà cung cấp, công nợ còn lại, hạn trả và ghi chú. */
@Composable
internal fun ImportDetailInfoCard(detail: ImportReceiptDetail, modifier: Modifier = Modifier) {
    val receipt = detail.receipt
    AppSectionCard(
        title = stringResource(R.string.m3i_detail_section_info),
        icon = Icons.Default.Info,
        modifier = modifier
    ) {
        AppInfoRow(Icons.Default.LocalShipping, stringResource(R.string.m3i_detail_supplier), receipt.supplier.name)
        AppInfoRow(
            icon = Icons.Default.AccountBalanceWallet,
            label = stringResource(R.string.m3i_detail_debt_remain),
            value = CurrencyFormatter.formatVnd(detail.debt?.remainAmount ?: receipt.debtAmount)
        )
        val due = formatImportDateOnly(detail.debt?.dueDate)
        AppInfoRow(
            icon = Icons.Default.CalendarMonth,
            label = stringResource(R.string.m3i_detail_due),
            value = due,
            placeholder = stringResource(R.string.m3i_detail_none)
        )
        AppInfoRow(
            icon = Icons.Default.Description,
            label = stringResource(R.string.m3i_detail_note),
            value = receipt.note.orEmpty(),
            placeholder = stringResource(R.string.m3i_detail_none)
        )
    }
}
