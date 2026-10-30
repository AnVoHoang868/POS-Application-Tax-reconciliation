package com.pos.tax.reconciliation.ui.feature.supplier_debts.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtPayment
import com.pos.tax.reconciliation.domain.model.supplierdebt.DebtStatus
import com.pos.tax.reconciliation.domain.model.supplierdebt.SupplierDebtDetail
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.supplier_debts.components.DebtStatusChip
import com.pos.tax.reconciliation.ui.feature.supplier_debts.components.formatDebtTime
import com.pos.tax.reconciliation.ui.feature.suppliers.components.formatSupplierDate
import com.pos.tax.reconciliation.ui.feature.suppliers.detail.components.SupplierStatTile
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import kotlinx.coroutines.launch

/** Màn chi tiết khoản nợ NCC: chỉ thu thập state và chuyển cho [SupplierDebtDetailContent]. */
@Composable
fun SupplierDebtDetailScreen(
    viewModel: SupplierDebtDetailViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val paidMessage = stringResource(R.string.m7_paid_done)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(SupplierDebtDetailUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                SupplierDebtDetailUiEffect.Paid -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(paidMessage) }
                }
            }
        }
    }

    SupplierDebtDetailContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@Composable
private fun SupplierDebtDetailContent(
    uiState: SupplierDebtDetailUiState,
    onEvent: (SupplierDebtDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val detail = uiState.detail
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(title = stringResource(R.string.m7_detail_title), onBack = onNavigateBack)
            }
        },
        bottomBar = {
            if (detail?.debt?.canPay == true) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.m7_btn_pay),
                        onClick = { onEvent(SupplierDebtDetailUiEvent.OnPayClick) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading && detail == null -> LoadingState()
                uiState.loadError != null && detail == null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(SupplierDebtDetailUiEvent.OnRetry) }
                )
                detail != null -> DetailBody(detail)
            }
        }
    }

    val pay = uiState.pay
    if (pay != null && detail != null) {
        DebtPaySheet(pay, detail.debt, onEvent)
    }
}

@Composable
private fun DetailBody(detail: SupplierDebtDetail) {
    val debt = detail.debt
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().entrance()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(16.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(debt.supplier.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.m7_row_receipt, debt.receipt.receiptCode),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DebtStatusChip(debt)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth().entrance(40)) {
                SupplierStatTile(
                    icon = Icons.Default.AccountBalanceWallet,
                    label = stringResource(R.string.m7_detail_remain),
                    value = CurrencyFormatter.formatVnd(debt.remainAmount),
                    modifier = Modifier.weight(1.4f),
                    accent = if (debt.isOverdue) MaterialTheme.colorScheme.error else if (debt.remainAmount > 0L) SemanticWarning else MaterialTheme.colorScheme.primary
                )
                SupplierStatTile(
                    icon = Icons.Default.Inventory,
                    label = stringResource(R.string.m7_detail_paid),
                    value = CurrencyFormatter.formatVnd(debt.paidAmount),
                    modifier = Modifier.weight(1f)
                )
            }
        }
        if (debt.status == DebtStatus.CANCELLED) {
            item {
                Text(
                    stringResource(R.string.m7_cancelled_banner),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().entrance(60)
                )
            }
        }
        item {
            AppSectionCard(
                title = stringResource(R.string.m7_detail_info),
                icon = Icons.Default.Info,
                modifier = Modifier.entrance(80)
            ) {
                val due = formatSupplierDate(debt.dueDate)
                InfoRow(stringResource(R.string.m7_detail_total), CurrencyFormatter.formatVnd(debt.totalAmount))
                InfoRow(stringResource(R.string.m7_detail_receipt), debt.receipt.receiptCode)
                formatDebtTime(debt.receipt.importTime).takeIf { it.isNotEmpty() }
                    ?.let { InfoRow(stringResource(R.string.m7_detail_receipt_time), it) }
                InfoRow(
                    stringResource(R.string.m7_detail_due),
                    if (due.isNotEmpty()) due else stringResource(R.string.m3_debt_no_due)
                )
                debt.note?.takeIf { it.isNotBlank() }?.let { InfoRow(stringResource(R.string.m7_detail_note), it) }
            }
        }
        item {
            AppSectionCard(
                title = stringResource(R.string.m7_detail_history, detail.payments.size),
                icon = Icons.Default.History,
                modifier = Modifier.entrance(120)
            ) {
                if (detail.payments.isEmpty()) {
                    Text(
                        stringResource(R.string.m7_detail_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    // Máy chủ trả cũ nhất trước; hiện đợt mới nhất lên đầu.
                    detail.payments.asReversed().forEach { PaymentRow(it) }
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1.4f))
    }
}

@Composable
private fun PaymentRow(payment: DebtPayment) {
    val method = stringResource(if (payment.paymentMethod == "CASH") R.string.m7_method_cash else R.string.m7_method_bank)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatDebtTime(payment.paymentTime),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Text(
                CurrencyFormatter.formatVnd(payment.amount),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Text(
            stringResource(R.string.m7_payment_row_meta, method, payment.accountName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        payment.note?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
