package com.pos.tax.reconciliation.ui.feature.tax.profile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Discount
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.tax.MethodSource
import com.pos.tax.reconciliation.domain.model.tax.PitMethod
import com.pos.tax.reconciliation.domain.model.tax.PriorRevenueSource
import com.pos.tax.reconciliation.domain.model.tax.ProvisionalMode
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.SheetOptionRow
import com.pos.tax.reconciliation.ui.common.SwitchRow
import com.pos.tax.reconciliation.ui.common.VnDateField
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxEinvoiceChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxWarningList
import com.pos.tax.reconciliation.ui.feature.tax.profile.ProfileDraft
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileRules
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileUiState
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Con trỏ của hai ô nhập chữ, để đưa về ô lỗi đầu tiên sau khi máy chủ từ chối. */
class ProfileFocus(val prior: FocusRequester = FocusRequester(), val location: FocusRequester = FocusRequester())

/** Toàn bộ các thẻ của form hồ sơ, cuộn dọc. */
@Composable
fun ProfileForm(
    uiState: TaxProfileUiState,
    profile: TaxProfile,
    draft: ProfileDraft,
    focus: ProfileFocus,
    onEvent: (TaxProfileUiEvent) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PosSpacing.l).testTag("tax_profile_form")
    ) {
        TaxWarningList(profile.warnings)
        MethodCard(uiState, profile, draft, onEvent)
        PriorRevenueCard(uiState, profile, draft, focus, onEvent)
        BusinessCard(uiState, draft, focus, onEvent)
        if (uiState.showProvisional) ProvisionalCard(uiState.editable, draft, onEvent)
        ReductionCard(uiState.editable, draft, onEvent)
        EinvoiceCard(profile)
    }
}

