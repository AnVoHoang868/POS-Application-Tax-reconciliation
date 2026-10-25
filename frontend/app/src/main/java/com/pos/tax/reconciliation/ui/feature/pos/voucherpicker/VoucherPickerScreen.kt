package com.pos.tax.reconciliation.ui.feature.pos.voucherpicker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.voucher.AvailableVoucher
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.pos.voucherpicker.components.AvailableVoucherCard
import com.pos.tax.reconciliation.ui.feature.vouchers.components.VoucherCodeField
import kotlinx.coroutines.launch

private const val ENTRANCE_ITEMS = 8

/** Màn chọn voucher cho giỏ hiện tại: chạm thẻ để áp dụng, hoặc nhập mã khác ở cuối màn. */
@Composable
fun VoucherPickerScreen(
    viewModel: VoucherPickerViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                VoucherPickerUiEffect.Applied -> onNavigateBack()
                is VoucherPickerUiEffect.ShowMessage -> launch { snackbarHostState.show(resources.getString(effect.id)) }
                is VoucherPickerUiEffect.ShowToast -> launch { snackbarHostState.show(effect.message) }
            }
        }
    }

    VoucherPickerContent(uiState, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

private suspend fun SnackbarHostState.show(message: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(message)
}

@Composable
private fun VoucherPickerContent(
    uiState: VoucherPickerUiState,
    onEvent: (VoucherPickerUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        // Màn có thanh nhập mã riêng ở đáy nên tự lo phần chừa thanh điều hướng hệ thống.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.pos_voucher_picker_title),
                    onBack = onNavigateBack,
                    subtitle = stringResource(R.string.pos_voucher_picker_subtitle, CurrencyFormatter.formatVnd(uiState.orderAmount)),
                    bottomPadding = 12.dp
                )
            }
        },
        bottomBar = {
            AppBottomActionBar {
                Text(
                    text = stringResource(R.string.pos_voucher_picker_other_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                VoucherCodeField(
                    state = uiState.manual,
                    onCodeChange = { onEvent(VoucherPickerUiEvent.OnManualCodeChange(it)) },
                    onApply = { onEvent(VoucherPickerUiEvent.OnManualApply) },
                    onRemove = {},
                    enabled = uiState.applyingCode == null
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(VoucherPickerUiEvent.OnRetry) }
                )
                uiState.vouchers.isEmpty() -> EmptyState(
                    icon = Icons.Default.LocalOffer,
                    title = stringResource(R.string.pos_voucher_picker_empty_title),
                    message = stringResource(R.string.pos_voucher_picker_empty_message)
                )
                else -> VoucherSections(uiState, onEvent)
            }
        }
    }
}

@Composable
private fun VoucherSections(uiState: VoucherPickerUiState, onEvent: (VoucherPickerUiEvent) -> Unit) {
    val usable = uiState.usable
    val locked = uiState.locked
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (usable.isNotEmpty()) {
            item(key = "usable_header") { SectionHeader(stringResource(R.string.pos_voucher_picker_usable, usable.size)) }
            itemsIndexed(usable, key = { _, v -> v.id }) { index, voucher ->
                VoucherRow(voucher, uiState, onEvent, position = index)
            }
        }
        if (locked.isNotEmpty()) {
            item(key = "locked_header") { SectionHeader(stringResource(R.string.pos_voucher_picker_locked, locked.size)) }
            itemsIndexed(locked, key = { _, v -> v.id }) { index, voucher ->
                VoucherRow(voucher, uiState, onEvent, position = usable.size + index)
            }
        }
    }
}

@Composable
private fun VoucherRow(
    voucher: AvailableVoucher,
    uiState: VoucherPickerUiState,
    onEvent: (VoucherPickerUiEvent) -> Unit,
    position: Int
) {
    // Chỉ các thẻ đầu tiên có hiệu ứng xuất hiện, tránh nhấp nháy khi cuộn.
    val entrance = if (position < ENTRANCE_ITEMS) Modifier.entrance(delayMillis = position * 40) else Modifier
    AvailableVoucherCard(
        voucher = voucher,
        isCurrent = voucher.code == uiState.currentCode,
        isApplying = voucher.code == uiState.applyingCode,
        enabled = !uiState.isBusy,
        onClick = { onEvent(VoucherPickerUiEvent.OnVoucherClick(voucher)) },
        modifier = entrance
    )
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}
