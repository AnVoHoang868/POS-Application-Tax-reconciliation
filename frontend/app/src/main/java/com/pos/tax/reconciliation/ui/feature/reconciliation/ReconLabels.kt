package com.pos.tax.reconciliation.ui.feature.reconciliation

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.NonRevenueReason
import com.pos.tax.reconciliation.domain.model.reconciliation.ReconResult
import com.pos.tax.reconciliation.domain.model.reconciliation.ResolutionAction
import com.pos.tax.reconciliation.ui.common.ChipTone

/** Chip label of a reconciliation result. */
@StringRes
fun resultLabelRes(result: ReconResult?): Int = when (result) {
    ReconResult.MATCHED -> R.string.m10_rec_result_matched
    ReconResult.MANUAL_CONFIRMED -> R.string.m10_rec_result_manual
    ReconResult.UNDERPAID -> R.string.m10_rec_result_underpaid
    ReconResult.OVERPAID -> R.string.m10_rec_result_overpaid
    ReconResult.UNMATCHED -> R.string.m10_rec_result_unmatched
    null -> R.string.m10_rec_result_unknown
}

/**
 * Chip tone of a result: matched = green, underpaid = yellow, overpaid = blue (the theme has no orange tone, D-6 in
 * the spec), unmatched = light red.
 */
fun resultTone(result: ReconResult?): ChipTone = when (result) {
    ReconResult.MATCHED, ReconResult.MANUAL_CONFIRMED -> ChipTone.Success
    ReconResult.UNDERPAID -> ChipTone.Warning
    ReconResult.OVERPAID -> ChipTone.Info
    ReconResult.UNMATCHED -> ChipTone.Error
    null -> ChipTone.Neutral
}

@StringRes
fun actionLabelRes(action: ResolutionAction): Int = when (action) {
    ResolutionAction.MATCH_TO_PAYMENT -> R.string.m10_rec_action_match
    ResolutionAction.RECORD_OTHER_INCOME -> R.string.m10_rec_action_income
    ResolutionAction.REFUND_CUSTOMER -> R.string.m10_rec_action_refund
    ResolutionAction.COLLECT_REMAINDER -> R.string.m10_rec_action_collect
    ResolutionAction.CLASSIFY_NON_REVENUE -> R.string.m10_rec_action_nonrevenue
}

@StringRes
fun actionHintRes(action: ResolutionAction): Int = when (action) {
    ResolutionAction.MATCH_TO_PAYMENT -> R.string.m10_rec_action_match_hint
    ResolutionAction.RECORD_OTHER_INCOME -> R.string.m10_rec_action_income_hint
    ResolutionAction.REFUND_CUSTOMER -> R.string.m10_rec_action_refund_hint
    ResolutionAction.COLLECT_REMAINDER -> R.string.m10_rec_action_collect_hint
    ResolutionAction.CLASSIFY_NON_REVENUE -> R.string.m10_rec_action_nonrevenue_hint
}

@StringRes
fun reasonLabelRes(reason: NonRevenueReason): Int = when (reason) {
    NonRevenueReason.OWNER_CAPITAL -> R.string.m10_rec_reason_owner_capital
    NonRevenueReason.LOAN -> R.string.m10_rec_reason_loan
    NonRevenueReason.INTERNAL_TRANSFER -> R.string.m10_rec_reason_internal
    NonRevenueReason.SUPPLIER_REFUND -> R.string.m10_rec_reason_supplier_refund
    NonRevenueReason.ALREADY_RECORDED -> R.string.m10_rec_reason_already_recorded
    NonRevenueReason.OTHER -> R.string.m10_rec_reason_other
}

@StringRes
fun loadErrorRes(error: ReconLoadError): Int = when (error) {
    ReconLoadError.Network -> R.string.m10_rec_error_network
    ReconLoadError.Timeout -> R.string.m10_rec_error_timeout
    ReconLoadError.Generic -> R.string.m10_rec_error_generic
}
