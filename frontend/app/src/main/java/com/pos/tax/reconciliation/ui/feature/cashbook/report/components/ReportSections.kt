package com.pos.tax.reconciliation.ui.feature.cashbook.report.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.ChoiceCard
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.rememberCountUp
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatBalance
import com.pos.tax.reconciliation.ui.feature.cashbook.report.CashbookReportUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.report.CashbookReportUiState
import com.pos.tax.reconciliation.ui.feature.cashbook.report.ReportPeriod
import com.pos.tax.reconciliation.ui.feature.cashbook.report.ReportSheet
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.successContent

private val PERIODS = listOf(
    ReportPeriod.TODAY to R.string.m9_rpt_period_today,
    ReportPeriod.THIS_MONTH to R.string.m9_rpt_period_this_month,
    ReportPeriod.LAST_MONTH to R.string.m9_rpt_period_last_month,
    ReportPeriod.CUSTOM to R.string.m9_rpt_period_custom
)

/** Chọn tài khoản (thẻ chọn) và kỳ: phân đoạn 4 mục; font lớn thì chip cuộn ngang để không cắt giữa chữ. */
@Composable
internal fun ReportFilters(uiState: CashbookReportUiState, onEvent: (CashbookReportUiEvent) -> Unit) {
    val enabled = !uiState.isLoading
    val scheme = MaterialTheme.colorScheme
    val account = uiState.accountId?.let { id -> uiState.accounts.firstOrNull { it.id == id } }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceCard(
            label = stringResource(R.string.m9_rpt_account_label),
            value = account?.name ?: stringResource(R.string.m9_rpt_account_all),
            placeholder = stringResource(R.string.m9_rpt_account_all),
            onClick = { onEvent(CashbookReportUiEvent.OnOpenSheet(ReportSheet.ACCOUNT)) },
            leading = { AppIconTile(Icons.Default.AccountBalanceWallet, scheme.primaryContainer, scheme.onPrimaryContainer, size = 36.dp) },
            supporting = account?.let { accountTypeLabel(it.accountType) },
            enabled = enabled
        )
        PeriodControl(uiState, enabled, onEvent)
        if (uiState.period == ReportPeriod.CUSTOM) CustomRangeChip(uiState, onEvent)
    }
}

/** Kỳ báo cáo: chip 2x2 cùng cỡ (không xuống dòng lẻ, không cắt chữ ở màn hẹp hay font lớn). */
@Composable
private fun PeriodControl(uiState: CashbookReportUiState, enabled: Boolean, onEvent: (CashbookReportUiEvent) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PERIODS.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (period, res) ->
                    PeriodChip(
                        label = stringResource(res),
                        selected = uiState.period == period,
                        onClick = { if (enabled) onEvent(CashbookReportUiEvent.OnPeriodSelected(period)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomRangeChip(uiState: CashbookReportUiState, onEvent: (CashbookReportUiEvent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val edit = stringResource(R.string.m9_rpt_period_custom_edit)
    val range = "${uiState.from.toDisplay()} – ${uiState.to.toDisplay()}"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable { onEvent(CashbookReportUiEvent.OnOpenSheet(ReportSheet.PERIOD)) }
            .semantics(mergeDescendants = true) { contentDescription = "$edit: $range" }
            .padding(horizontal = 4.dp)
    ) {
        Text(range, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Icon(Icons.Default.Edit, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
    }
}

/** Thẻ "Tồn cuối kỳ" (số đếm lên) và hai thẻ Thu | Chi; giá trị lấy nguyên từ phản hồi, không tự tính lại. */
@Composable
internal fun ReportCards(report: CashbookReport, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val stacked = LocalDensity.current.fontScale >= 1.3f
    Column(modifier.testTag("m9_report_cards"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppSurfaceCard(raised = true, tone = scheme.primaryContainer) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.m9_rpt_card_closing).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer
                )
                val shown = rememberCountUp(report.closingBalance)
                MoneyText(
                    formatBalance(shown), MoneyTextStyles.hero(), scheme.onPrimaryContainer,
                    autoSize = true, semanticsText = formatBalance(report.closingBalance)
                )
                Text(
                    stringResource(R.string.m9_rpt_opening_line, formatBalance(report.openingBalance)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer
                )
                report.asOf?.takeIf { it.isNotBlank() }?.let {
                    Text(
                        stringResource(R.string.m9_rpt_as_of, VnTime.formatTime(it)),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
        }
        val income: @Composable (Modifier) -> Unit = { m ->
            StatCard(CashflowKind.Income, stringResource(R.string.m9_rpt_card_in), "+" + formatBalance(report.totalIn), successContent(), m)
        }
        val expense: @Composable (Modifier) -> Unit = { m ->
            StatCard(CashflowKind.Expense, stringResource(R.string.m9_rpt_card_out), "−" + formatBalance(report.totalOut), scheme.onSurface, m)
        }
        if (stacked) {
            income(Modifier.fillMaxWidth())
            expense(Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                income(Modifier.weight(1f))
                expense(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatCard(kind: CashflowKind, label: String, value: String, color: Color, modifier: Modifier) {
    AppSurfaceCard(modifier) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CashflowIconTile(kind, size = 32.dp)
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MoneyText(value, MoneyTextStyles.medium(), color, autoSize = true)
        }
    }
}

/** Ghi chú cách tính gập vào một dòng "Về cách tính" (nội dung chuỗi giữ nguyên). */
@Composable
internal fun ReportNotes(uiState: CashbookReportUiState, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { open = !open }
        ) {
            Icon(Icons.Default.Info, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(
                stringResource(R.string.m9_rpt_about_calc),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (!open) Text(stringResource(R.string.m9_rpt_about_more), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
            Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = scheme.onSurfaceVariant)
        }
        if (open) {
            Column(Modifier.padding(start = 26.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.m9_rpt_note_posting), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                if (uiState.showTransferNote) {
                    Text(stringResource(R.string.m9_rpt_note_transfer), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun EmptyPeriod(onEvent: (CashbookReportUiEvent) -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.ReceiptLong, CashflowKind.Neutral) },
        title = stringResource(R.string.m9_rpt_empty_title),
        message = stringResource(R.string.m9_rpt_empty_message),
        modifier = Modifier.padding(vertical = 16.dp),
        primary = {
            Button(
                onClick = { onEvent(CashbookReportUiEvent.OnOpenSheet(ReportSheet.PERIOD)) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.m9_rpt_empty_action)) }
        }
    )
}

@Composable
internal fun ReportFooter(uiState: CashbookReportUiState, onEvent: (CashbookReportUiEvent) -> Unit) {
    when {
        uiState.isLoadingMore -> Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        uiState.loadMoreError -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        ) {
            Text(stringResource(R.string.m9_load_more_error), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { onEvent(CashbookReportUiEvent.OnRetryLoadMore) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.m9_retry))
            }
        }
    }
}

/** Chip kỳ chiếm đủ ô lưới 2x2, cao 48dp, chọn rồi tô primary; trạng thái chọn có trong ngữ nghĩa. */
@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = if (selected) scheme.primary else scheme.surface,
        contentColor = if (selected) scheme.onPrimary else scheme.onSurface,
        border = if (selected) null else androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
        modifier = modifier.heightIn(min = 48.dp).semantics { this.selected = selected }.clickable(role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
    ) {
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
