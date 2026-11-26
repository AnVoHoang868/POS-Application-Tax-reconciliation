package com.pos.tax.reconciliation.ui.feature.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reports.ReportRange
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.LocalContentBottomInset
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportPeriodBar
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportRangeDialog
import com.pos.tax.reconciliation.ui.feature.reports.components.ReportsHeaderRow
import com.pos.tax.reconciliation.ui.feature.reports.components.cards.reportCardItems
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Tab "Báo cáo" of the Dashboard: the period and one card per report. Collects state, shows messages and hosts the date
 * range dialog; a tap on a card goes to [onOpenReport] with the period in force (the stock card ignores it).
 */
@Composable
fun ReportsScreen(onOpenReport: (ReportCard, ReportRange) -> Unit = { _, _ -> }, viewModel: ReportsViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val showMessage = rememberSnackMessage()
    val refreshFailedText = stringResource(R.string.rep_refresh_failed)

    LaunchedEffect(online) { viewModel.onEvent(ReportsUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ReportsUiEffect.ShowMessage -> when (effect.message) {
                    ReportMessage.RefreshFailed -> showMessage(refreshFailedText)
                }
            }
        }
    }

    ReportsContent(uiState, viewModel::onEvent, onOpenCard = { onOpenReport(it, uiState.period.range) })

    if (uiState.period.showPicker) {
        ReportRangeDialog(
            initial = uiState.period.range, today = uiState.period.today,
            onApply = { from, to -> viewModel.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnCustom(from, to))) },
            onDismiss = { viewModel.onEvent(ReportsUiEvent.OnPeriod(PeriodEvent.OnClosePicker)) }
        )
    }
}

/** Stateless body of the tab. No Scaffold of its own: the Dashboard already provides it (and the snackbar host). */
@Composable
fun ReportsContent(uiState: ReportsUiState, onEvent: (ReportsUiEvent) -> Unit, onOpenCard: (ReportCard) -> Unit) {
    when {
        !uiState.access.loaded -> LoadingState()
        uiState.access.noPermission -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.rep_no_permission_title),
            message = stringResource(R.string.rep_no_permission_message),
            modifier = Modifier.fillMaxSize().testTag("rep_no_permission")
        )
        else -> Column(Modifier.fillMaxSize()) {
            if (!uiState.isOnline) OfflineBanner(stringResource(R.string.rep_banner_offline))
            if (uiState.isReloading) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("rep_reloading"))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
                contentPadding = PaddingValues(top = PosSpacing.l, bottom = PosSpacing.l + LocalContentBottomInset.current),
                modifier = Modifier.fillMaxSize().testTag("rep_list")
            ) {
                item(key = "header") {
                    ReportsHeaderRow(onRefresh = { onEvent(ReportsUiEvent.OnRefresh) }, modifier = Modifier.padding(horizontal = PosSpacing.l))
                }
                item(key = "period") {
                    ReportPeriodBar(uiState.period, onEvent = { onEvent(ReportsUiEvent.OnPeriod(it)) })
                }
                reportCardItems(uiState, onEvent, onOpenCard)
            }
        }
    }
}
