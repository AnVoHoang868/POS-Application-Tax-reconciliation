package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.pos.tax.reconciliation.domain.model.product.Product
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.asText
import com.pos.tax.reconciliation.ui.common.rememberSnackMessage
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MONEY_MAX_DIGITS
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip

private const val PRODUCT_NAME_MAX_LENGTH = 255

/** Tạo nhanh hàng hóa trong lúc lập phiếu nhập; tạo xong gọi [onCreated] để nhập số lượng và giá. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddProductSheet(
    onDismiss: () -> Unit,
    onCreated: (Product) -> Unit,
    viewModel: QuickAddProductViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val showMessage = rememberSnackMessage()
    LaunchedEffect(Unit) { viewModel.onEvent(QuickAddProductUiEvent.OnShown) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is QuickAddProductUiEffect.ShowToast -> showMessage(effect.message)
                is QuickAddProductUiEffect.Created -> onCreated(effect.product)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!uiState.isSaving) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.clearFocusOnTapOutside().padding(horizontal = 16.dp).imePadding().verticalScroll(rememberScrollState())
        ) {
            Text(
                stringResource(R.string.m3i_quick_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                stringResource(R.string.m3i_quick_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppTextField(
                value = uiState.name,
                onValueChange = { viewModel.onEvent(QuickAddProductUiEvent.OnNameChanged(it)) },
                label = stringResource(R.string.m3i_quick_name),
                leadingIcon = Icons.Default.Inventory2,
                error = uiState.nameError.asText(),
                maxLength = PRODUCT_NAME_MAX_LENGTH,
                capitalization = KeyboardCapitalization.Sentences,
                enabled = !uiState.isSaving
            )
            AppTextField(
                value = uiState.sellingPrice,
                onValueChange = { viewModel.onEvent(QuickAddProductUiEvent.OnPriceChanged(it)) },
                label = stringResource(R.string.m3i_quick_price),
                leadingIcon = Icons.Default.Payments,
                error = uiState.priceError.asText(),
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                maxLength = IMPORT_MONEY_MAX_DIGITS,
                suffixText = stringResource(R.string.m3i_currency_symbol),
                thousandsSeparator = true,
                enabled = !uiState.isSaving
            )
            if (uiState.categories.isNotEmpty()) {
                Text(
                    stringResource(R.string.m3i_quick_category),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                ) {
                    PillChip(
                        stringResource(R.string.m3i_quick_category_none),
                        uiState.categoryId == null,
                        { viewModel.onEvent(QuickAddProductUiEvent.OnCategorySelected(null)) }
                    )
                    uiState.categories.forEach { category ->
                        PillChip(
                            category.name,
                            uiState.categoryId == category.id,
                            { viewModel.onEvent(QuickAddProductUiEvent.OnCategorySelected(category.id)) }
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.m3i_quick_expiry), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.m3i_quick_expiry_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = uiState.trackExpiry,
                    onCheckedChange = { viewModel.onEvent(QuickAddProductUiEvent.OnTrackExpiryChanged(it)) },
                    enabled = !uiState.isSaving
                )
            }
            AppPrimaryButton(
                text = stringResource(R.string.m3i_quick_save),
                onClick = { viewModel.onEvent(QuickAddProductUiEvent.OnSubmit) },
                enabled = uiState.canSubmit,
                loading = uiState.isSaving,
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
            )
        }
    }
}
