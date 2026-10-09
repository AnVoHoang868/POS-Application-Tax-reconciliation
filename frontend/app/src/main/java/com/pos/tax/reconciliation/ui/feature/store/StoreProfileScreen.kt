package com.pos.tax.reconciliation.ui.feature.store

import androidx.compose.material3.CenterAlignedTopAppBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.layout.padding
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R

@Composable
fun StoreProfileScreen(
    viewModel: StoreProfileViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StoreProfileContent(
    state: StoreProfileUiState,
    onEvent: (StoreProfileUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.m1_store_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.m1_back))
                    }
                }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.isLoading -> LoadingState()
                state.loadError != null -> ErrorState(
                    message = state.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(StoreProfileUiEvent.OnRetry) }
                )
                else -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (!state.canEdit) {
                        Text(
                            stringResource(R.string.m1_store_readonly),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    val enabled = state.canEdit && !state.isSaving
                    AppTextField(
                        value = state.name,
                        onValueChange = { onEvent(StoreProfileUiEvent.OnNameChanged(it)) },
                        label = stringResource(R.string.m1_store_name),
                        error = state.nameError, maxLength = 255, enabled = enabled,
                        capitalization = KeyboardCapitalization.Words
                    )
                    AppTextField(
                        value = state.taxCode,
                        onValueChange = { onEvent(StoreProfileUiEvent.OnTaxCodeChanged(it)) },
                        label = stringResource(R.string.m1_store_tax_code),
                        maxLength = 50, enabled = enabled
                    )
                    AppTextField(
                        value = state.businessType,
                        onValueChange = { onEvent(StoreProfileUiEvent.OnBusinessTypeChanged(it)) },
                        label = stringResource(R.string.m1_store_business_type),
                        maxLength = 100, enabled = enabled
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(R.string.m1_store_filing_period),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = state.taxFilingPeriod == "MONTH", enabled = enabled,
                                onClick = { onEvent(StoreProfileUiEvent.OnFilingPeriodChanged("MONTH")) },
                                label = { Text(stringResource(R.string.m1_store_period_month)) }
                            )
                            FilterChip(
                                selected = state.taxFilingPeriod == "QUARTER", enabled = enabled,
                                onClick = { onEvent(StoreProfileUiEvent.OnFilingPeriodChanged("QUARTER")) },
                                label = { Text(stringResource(R.string.m1_store_period_quarter)) }
                            )
                        }
                    }
                    AppTextField(
                        value = state.phone,
                        onValueChange = { onEvent(StoreProfileUiEvent.OnPhoneChanged(it)) },
                        label = stringResource(R.string.m1_store_phone),
                        error = state.phoneError, keyboardType = KeyboardType.Phone, maxLength = 20, enabled = enabled
                    )
                    AppTextField(
                        value = state.email,
                        onValueChange = { onEvent(StoreProfileUiEvent.OnEmailChanged(it)) },
                        label = stringResource(R.string.m1_store_email),
                        error = state.emailError, keyboardType = KeyboardType.Email, maxLength = 255, enabled = enabled
                    )
                    AppTextField(
                        value = state.address,
                        onValueChange = { onEvent(StoreProfileUiEvent.OnAddressChanged(it)) },
                        label = stringResource(R.string.m1_store_address),
                        singleLine = false, maxLength = 500, enabled = enabled,
                        imeAction = ImeAction.Default
                    )
                    if (state.canEdit) {
                        AppPrimaryButton(
                            text = stringResource(R.string.m1_store_save),
                            onClick = { onEvent(StoreProfileUiEvent.OnSave) },
                            loading = state.isSaving
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
