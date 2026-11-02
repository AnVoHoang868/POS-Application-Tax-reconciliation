package com.pos.tax.reconciliation.ui.feature.returns.list

import com.pos.tax.reconciliation.domain.model.returns.ReturnStatus

sealed interface ReturnListUiEvent {
    data object OnScreenResumed : ReturnListUiEvent
    data object OnRefresh : ReturnListUiEvent
    data class OnStatusSelected(val status: ReturnStatus?) : ReturnListUiEvent
    data object OnLoadMore : ReturnListUiEvent
}
