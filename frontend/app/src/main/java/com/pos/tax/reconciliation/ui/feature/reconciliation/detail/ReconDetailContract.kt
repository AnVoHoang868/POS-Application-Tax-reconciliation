package com.pos.tax.reconciliation.ui.feature.reconciliation.detail

import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseCategory
import com.pos.tax.reconciliation.domain.model.reconciliation.NonRevenueReason
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconDetail
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits
import com.pos.tax.reconciliation.ui.feature.reconciliation.ReconLoadError

/** Why a resolve call failed (by server `error.code`, never by message text). */
enum class ResolveError { AlreadyResolved, NotAllowed, Invalid, Network, Timeout, Generic }

/** Detail sheet of one bank line: the loaded detail plus the form of the chosen action. */
data class ReconDetailUiState(
    val id: String? = null,
    val isLoading: Boolean = false,
    val loadError: ReconLoadError? = null,
    val detail: ReconDetail? = null,
    val isOnline: Boolean = true,
    val isReadOnly: Boolean = false,
    /** The action whose form is open; null = the list of allowed actions. */
    val action: ResolutionAction? = null,
    val note: String = "",
    val paymentId: String? = null,
    val categoryId: String? = null,
    val reason: NonRevenueReason? = null,
    val categories: List<ExpenseCategory> = emptyList(),
    val categoriesLoading: Boolean = false,
    val categoriesError: Boolean = false,
    val showConfirm: Boolean = false,
    /** Set before the request starts and cleared when it ends: the confirm button is disabled meanwhile. */
    val submitting: Boolean = false,
    val submitError: ResolveError? = null
) {
    val noteLength: Int get() = note.trim().length
    val noteValid: Boolean get() = noteLength in 1..StatementLimits.NOTE_MAX

    /** Whether the choice needed by the action is made (payment, category, reason). */
    val selectionValid: Boolean
        get() = when (action) {
            ResolutionAction.MATCH_TO_PAYMENT -> paymentId != null
            ResolutionAction.RECORD_OTHER_INCOME -> categoryId != null
            ResolutionAction.CLASSIFY_NON_REVENUE -> reason != null
            ResolutionAction.REFUND_CUSTOMER, ResolutionAction.COLLECT_REMAINDER -> true
            null -> false
        }

    val canWrite: Boolean get() = isOnline && !isReadOnly
    val canSubmit: Boolean get() = detail != null && noteValid && selectionValid && canWrite && !submitting
}

sealed interface ReconDetailUiEvent {
    data class OnOpen(val id: String) : ReconDetailUiEvent
    data object OnRetry : ReconDetailUiEvent
    data class OnConnectivityChanged(val online: Boolean) : ReconDetailUiEvent
    data class OnSelectAction(val action: ResolutionAction?) : ReconDetailUiEvent
    data class OnNoteChanged(val text: String) : ReconDetailUiEvent
    data class OnPickPayment(val paymentId: String) : ReconDetailUiEvent
    data class OnPickCategory(val categoryId: String) : ReconDetailUiEvent
    data class OnPickReason(val reason: NonRevenueReason) : ReconDetailUiEvent
    data object OnRetryCategories : ReconDetailUiEvent
    data object OnSubmit : ReconDetailUiEvent
    data object OnConfirm : ReconDetailUiEvent
    data object OnDismissConfirm : ReconDetailUiEvent
}

sealed interface ReconDetailUiEffect {
    /** Resolved: the screen closes the sheet, reloads the lists and shows a message. */
    data object Resolved : ReconDetailUiEffect

    /** The line changed on the server (409/422): reload the lists, keep the sheet with the fresh detail. */
    data object Stale : ReconDetailUiEffect
}
