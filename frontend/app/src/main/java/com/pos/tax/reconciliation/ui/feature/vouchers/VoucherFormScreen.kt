package com.pos.tax.reconciliation.ui.feature.vouchers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Percent
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.DiscountType
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDateField
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherTicket
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherTicketData
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.asText
import kotlinx.coroutines.launch

/** Form thêm/sửa voucher: màn riêng, mở từ danh sách voucher. */
@Composable
fun VoucherFormScreen(
    viewModel: VoucherFormViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is VoucherFormUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                VoucherFormUiEffect.Saved -> onNavigateBack()
            }
        }
    }

    VoucherFormContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoucherFormContent(
    uiState: VoucherFormUiState,
    onEvent: (VoucherFormUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val title = if (uiState.isEdit) R.string.m4_voucher_form_edit_title else R.string.m4_voucher_form_add_title
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back))
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            if (!uiState.isLoading && uiState.loadError == null && uiState.canWrite) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.m4_voucher_btn_save),
                        onClick = { onEvent(VoucherFormUiEvent.OnSubmit) },
                        enabled = uiState.canSubmit,
                        loading = uiState.isSaving
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(VoucherFormUiEvent.OnRetryLoad) }
                )
                !uiState.canWrite -> ErrorState(
                    message = stringResource(R.string.m4_customer_no_permission),
                    retryLabel = stringResource(R.string.m1_back),
                    onRetry = onNavigateBack
                )
                else -> FormBody(uiState, onEvent)
            }
        }
    }
}

