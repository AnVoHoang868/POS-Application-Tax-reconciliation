package com.pos.tax.reconciliation.ui.feature.returns.detail

import androidx.annotation.StringRes

sealed interface ReturnDetailUiEffect {
    data class ShowMessage(val message: String) : ReturnDetailUiEffect
    data class ShowMessageRes(@StringRes val messageRes: Int) : ReturnDetailUiEffect
}
