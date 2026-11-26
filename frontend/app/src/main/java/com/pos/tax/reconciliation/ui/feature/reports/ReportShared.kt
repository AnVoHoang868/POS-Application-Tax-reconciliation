package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.apiCode
import com.pos.tax.reconciliation.core.security.PermissionChecker
import com.pos.tax.reconciliation.core.security.Permissions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// State pieces shared by the report overview and every report sub screen.

/** Why a section failed. Only the kind is kept; the server message is never shown raw. */
enum class ReportError { Network, Timeout, RangeInvalid, Entitlement, Permission, Generic }

private const val CODE_RANGE_TOO_LARGE = "REPORT_RANGE_TOO_LARGE"
private const val CODE_VALIDATION_FAILED = "VALIDATION_FAILED"
private const val CODE_ENTITLEMENT_REQUIRED = "ENTITLEMENT_REQUIRED"
private const val CODE_PERMISSION_DENIED = "PERMISSION_DENIED"

/** Maps a failure by `error.code`, never by the Vietnamese message. */
fun AppError.toReportError(): ReportError = when {
    this is AppError.Network && isTimeout -> ReportError.Timeout
    this is AppError.Network -> ReportError.Network
    else -> when (apiCode) {
        CODE_RANGE_TOO_LARGE, CODE_VALIDATION_FAILED -> ReportError.RangeInvalid
        CODE_ENTITLEMENT_REQUIRED -> ReportError.Entitlement
        CODE_PERMISSION_DENIED -> ReportError.Permission
        else -> ReportError.Generic
    }
}

/**
 * One block of data. [error] is only set while there is no data to show; a failed reload keeps [data] and the screen
 * tells the user with a snackbar instead.
 */
data class ReportSection<T>(val data: T? = null, val isLoading: Boolean = false, val error: ReportError? = null) {
    /** Nothing to show yet and nothing failed: the skeleton is on screen (or the load is about to start). */
    val isInitial: Boolean get() = data == null && error == null
    val isReloading: Boolean get() = isLoading && data != null
}

/**
 * Permission flags of a report screen. Before they are loaded the screen shows a spinner, so it never flashes
 * "no permission"; [canSeeProfit] (`product.write`) gates the profit ranking and column.
 */
data class ReportAccess(val loaded: Boolean = false, val canView: Boolean = false, val canSeeProfit: Boolean = false) {
    val noPermission: Boolean get() = loaded && !canView
}

fun PermissionChecker.reportAccess(): Flow<ReportAccess> = combine(loaded, permissions) { isLoaded, flags ->
    ReportAccess(isLoaded, Permissions.REPORT_VIEW in flags, Permissions.PRODUCT_WRITE in flags)
}

enum class ReportMessage { RefreshFailed }

/** The only one-shot effect of the report screens: a snackbar when a reload failed and old data stays on screen. */
sealed interface ReportsUiEffect {
    data class ShowMessage(val message: ReportMessage) : ReportsUiEffect
}