@Composable
private fun FormBody(uiState: VoucherFormUiState, onEvent: (VoucherFormUiEvent) -> Unit) {
    val busy = uiState.isSaving
    val percent = uiState.discountType == DiscountType.PERCENT
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Xem trước thẻ voucher, đổi theo từng ô đang nhập.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.entrance()) {
            Text(
                stringResource(R.string.m4_voucher_preview_title),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp)
            )
            VoucherTicket(data = previewOf(uiState))
        }

        if (uiState.isLocked) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = SemanticWarning.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(Icons.Default.Lock, null, tint = SemanticWarning, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.m4_voucher_locked_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        AppSectionCard(
            title = stringResource(R.string.m4_voucher_section_basic),
            icon = Icons.Default.ConfirmationNumber,
            modifier = Modifier.entrance(delayMillis = 40)
        ) {
            AppTextField(
                value = uiState.code,
                onValueChange = { onEvent(VoucherFormUiEvent.OnCodeChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_code),
                leadingIcon = Icons.Default.ConfirmationNumber,
                helper = stringResource(R.string.m4_voucher_field_code_hint),
                error = uiState.errors.code.asText(),
                maxLength = VOUCHER_CODE_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Characters,
                enabled = !busy && !uiState.isLocked
            )
            AppTextField(
                value = uiState.name,
                onValueChange = { onEvent(VoucherFormUiEvent.OnNameChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_name),
                helper = stringResource(R.string.m1_field_optional),
                maxLength = VOUCHER_NAME_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Sentences,
                enabled = !busy
            )
        }

        AppSectionCard(
            title = stringResource(R.string.m4_voucher_section_discount),
            icon = Icons.Default.Percent,
            modifier = Modifier.entrance(delayMillis = 80)
        ) {
            AppSegmentedControl(
                options = listOf(
                    DiscountType.PERCENT to stringResource(R.string.m4_voucher_type_percent),
                    DiscountType.FIXED_AMOUNT to stringResource(R.string.m4_voucher_type_fixed)
                ),
                selected = uiState.discountType,
                onSelect = { onEvent(VoucherFormUiEvent.OnTypeChanged(it)) },
                enabled = !busy && !uiState.isLocked
            )
            AppTextField(
                value = uiState.value,
                onValueChange = { onEvent(VoucherFormUiEvent.OnValueChanged(it)) },
                label = stringResource(if (percent) R.string.m4_voucher_field_value_percent else R.string.m4_voucher_field_value_fixed),
                error = uiState.errors.value.asText(),
                suffixText = stringResource(if (percent) R.string.m4_suffix_percent else R.string.m2_currency_suffix),
                thousandsSeparator = !percent,
                keyboardType = KeyboardType.Number,
                maxLength = if (percent) VOUCHER_PERCENT_MAX_LENGTH else VOUCHER_MONEY_MAX_LENGTH,
                enabled = !busy
            )
            AnimatedVisibility(visible = percent) {
                AppTextField(
                    value = uiState.maxDiscount,
                    onValueChange = { onEvent(VoucherFormUiEvent.OnMaxDiscountChanged(it)) },
                    label = stringResource(R.string.m4_voucher_field_max_discount),
                    helper = stringResource(R.string.m4_voucher_field_unlimited_hint),
                    suffixText = stringResource(R.string.m2_currency_suffix),
                    thousandsSeparator = true,
                    keyboardType = KeyboardType.Number,
                    maxLength = VOUCHER_MONEY_MAX_LENGTH,
                    enabled = !busy
                )
            }
        }

        AppSectionCard(
            title = stringResource(R.string.m4_voucher_section_conditions),
            icon = Icons.Default.Tune,
            modifier = Modifier.entrance(delayMillis = 120)
        ) {
            AppTextField(
                value = uiState.minOrder,
                onValueChange = { onEvent(VoucherFormUiEvent.OnMinOrderChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_min_order),
                helper = stringResource(R.string.m1_field_optional),
                suffixText = stringResource(R.string.m2_currency_suffix),
                thousandsSeparator = true,
                keyboardType = KeyboardType.Number,
                maxLength = VOUCHER_MONEY_MAX_LENGTH,
                enabled = !busy
            )
            AppTextField(
                value = uiState.usageLimit,
                onValueChange = { onEvent(VoucherFormUiEvent.OnUsageLimitChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_usage_limit),
                helper = stringResource(R.string.m4_voucher_field_unlimited_hint),
                error = uiState.errors.usageLimit.asText(),
                keyboardType = KeyboardType.Number,
                maxLength = VOUCHER_LIMIT_MAX_LENGTH,
                enabled = !busy
            )
            AppTextField(
                value = uiState.perCustomerLimit,
                onValueChange = { onEvent(VoucherFormUiEvent.OnPerCustomerChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_per_customer),
                helper = stringResource(R.string.m4_voucher_field_unlimited_hint),
                error = uiState.errors.perCustomerLimit.asText(),
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                maxLength = VOUCHER_LIMIT_MAX_LENGTH,
                enabled = !busy
            )
        }

        AppSectionCard(
            title = stringResource(R.string.m4_voucher_section_period),
            icon = Icons.Default.DateRange,
            modifier = Modifier.entrance(delayMillis = 160)
        ) {
            AppDateField(
                pickMillis = uiState.startPick,
                onPicked = { onEvent(VoucherFormUiEvent.OnStartDateChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_start),
                error = uiState.errors.startDate.asText(),
                enabled = !busy
            )
            AppDateField(
                pickMillis = uiState.endPick,
                onPicked = { onEvent(VoucherFormUiEvent.OnEndDateChanged(it)) },
                label = stringResource(R.string.m4_voucher_field_end),
                error = uiState.errors.endDate.asText(),
                enabled = !busy
            )
        }
    }
}

/** Dựng nội dung thẻ xem trước từ các ô đang nhập (chưa hợp lệ cũng hiện được). */
@Composable
private fun previewOf(s: VoucherFormUiState): VoucherTicketData {
    val percent = s.discountType == DiscountType.PERCENT
    val value = s.value.toLongOrNull() ?: 0L
    val details = buildList {
        s.maxDiscount.toLongOrNull()?.takeIf { percent && it > 0 }?.let {
            add(stringResource(R.string.m4_voucher_max_discount, CurrencyFormatter.formatVnd(it)))
        }
        s.minOrder.toLongOrNull()?.takeIf { it > 0 }?.let {
            add(stringResource(R.string.m4_voucher_min_order, CurrencyFormatter.formatVnd(it)))
        }
        s.perCustomerLimit.toIntOrNull()?.let { add(stringResource(R.string.m4_voucher_per_customer, it)) }
    }
    val start = IsoDate.formatPickerDate(s.startPick)
    val end = IsoDate.formatPickerDate(s.endPick)
    return VoucherTicketData(
        stubText = if (percent) "$value%" else compactVnd(value),
        code = s.code.ifBlank { stringResource(R.string.m4_voucher_preview_code_placeholder) },
        name = s.name.trim().ifEmpty { null },
        details = details,
        usageText = s.usageLimit.toIntOrNull()?.let { stringResource(R.string.m4_voucher_usage, 0, it) }
            ?: stringResource(R.string.m4_voucher_unlimited),
        usageProgress = null,
        period = if (start.isNotEmpty() && end.isNotEmpty()) stringResource(R.string.m4_voucher_period, start, end) else null,
        statusLabel = stringResource(R.string.m4_voucher_status_active),
        statusTone = ChipTone.Success,
        dimmed = s.code.isBlank()
    )
}
