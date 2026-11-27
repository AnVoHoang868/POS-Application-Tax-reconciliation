package com.pos.tax.reconciliation.ui.feature.reports

import androidx.lifecycle.SavedStateHandle
import com.pos.tax.reconciliation.core.security.PermissionChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What every report screen's state carries: the permission flags and whether the device is online. */
interface ReportScreenState<S> {
    val access: ReportAccess
    val isOnline: Boolean
    fun withAccess(access: ReportAccess): S
    fun withOnline(online: Boolean): S
}

/** A report screen that also has a period. */
interface PeriodReportState<S> : ReportScreenState<S> {
    val period: PeriodState
    fun withPeriod(period: PeriodState): S
}

/**
 * The start-up and connectivity rules shared by the report ViewModels. [start] (called last in the ViewModel's `init`,
 * so everything [onReady] touches exists) follows the permission flags: [onReady] runs once, the first time they are
 * loaded and include `report.view`. [onConnectivity] runs [onBackOnline] when the network returns after a loss.
 */
class ReportScreenCore<S : ReportScreenState<S>>(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<S>,
    private val permissionChecker: PermissionChecker,
    private val onReady: () -> Unit,
    private val onBackOnline: () -> Unit
) {
    var started = false
        private set

    fun start() {
        scope.launch {
            permissionChecker.reportAccess().collect { access ->
                state.update { it.withAccess(access) }
                if (access.loaded && access.canView && !started) {
                    started = true
                    onReady()
                }
            }
        }
    }

    fun onConnectivity(online: Boolean) {
        val was = state.value.isOnline
        state.update { it.withOnline(online) }
        if (online && !was && started) onBackOnline()
    }
}

/**
 * Applies a period [event] to the state. A changed range is saved (so it survives process death) and the function
 * returns true: the caller then forgets the old data and reloads. Opening or closing the dialog, or a refused range,
 * returns false.
 */
fun <S : PeriodReportState<S>> MutableStateFlow<S>.reducePeriod(event: PeriodEvent, saved: SavedStateHandle): Boolean {
    val before = value.period
    val after = before.reduce(event)
    update { it.withPeriod(after) }
    if (after.range == before.range) return false
    saved.savePeriod(after.range)
    return true
}
