package com.pos.tax.reconciliation.ui.feature.cashbook.report.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.account.AccountStatus
import com.pos.tax.reconciliation.domain.model.cashbook.CashbookReport
import com.pos.tax.reconciliation.domain.model.cashbook.ReportLine
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.account.components.TxnTone
import com.pos.tax.reconciliation.ui.feature.account.components.accountTypeLabel
import com.pos.tax.reconciliation.ui.feature.account.components.txnPresentation
import com.pos.tax.reconciliation.ui.feature.account.components.txnStyle
import com.pos.tax.reconciliation.ui.feature.cashbook.LoadState
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookBanners
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.RetryButton
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SkeletonRows
import com.pos.tax.reconciliation.ui.feature.cashbook.components.VnDateField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatBalance
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedLedger
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.cashbook.report.*

@Composable
internal fun ReportSheets(uiState: CashbookReportUiState, onEvent: (CashbookReportUiEvent) -> Unit) {
    when (uiState.sheet) {
        ReportSheet.ACCOUNT -> CashbookSheet(
            title = stringResource(R.string.m9_rpt_account_sheet_title),
            onDismiss = { onEvent(CashbookReportUiEvent.OnDismissSheet) }
        ) {
            SheetOptionRow(
                text = stringResource(R.string.m9_rpt_account_all),
                selected = uiState.accountId == null,
                onClick = { onEvent(CashbookReportUiEvent.OnAccountSelected(null)) }
            )
            when (uiState.accountsState) {
                LoadState.Loading -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
                LoadState.Error -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.m9_form_load_error), color = MaterialTheme.colorScheme.error)
                    RetryButton(stringResource(R.string.m9_retry), { onEvent(CashbookReportUiEvent.OnRetryAccounts) }, Modifier.padding(top = 8.dp))
                }
                // Chỉ tên và loại, không số dư; tài khoản ngừng/đã đóng vẫn xem được.
                LoadState.Loaded -> uiState.accounts.forEach { a ->
                    val suffix = when (a.status) {
                        AccountStatus.ACTIVE -> ""
                        AccountStatus.INACTIVE -> " · ${stringResource(R.string.m9_rpt_account_inactive_suffix)}"
                        AccountStatus.CLOSED -> " · ${stringResource(R.string.m9_rpt_account_closed_suffix)}"
                    }
                    SheetOptionRow(
                        text = a.name,
                        supporting = accountTypeLabel(a.accountType) + suffix,
                        selected = uiState.accountId == a.id,
                        onClick = { onEvent(CashbookReportUiEvent.OnAccountSelected(a.id)) }
                    )
                }
            }
        }
        ReportSheet.PERIOD -> CashbookSheet(
            title = stringResource(R.string.m9_rpt_period_sheet_title),
            onDismiss = { onEvent(CashbookReportUiEvent.OnDismissSheet) }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VnDateField(
                    label = stringResource(R.string.m9_rpt_period_from),
                    value = uiState.draftFrom,
                    minDate = null,
                    maxDate = uiState.today,
                    onPicked = { onEvent(CashbookReportUiEvent.OnDraftFromChanged(it)) }
                )
                VnDateField(
                    label = stringResource(R.string.m9_rpt_period_to),
                    value = uiState.draftTo,
                    minDate = uiState.draftFrom,
                    // Kỳ tối đa 366 ngày: các ngày vượt "Từ + 365 ngày" bị tắt.
                    maxDate = uiState.draftFrom?.let { ReportPeriodRules.latestTo(it, uiState.today) } ?: uiState.today,
                    onPicked = { onEvent(CashbookReportUiEvent.OnDraftToChanged(it)) },
                    error = uiState.periodError?.let { stringResource(it) }
                )
                Button(
                    onClick = { onEvent(CashbookReportUiEvent.OnApplyCustomRange) },
                    enabled = uiState.draftFrom != null && uiState.draftTo != null && uiState.periodError == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.m9_rpt_period_apply)) }
            }
        }
        null -> Unit
    }
}
