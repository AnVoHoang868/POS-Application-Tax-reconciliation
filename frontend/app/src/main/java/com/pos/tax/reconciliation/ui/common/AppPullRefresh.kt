package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** The pull indicator stays at least this long, so a reload that finishes at once still shows feedback. */
private const val MIN_INDICATOR_MS = 600L

/**
 * Pull-down-to-refresh around a scrollable body. The indicator only shows for a pull by the user: it opens on the pull,
 * stays for [MIN_INDICATOR_MS] and until [isLoading] is false, so background reloads do not make it flash.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPullRefresh(
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    var pulled by rememberSaveable { mutableStateOf(false) }
    val loading by rememberUpdatedState(isLoading)
    LaunchedEffect(pulled) {
        if (pulled) {
            delay(MIN_INDICATOR_MS)
            snapshotFlow { loading }.first { !it }
            pulled = false
        }
    }
    PullToRefreshBox(
        isRefreshing = pulled,
        onRefresh = {
            pulled = true
            onRefresh()
        },
        modifier = modifier
    ) {
        Box { content() }
    }
}