@Composable
private fun MethodCard(uiState: TaxProfileUiState, profile: TaxProfile, draft: ProfileDraft, onEvent: (TaxProfileUiEvent) -> Unit) {
    AppSectionCard(title = stringResource(R.string.m11_prof_method_title), icon = Icons.Default.Tune) {
        AppSegmentedControl(
            options = listOf(
                PitMethod.REVENUE_PERCENT to stringResource(R.string.m11_method_percent),
                PitMethod.PROFIT_BASED to stringResource(R.string.m11_method_profit)
            ),
            selected = draft.pitMethod,
            onSelect = { onEvent(TaxProfileUiEvent.OnMethodSelected(it)) },
            enabled = uiState.editable && !uiState.methodFixed && !uiState.isSaving,
            modifier = Modifier.testTag("tax_profile_method")
        )
        when {
            profile.methodSource == MethodSource.FORCED_OVER_3B -> {
                AppStatusChip(stringResource(R.string.m11_prof_method_forced), ChipTone.Warning)
                Text(stringResource(R.string.m11_prof_method_forced_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            uiState.methodFixed -> AppStatusChip(
                stringResource(R.string.m11_prof_method_locked, profile.methodLockedUntilYear ?: uiState.year),
                ChipTone.Info
            )
            else -> Text(
                stringResource(R.string.m11_prof_method_lock_note, uiState.year + 1),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        uiState.methodErrorRes?.let {
            Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun PriorRevenueCard(
    uiState: TaxProfileUiState,
    profile: TaxProfile,
    draft: ProfileDraft,
    focus: ProfileFocus,
    onEvent: (TaxProfileUiEvent) -> Unit
) {
    AppSectionCard(title = stringResource(R.string.m11_prof_prior_title), icon = Icons.Default.Payments) {
        AppTextField(
            value = draft.priorYearRevenue,
            onValueChange = { onEvent(TaxProfileUiEvent.OnPriorRevenueChanged(it)) },
            label = stringResource(R.string.m11_prof_prior_label),
            enabled = uiState.editable,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
            maxLength = MoneyInput.MAX_DIGITS,
            thousandsSeparator = true,
            error = uiState.priorErrorRes?.let { stringResource(it) },
            helper = stringResource(R.string.m11_prof_prior_helper),
            modifier = Modifier.focusRequester(focus.prior).testTag("tax_profile_prior")
        )
        val source = when (profile.priorYearRevenueSource) {
            PriorRevenueSource.DATA -> stringResource(R.string.m11_prof_prior_src_data)
            PriorRevenueSource.MANUAL -> stringResource(R.string.m11_prof_prior_src_manual)
            PriorRevenueSource.NONE -> stringResource(R.string.m11_prof_prior_src_none)
        }
        val effective = profile.priorYearRevenueEffective?.let { MoneyInput.format(it) } ?: stringResource(R.string.m11_placeholder_none)
        Text(
            stringResource(R.string.m11_prof_prior_effective, effective, source),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun BusinessCard(uiState: TaxProfileUiState, draft: ProfileDraft, focus: ProfileFocus, onEvent: (TaxProfileUiEvent) -> Unit) {
    AppSectionCard(title = stringResource(R.string.m11_prof_business_title), icon = Icons.Default.Store) {
        // Chỉ bộ chọn ngày, không gõ tay; cho chọn từ 2000 (khác mặc định 2020 của bộ chọn dùng chung).
        VnDateField(
            label = stringResource(R.string.m11_prof_start_date_label),
            value = draft.businessStartDate,
            minDate = TaxProfileRules.EARLIEST_START_DATE,
            maxDate = uiState.today,
            onPicked = { onEvent(TaxProfileUiEvent.OnStartDateChanged(it)) },
            error = uiState.startDateErrorRes?.let { stringResource(it) },
            minYear = TaxProfileRules.EARLIEST_START_DATE.year,
            enabled = uiState.editable,
            modifier = Modifier.testTag("tax_profile_start_date")
        )
        if (uiState.editable && draft.businessStartDate != null) {
            TextButton(
                onClick = { onEvent(TaxProfileUiEvent.OnStartDateChanged(null)) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) { Text(stringResource(R.string.m11_prof_start_date_clear)) }
        }
        AppTextField(
            value = draft.locationCode,
            onValueChange = { onEvent(TaxProfileUiEvent.OnLocationChanged(it)) },
            label = stringResource(R.string.m11_prof_location_label),
            enabled = uiState.editable,
            maxLength = TaxProfileRules.MAX_LOCATION_LENGTH,
            imeAction = ImeAction.Done,
            error = uiState.locationErrorRes?.let { stringResource(it) },
            modifier = Modifier.focusRequester(focus.location).testTag("tax_profile_location")
        )
    }
}

@Composable
private fun ProvisionalCard(editable: Boolean, draft: ProfileDraft, onEvent: (TaxProfileUiEvent) -> Unit) {
    AppSectionCard(title = stringResource(R.string.m11_prof_provisional_title), icon = Icons.Default.History) {
        listOf(
            ProvisionalMode.INDUSTRY_RATE_ON_REVENUE to R.string.m11_prof_prov_industry,
            ProvisionalMode.PROFIT_RATE_ON_REVENUE to R.string.m11_prof_prov_profit,
            ProvisionalMode.NONE to R.string.m11_prof_prov_none
        ).forEach { (mode, label) ->
            SheetOptionRow(
                text = stringResource(label),
                selected = draft.provisionalMode == mode,
                onClick = { onEvent(TaxProfileUiEvent.OnProvisionalModeSelected(mode)) },
                enabled = editable
            )
        }
        Text(
            stringResource(R.string.m11_prof_prov_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Chỉ công tắc giảm 30% TNCN; công tắc giảm VAT 20% không hiện cho người dùng (cờ cấu hình backend đang tắt). */
@Composable
private fun ReductionCard(editable: Boolean, draft: ProfileDraft, onEvent: (TaxProfileUiEvent) -> Unit) {
    AppSectionCard(title = stringResource(R.string.m11_prof_reduction_title), icon = Icons.Default.Discount) {
        SwitchRow(
            title = stringResource(R.string.m11_prof_pit_reduction),
            supporting = stringResource(R.string.m11_prof_pit_reduction_desc),
            checked = draft.pitReductionEnabled,
            onCheckedChange = { onEvent(TaxProfileUiEvent.OnPitReductionChanged(it)) },
            leadingIcon = Icons.Default.Discount,
            enabled = editable
        )
    }
}

@Composable
private fun EinvoiceCard(profile: TaxProfile) {
    AppSectionCard(title = stringResource(R.string.m11_prof_einvoice_title), icon = Icons.Default.Receipt) {
        TaxEinvoiceChip(profile.einvoiceStatus)
        profile.einvoiceDeadline?.let {
            Text(stringResource(R.string.m11_einvoice_deadline, it.toDisplay()), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
