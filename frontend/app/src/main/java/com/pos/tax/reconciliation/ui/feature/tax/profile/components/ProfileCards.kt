package com.pos.tax.reconciliation.ui.feature.tax.profile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Discount
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceStatus
import com.pos.tax.reconciliation.domain.model.tax.PriorRevenueSource
import com.pos.tax.reconciliation.domain.model.tax.TaxProfile
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.SwitchRow
import com.pos.tax.reconciliation.ui.common.VnDateField
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.tax.components.RowEmphasis
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxEinvoiceChip
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxKeyValueRow
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxProfileStatusCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxScopeAlert
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxWarningGroup
import com.pos.tax.reconciliation.ui.feature.tax.profile.ProfileDraft
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileRules
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.profile.TaxProfileUiState
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Con trỏ của hai ô nhập chữ, để đưa về ô lỗi đầu tiên sau khi máy chủ từ chối. */
class ProfileFocus(val prior: FocusRequester = FocusRequester(), val location: FocusRequester = FocusRequester())

/**
 * Form hồ sơ, cuộn dọc: thẻ trạng thái phạm vi trước hết, rồi (nếu ngoài phạm vi) thẻ cảnh báo, các thẻ nhập và cảnh báo
 * của hồ sơ. Không còn thẻ chọn phương pháp hay tạm nộp (chỉ tính TNCN theo doanh thu).
 */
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
        TaxProfileStatusCard(profile.scope, profile.pitMethod)
        TaxScopeAlert(profile.scope)
        uiState.formErrorRes?.let { TaxAlertCard(ChipTone.Error, Icons.Default.Block, stringResource(it)) }
        PriorRevenueCard(uiState, profile, draft, focus, onEvent)
        BusinessCard(uiState, draft, focus, onEvent)
        ReductionCard(uiState.editable, draft, onEvent)
        EinvoiceCard(profile)
        // Cảnh báo của hồ sơ (PROFILE_MISSING, METHOD_CONFLICT...) đặt sau các thẻ nhập; trạng thái phạm vi đã ưu tiên ở trên.
        TaxWarningGroup(profile.warnings)
    }
}

/** Doanh thu năm trước: ô nhập số bạn nhập và hàng nổi "Hệ thống đang dùng" kèm chip nguồn. */
@Composable
private fun PriorRevenueCard(
    uiState: TaxProfileUiState,
    profile: TaxProfile,
    draft: ProfileDraft,
    focus: ProfileFocus,
    onEvent: (TaxProfileUiEvent) -> Unit
) {
    AppSectionCard(title = stringResource(R.string.m11_prof_prior_title), icon = Icons.Default.Payments, tonal = true) {
        AppTextField(
            value = draft.priorYearRevenue,
            onValueChange = { onEvent(TaxProfileUiEvent.OnPriorRevenueChanged(it)) },
            label = stringResource(R.string.m11_prof_prior_label_short),
            enabled = uiState.editable,
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
            maxLength = MoneyInput.MAX_DIGITS,
            thousandsSeparator = true,
            error = uiState.priorErrorRes?.let { stringResource(it) },
            helper = stringResource(R.string.m11_prof_prior_helper),
            modifier = Modifier.focusRequester(focus.prior).testTag("tax_profile_prior")
        )
        val (source, tone) = when (profile.priorYearRevenueSource) {
            PriorRevenueSource.DATA -> R.string.m11_prof_prior_src_data to ChipTone.Info
            PriorRevenueSource.MANUAL -> R.string.m11_prof_prior_src_manual to ChipTone.Neutral
            PriorRevenueSource.NONE -> R.string.m11_prof_prior_src_none to ChipTone.Neutral
        }
        val effective = profile.priorYearRevenueEffective?.let { MoneyInput.format(it) } ?: stringResource(R.string.m11_placeholder_none)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            Column(Modifier.weight(1f)) {
                TaxKeyValueRow(stringResource(R.string.m11_prof_prior_using), effective, emphasis = RowEmphasis.Strong, divider = false)
            }
        }
        profile.priorYearRevenueSystem?.let {
            TaxKeyValueRow(stringResource(R.string.m11_prof_prior_system), MoneyInput.format(it), divider = false)
        }
        AppStatusChip(stringResource(source), tone, accessible = true)
    }
}

@Composable
private fun BusinessCard(uiState: TaxProfileUiState, draft: ProfileDraft, focus: ProfileFocus, onEvent: (TaxProfileUiEvent) -> Unit) {
    AppSectionCard(title = stringResource(R.string.m11_prof_business_title), icon = Icons.Default.Store, tonal = true) {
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
            // Nút "Xóa ngày" căn phải, cao 48dp (không lệch trái dưới ô).
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = { onEvent(TaxProfileUiEvent.OnStartDateChanged(null)) },
                    modifier = Modifier.heightIn(min = PosSize.touch)
                ) { Text(stringResource(R.string.m11_prof_start_date_clear)) }
            }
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

/** Chỉ công tắc giảm 30% TNCN; công tắc giảm VAT 20% không hiện cho người dùng (cờ cấu hình backend đang tắt). */
@Composable
private fun ReductionCard(editable: Boolean, draft: ProfileDraft, onEvent: (TaxProfileUiEvent) -> Unit) {
    AppSectionCard(title = stringResource(R.string.m11_prof_reduction_title), icon = Icons.Default.Discount, tonal = true) {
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

/** Hóa đơn điện tử: chip và hạn trên một hàng; cần đăng ký thì hàng có nền cảnh báo. */
@Composable
private fun EinvoiceCard(profile: TaxProfile) {
    val pending = profile.einvoiceStatus == EinvoiceStatus.REQUIRED_PENDING_REGISTRATION
    val tone = statusTone(ChipTone.Warning)
    AppSectionCard(title = stringResource(R.string.m11_prof_einvoice_title), icon = Icons.Default.Receipt, tonal = true) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier.fillMaxWidth()
        ) {
            TaxEinvoiceChip(profile.einvoiceStatus)
            profile.einvoiceDeadline?.let {
                Text(
                    stringResource(R.string.m11_einvoice_deadline, it.toDisplay()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (pending) tone.onContainer else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
