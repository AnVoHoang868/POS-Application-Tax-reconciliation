package com.pos.tax.reconciliation.ui.feature.imports.form.components

import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportNoticeBox
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportNoticeTone
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportDateOnly
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportQuantity
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportDates
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormUiState
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Xác nhận lần cuối trước khi lưu: lưu xong hàng vào kho ngay, muốn sửa phải hủy rồi lập lại. */
@Composable
internal fun ImportReviewDialog(
    state: ImportFormUiState,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        title = stringResource(R.string.m3i_review_title),
        centered = true,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.m3i_review_confirm),
        dismissLabel = stringResource(R.string.m3i_review_back),
        onConfirm = onConfirm,
        loading = state.isSaving
    ) {
        ImportSummaryRow(stringResource(R.string.m3i_review_supplier), state.supplier?.name.orEmpty())
        ImportSummaryRow(
            stringResource(R.string.m3i_review_lines),
            stringResource(
                R.string.m3i_review_lines_value,
                state.lines.size,
                formatImportQuantity(state.totalQuantity)
            )
        )
        ImportSummaryRow(
            stringResource(R.string.m3i_review_total),
            CurrencyFormatter.formatVnd(state.totalAmount),
            bold = true
        )
        HorizontalDivider()
        if (state.paidAmount > 0) {
            ImportSummaryRow(
                stringResource(R.string.m3i_review_paid, state.selectedAccount?.name.orEmpty()),
                CurrencyFormatter.formatVnd(state.paidAmount),
                valueColor = SemanticSuccess
            )
        }
        ImportSummaryRow(
            stringResource(R.string.m3i_review_debt),
            CurrencyFormatter.formatVnd(state.debtAmount),
            valueColor = if (state.debtAmount > 0) SemanticWarning else SemanticSuccess,
            bold = true
        )
        if (state.debtAmount > 0 && state.dueDateMillis != null) {
            ImportSummaryRow(
                stringResource(R.string.m3i_review_due),
                formatImportDateOnly(ImportDates.toIsoDate(state.dueDateMillis))
            )
        }
        ImportNoticeBox(stringResource(R.string.m3i_review_warning), ImportNoticeTone.Warning)
    }
}
