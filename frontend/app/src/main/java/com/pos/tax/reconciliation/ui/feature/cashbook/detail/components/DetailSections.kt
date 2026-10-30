package com.pos.tax.reconciliation.ui.feature.cashbook.detail.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseLedgerEntry
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.DetailRow
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.ReceiptCard
import com.pos.tax.reconciliation.ui.common.ReceiptDivider
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookStatusBadge
import com.pos.tax.reconciliation.ui.feature.cashbook.components.StatusBadgeKind
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedAmount
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.feature.cashbook.detail.ExpenseDetailUiEvent
import com.pos.tax.reconciliation.ui.feature.cashbook.detail.ExpenseDetailUiState
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.amountTextColor
import com.pos.tax.reconciliation.ui.theme.cashflowTone
import com.pos.tax.reconciliation.ui.theme.warningContent

/** Nội dung phiếu: khối "đã hủy" (nếu có), biên lai vé, khu vực nguy hiểm (chỉ khi có account.manage và phiếu ACTIVE). */
@Composable
internal fun DetailBody(uiState: ExpenseDetailUiState, expense: Expense, onEvent: (ExpenseDetailUiEvent) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        if (expense.isVoided) VoidedBlock(expense)
        ReceiptSection(expense)
        if (uiState.showVoidButton) DangerZone(uiState, onEvent)
    }
}

@Composable
internal fun VoidedBlock(expense: Expense) {
    val scheme = MaterialTheme.colorScheme
    AppSurfaceCard(tone = scheme.errorContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Block, contentDescription = null, tint = scheme.onErrorContainer, modifier = Modifier.size(24.dp))
                Text(
                    stringResource(R.string.m9_detail_voided_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onErrorContainer
                )
            }
            VoidedLine(stringResource(R.string.m9_detail_voided_reason), expense.voidReason.orEmpty())
            VoidedLine(stringResource(R.string.m9_detail_voided_by), expense.voidedBy?.fullName.orEmpty())
            VoidedLine(stringResource(R.string.m9_detail_voided_at), VnTime.formatDateTime(expense.voidedAt))
        }
    }
}

@Composable
private fun VoidedLine(label: String, value: String) {
    val color = MaterialTheme.colorScheme.onErrorContainer
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = color.copy(alpha = 0.78f))
        Text(value, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

/** Biên lai dạng vé: đầu (tile, loại, số tiền), các hàng nhãn-giá trị, timeline dòng sổ quỹ. */
@Composable
internal fun ReceiptSection(expense: Expense) {
    val kind = expense.type.toKind()
    ReceiptCard {
        ReceiptHeader(expense, kind)
        ReceiptDivider()
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReceiptRows(expense)
        }
        if (expense.ledgerEntries.isNotEmpty()) {
            ReceiptDivider()
            LedgerTimeline(expense, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp))
        } else {
            Box(Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ReceiptHeader(expense: Expense, kind: CashflowKind) {
    val label = stringResource(if (expense.type == ExpenseType.EXPENSE) R.string.m9_doc_expense else R.string.m9_doc_income)
    val amount = formatSignedAmount(expense.type, expense.amount)
    val status = stringResource(if (expense.isVoided) R.string.m9_status_voided else R.string.m9_status_active)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .semantics(mergeDescendants = true) { contentDescription = "$label, $amount, $status" }
    ) {
        CashflowIconTile(kind, size = 56.dp)
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(
            amount,
            MoneyTextStyles.hero(),
            amountTextColor(kind, expense.isVoided),
            strikethrough = expense.isVoided,
            autoSize = true,
            minScale = 0.5f
        )
        if (expense.isVoided) CashbookStatusBadge(StatusBadgeKind.Voided)
    }
}

@Composable
private fun ReceiptRows(expense: Expense) {
    DetailRow(stringResource(R.string.m9_detail_field_category), expense.category.name)
    // Chỉ tên và loại tài khoản, không số dư với bất kỳ vai trò nào.
    DetailRow(
        stringResource(R.string.m9_detail_field_account),
        "${expense.account.name} · ${accountTypeLabel(expense.account.accountType)}"
    )
    DetailRow(stringResource(R.string.m9_detail_field_time), VnTime.formatDateTime(expense.expenseTime))
    expense.createdBy?.let { DetailRow(stringResource(R.string.m9_detail_field_creator), it.fullName) }
    expense.recipientName?.takeIf { it.isNotBlank() }?.let {
        val label = if (expense.type == ExpenseType.EXPENSE) R.string.m9_detail_field_recipient_expense else R.string.m9_detail_field_recipient_income
        DetailRow(stringResource(label), it)
    }
    expense.description?.takeIf { it.isNotBlank() }?.let { DetailRow(stringResource(R.string.m9_detail_field_note), it) }
    // Cờ trừ thuế của PHIẾU (chụp lúc lập, D-14); chỉ hiện cho phiếu chi và khi API trả cờ.
    if (expense.type == ExpenseType.EXPENSE) expense.isTaxDeductible?.let {
        DetailRow(
            stringResource(R.string.m9_detail_field_tax),
            stringResource(if (it) R.string.m9_detail_yes else R.string.m9_detail_no)
        )
    }
}

/** Timeline dòng sổ quỹ: chấm theo loại, đường dọc nối, nhãn + giờ bên trái, số có dấu bên phải. Không `balance_after`. */
@Composable
private fun LedgerTimeline(expense: Expense, modifier: Modifier = Modifier) {
    val posted = expense.ledgerEntries.firstOrNull { !it.isReversal }?.occurredAt ?: expense.createdAt
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.m9_detail_ledger_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        val entries = expense.ledgerEntries
        entries.forEachIndexed { index, entry ->
            TimelineNode(
                entry = entry,
                kind = if (entry.isReversal) CashflowKind.Reversal else expense.type.toKind(),
                time = if (!entry.isReversal && !posted.isNullOrBlank()) VnTime.formatDateTime(posted) else VnTime.formatDateTime(entry.occurredAt),
                last = index == entries.lastIndex
            )
        }
    }
}

@Composable
private fun TimelineNode(entry: ExpenseLedgerEntry, kind: CashflowKind, time: String, last: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val dot = cashflowTone(kind).accent
    val line = scheme.outlineVariant
    val label = stringResource(if (entry.isReversal) R.string.m9_detail_ledger_reversal else R.string.m9_detail_ledger_original)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Canvas(Modifier.width(20.dp).fillMaxHeight().clearAndSetSemantics {}) {
            val cx = size.width / 2
            val cy = 14.dp.toPx()
            if (!last) drawLine(line, Offset(cx, cy), Offset(cx, size.height), strokeWidth = 2.dp.toPx())
            drawCircle(dot, radius = 6.dp.toPx(), center = Offset(cx, cy))
        }
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, bottom = if (last) 0.dp else 12.dp).heightIn(min = 40.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(time, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
            Text(
                formatSignedLedger(entry.signedAmount).keepNbsp(),
                style = MoneyTextStyles.row(),
                color = if (entry.isReversal) warningContent() else amountTextColor(kind)
            )
        }
    }
}

