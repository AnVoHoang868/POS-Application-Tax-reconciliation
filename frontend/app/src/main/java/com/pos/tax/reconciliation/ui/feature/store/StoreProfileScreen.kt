package com.pos.tax.reconciliation.ui.feature.store

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BusinessCenter
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppInfoRow
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.products.form.components.FormNote
import kotlinx.coroutines.launch

@Composable
fun StoreProfileScreen(
    viewModel: StoreProfileViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is StoreProfileUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
            }
        }
    }
    StoreProfileContent(state, viewModel::onEvent, onNavigateBack, snackbarHostState)
}

@Composable
private fun StoreProfileContent(
    state: StoreProfileUiState,
    onEvent: (StoreProfileUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val ready = !state.isLoading && state.loadError == null
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(
                        title = stringResource(R.string.m1_store_title),
                        onBack = onNavigateBack,
                        bottomPadding = if (ready) 72.dp else 16.dp
                    )
                }
                if (ready) {
                    // Biểu tượng cửa hàng đè lên mép dưới của đầu trang (một nửa trong, một nửa ngoài).
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val pull = 48.dp.roundToPx()
                                layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                    placeable.placeRelative(0, -pull)
                                }
                            }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(4.dp)
                                .size(92.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                        ) {
                            Icon(
                                Icons.Default.Store,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(42.dp)
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (ready && state.canEdit) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(R.string.m1_store_save),
                        onClick = { onEvent(StoreProfileUiEvent.OnSave) },
                        loading = state.isSaving
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading -> LoadingState()
                state.loadError != null -> ErrorState(
                    message = state.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(StoreProfileUiEvent.OnRetry) }
                )
                else -> StoreBody(state, onEvent)
            }
        }
    }
}

@Composable
private fun StoreBody(state: StoreProfileUiState, onEvent: (StoreProfileUiEvent) -> Unit) {
    val enabled = state.canEdit && !state.isSaving
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (state.name.isNotBlank()) {
            Text(
                text = state.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
        if (state.taxCode.isNotBlank()) {
            Text(
                text = stringResource(R.string.ui_store_tax_chip, state.taxCode),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        if (!state.canEdit) {
            FormNote(stringResource(R.string.m1_store_readonly), Icons.Default.Lock)
            ReadOnlyCards(state)
        } else {
            AppSectionCard(
                title = stringResource(R.string.ui_store_section_legal),
                icon = Icons.Default.Receipt,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppTextField(
                    value = state.name,
                    onValueChange = { onEvent(StoreProfileUiEvent.OnNameChanged(it)) },
                    label = stringResource(R.string.m1_store_name),
                    leadingIcon = Icons.Default.Store,
                    error = state.nameError, maxLength = 255, enabled = enabled,
                    capitalization = KeyboardCapitalization.Words
                )
                AppTextField(
                    value = state.taxCode,
                    onValueChange = { onEvent(StoreProfileUiEvent.OnTaxCodeChanged(it)) },
                    label = stringResource(R.string.m1_store_tax_code),
                    leadingIcon = Icons.Default.Tag,
                    maxLength = 50, enabled = enabled
                )
                AppTextField(
                    value = state.businessType,
                    onValueChange = { onEvent(StoreProfileUiEvent.OnBusinessTypeChanged(it)) },
                    label = stringResource(R.string.m1_store_business_type),
                    leadingIcon = Icons.Default.BusinessCenter,
                    maxLength = 100, enabled = enabled
                )
                FilingPeriodPicker(state.taxFilingPeriod, enabled) { onEvent(StoreProfileUiEvent.OnFilingPeriodChanged(it)) }
            }
            AppSectionCard(
                title = stringResource(R.string.ui_store_section_contact),
                icon = Icons.Default.Phone,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppTextField(
                    value = state.phone,
                    onValueChange = { onEvent(StoreProfileUiEvent.OnPhoneChanged(it)) },
                    label = stringResource(R.string.m1_store_phone),
                    leadingIcon = Icons.Default.Phone,
                    error = state.phoneError, keyboardType = KeyboardType.Phone, maxLength = 20, enabled = enabled
                )
                AppTextField(
                    value = state.email,
                    onValueChange = { onEvent(StoreProfileUiEvent.OnEmailChanged(it)) },
                    label = stringResource(R.string.m1_store_email),
                    leadingIcon = Icons.Default.Email,
                    error = state.emailError, keyboardType = KeyboardType.Email, maxLength = 255, enabled = enabled
                )
                AppTextField(
                    value = state.address,
                    onValueChange = { onEvent(StoreProfileUiEvent.OnAddressChanged(it)) },
                    label = stringResource(R.string.m1_store_address),
                    leadingIcon = Icons.Default.LocationOn,
                    singleLine = false, maxLength = 500, enabled = enabled,
                    imeAction = ImeAction.Default
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Kỳ kê khai thuế: hai ô chọn một, ô đang chọn viền teal có dấu tích. */
@Composable
private fun FilingPeriodPicker(selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.m1_store_filing_period),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            PeriodOption(
                title = stringResource(R.string.m1_store_period_month),
                sub = stringResource(R.string.ui_store_period_month_sub),
                selected = selected == "MONTH",
                enabled = enabled,
                onClick = { onSelect("MONTH") },
                modifier = Modifier.weight(1f)
            )
            PeriodOption(
                title = stringResource(R.string.m1_store_period_quarter),
                sub = stringResource(R.string.ui_store_period_quarter_sub),
                selected = selected == "QUARTER",
                enabled = enabled,
                onClick = { onSelect("QUARTER") },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PeriodOption(
    title: String,
    sub: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.5.dp, if (selected) primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .defaultMinSize(minHeight = 56.dp)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(20.dp).background(primary, CircleShape)
                ) {
                    Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** Chế độ chỉ xem (không có quyền sửa): cùng dữ liệu, trình bày thành các dòng thông tin. */
@Composable
private fun ReadOnlyCards(state: StoreProfileUiState) {
    val empty = stringResource(R.string.m4_customer_info_empty)
    val period = stringResource(
        if (state.taxFilingPeriod == "MONTH") R.string.m1_store_period_month else R.string.m1_store_period_quarter
    )
    AppSectionCard(
        title = stringResource(R.string.ui_store_section_legal),
        icon = Icons.Default.Receipt,
        modifier = Modifier.fillMaxWidth()
    ) {
        AppInfoRow(Icons.Default.Tag, stringResource(R.string.m1_store_tax_code), state.taxCode, placeholder = empty)
        AppInfoRow(Icons.Default.BusinessCenter, stringResource(R.string.m1_store_business_type), state.businessType, placeholder = empty)
        AppInfoRow(Icons.Default.CalendarMonth, stringResource(R.string.m1_store_filing_period), period)
    }
    AppSectionCard(
        title = stringResource(R.string.ui_store_section_contact),
        icon = Icons.Default.Phone,
        modifier = Modifier.fillMaxWidth()
    ) {
        AppInfoRow(Icons.Default.Phone, stringResource(R.string.m1_store_phone), state.phone, placeholder = empty)
        AppInfoRow(Icons.Default.Email, stringResource(R.string.m1_store_email), state.email, placeholder = empty)
        AppInfoRow(Icons.Default.LocationOn, stringResource(R.string.m1_store_address), state.address, placeholder = empty)
    }
}
