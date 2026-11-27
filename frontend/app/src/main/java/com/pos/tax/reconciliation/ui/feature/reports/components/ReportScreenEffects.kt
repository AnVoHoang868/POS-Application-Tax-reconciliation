package com.pos.tax.reconciliation.ui.feature.reports.components

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.reports.ReportMessage
import com.pos.tax.reconciliation.ui.feature.reports.ReportsUiEffect
import kotlinx.coroutines.flow.Flow

/** Tells the ViewModel when connectivity changes; it retries what failed once the network is back. */
@Composable
fun ReportConnectivityEffect(onConnectivityChanged: (Boolean) -> Unit) {
    val online by rememberIsOnline()
    LaunchedEffect(online) { onConnectivityChanged(online) }
}

/** Shows the ViewModel's one-shot messages in the screen's snackbar. */
@Composable
fun ReportMessageEffect(effects: Flow<ReportsUiEffect>, snackbarHostState: SnackbarHostState) {
    val refreshFailedText = stringResource(R.string.rep_refresh_failed)
    LaunchedEffect(Unit) {
        effects.collect { effect ->
            when (effect) {
                is ReportsUiEffect.ShowMessage -> when (effect.message) {
                    ReportMessage.RefreshFailed -> {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(refreshFailedText)
                    }
                }
            }
        }
    }
}

/** Both side effects shared by the report sub screens that keep old data while reloading. */
@Composable
fun ReportScreenEffects(effects: Flow<ReportsUiEffect>, snackbarHostState: SnackbarHostState, onConnectivityChanged: (Boolean) -> Unit) {
    ReportConnectivityEffect(onConnectivityChanged)
    ReportMessageEffect(effects, snackbarHostState)
}