private fun String.keepNbsp(): String = replace(" đ", " đ")

/** Khu vực nguy hiểm thay thanh đáy: chỉ dựng khi có account.manage và phiếu còn hiệu lực (qua `showVoidButton`). */
@Composable
internal fun DangerZone(uiState: ExpenseDetailUiState, onEvent: (ExpenseDetailUiEvent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = scheme.errorContainer.copy(alpha = 0.18f),
        border = BorderStroke(1.dp, scheme.error.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = scheme.error, modifier = Modifier.size(20.dp))
                Text(
                    stringResource(R.string.m9_detail_danger_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface
                )
            }
            Text(stringResource(R.string.m9_detail_danger_hint), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface.copy(alpha = 0.87f))
            uiState.voidHelper?.let {
                Text(stringResource(it), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
            OutlinedButton(
                onClick = { onEvent(ExpenseDetailUiEvent.OnVoidClicked) },
                enabled = uiState.voidEnabled,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error),
                border = BorderStroke(1.5.dp, scheme.error.copy(alpha = if (uiState.voidEnabled) 1f else 0.38f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("m9_btn_void")
            ) {
                Text(stringResource(R.string.m9_detail_btn_void), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Tải, không có quyền, không tìm thấy, lỗi hoặc nội dung phiếu. */
@Composable
internal fun DetailStateBody(
    uiState: ExpenseDetailUiState,
    onEvent: (ExpenseDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val expense = uiState.expense
    when {
        uiState.isLoading && expense == null -> DetailSkeleton(Modifier.testTag("m9_loading"))
        uiState.noPermission -> EmptyState(
            icon = Icons.Default.Block,
            title = stringResource(R.string.m9_no_permission_title),
            message = stringResource(R.string.m9_no_permission_message)
        )
        uiState.notFound -> EmptyState(
            icon = Icons.Default.ReceiptLong,
            title = stringResource(R.string.m9_detail_not_found),
            actionLabel = stringResource(R.string.m9_detail_back_to_list),
            onAction = onNavigateBack
        )
        uiState.loadErrorRes != null && expense == null -> ErrorState(
            message = stringResource(uiState.loadErrorRes),
            retryLabel = stringResource(R.string.m9_retry),
            onRetry = { onEvent(ExpenseDetailUiEvent.OnRetry) }
        )
        expense != null -> DetailBody(uiState, expense, onEvent)
    }
}

/** Khung xương dạng vé khi đang tải (tile 56, thanh số, 5 hàng) để bố cục không nhảy khi dữ liệu về. */
@Composable
internal fun DetailSkeleton(modifier: Modifier = Modifier) {
    com.pos.tax.reconciliation.ui.common.SkeletonScope {
        Column(modifier.fillMaxSize().padding(16.dp)) {
            ReceiptCard {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(20.dp)
                ) {
                    com.pos.tax.reconciliation.ui.common.ShimmerBlock(Modifier.size(56.dp), RoundedCornerShape(16.dp))
                    com.pos.tax.reconciliation.ui.common.ShimmerBlock(Modifier.width(160.dp).height(32.dp))
                }
                ReceiptDivider()
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(5) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            com.pos.tax.reconciliation.ui.common.ShimmerBlock(Modifier.width(90.dp).height(16.dp))
                            com.pos.tax.reconciliation.ui.common.ShimmerBlock(Modifier.width(130.dp).height(16.dp))
                        }
                    }
                }
                Box(Modifier.size(16.dp))
            }
        }
    }
}
