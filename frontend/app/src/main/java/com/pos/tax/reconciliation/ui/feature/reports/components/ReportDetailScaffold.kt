package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.LoadMoreOnNearEnd
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.OfflineBanner
import com.pos.tax.reconciliation.ui.feature.reports.PeriodEvent
import com.pos.tax.reconciliation.ui.feature.reports.PeriodState
import com.pos.tax.reconciliation.ui.feature.reports.ReportAccess
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Cursor paging of the list on a report screen: [key] changes with every page so the next one loads while the end is near. */
class ReportPaging(val hasMore: Boolean, val key: Any, val onLoadMore: () -> Unit)

/**
 * Frame of every report sub screen: top bar with Back, offline banner, a thin progress bar while a block reloads, the
 * period bar (pinned above the list, with its date range dialog) when [period] is given, and the list. Permission is
 * checked here: a spinner until the flags are known, then "no permission" without `report.view`.
 */
@Composable
fun ReportDetailScaffold(
    title: String,
    access: ReportAccess,
    isOnline: Boolean,
    isReloading: Boolean,
    onBack: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    period: PeriodState? = null,
    onPeriod: (PeriodEvent) -> Unit = {},
    paging: ReportPaging? = null,
    content: LazyListScope.() -> Unit
) {
    AppScreenScaffold(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = { AppHero { AppHeroTopBar(title = title, onBack = onBack) } }
    ) { padding ->
        when {
            !access.loaded -> LoadingState(Modifier.padding(padding))
            access.noPermission -> ArtEmptyState(
                art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
                title = stringResource(R.string.rep_no_permission_title),
                message = stringResource(R.string.rep_no_permission_message),
                modifier = Modifier.fillMaxSize().padding(padding).testTag("rep_no_permission")
            )
            else -> Column(Modifier.fillMaxSize().padding(padding)) {
                if (!isOnline) OfflineBanner(stringResource(R.string.rep_banner_offline))
                if (isReloading) LinearProgressIndicator(Modifier.fillMaxWidth().testTag("rep_reloading"))
                if (period != null) ReportPeriodBar(period, onPeriod, Modifier.padding(top = PosSpacing.card))
                val listState = rememberLazyListState()
                if (paging != null) LoadMoreOnNearEnd(listState, paging.hasMore, key = paging.key, onLoadMore = paging.onLoadMore)
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(PosSpacing.card),
                    contentPadding = PaddingValues(start = PosSpacing.inset, end = PosSpacing.inset, top = PosSpacing.inset, bottom = PosSpacing.block),
                    modifier = Modifier.fillMaxSize().testTag("rep_list"),
                    content = content
                )
            }
        }
    }
    if (period?.showPicker == true) {
        ReportRangeDialog(
            initial = period.range, today = period.today,
            onApply = { from, to -> onPeriod(PeriodEvent.OnCustom(from, to)) },
            onDismiss = { onPeriod(PeriodEvent.OnClosePicker) }
        )
    }
}
