package com.pos.tax.reconciliation.ui.feature.products.form

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.filled.Layers
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppHero
import androidx.compose.material.icons.filled.Category
import com.pos.tax.reconciliation.ui.common.AppDialog
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material.icons.filled.Info
import com.pos.tax.reconciliation.ui.feature.products.form.components.FormNote
import com.pos.tax.reconciliation.ui.feature.products.formatQuantity
import com.pos.tax.reconciliation.ui.common.DialogMessage
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.FilledTonalIconButton
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.product.ProductType
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.products.TaxGroups
import com.pos.tax.reconciliation.ui.feature.products.form.components.ImagesRow
import com.pos.tax.reconciliation.ui.feature.products.form.components.PickerField
import com.pos.tax.reconciliation.ui.feature.products.form.components.SectionCard
import com.pos.tax.reconciliation.ui.feature.products.form.components.SwitchRow
import com.pos.tax.reconciliation.ui.feature.products.form.components.TypeSelector
import com.pos.tax.reconciliation.ui.feature.products.labelRes
import com.pos.tax.reconciliation.ui.feature.products.taxGroupLabelRes
import kotlinx.coroutines.launch

@Composable
fun ProductFormScreen(
    viewModel: ProductFormViewModel = hiltViewModel(),
    scannedBarcode: String? = null,
    onScannedConsumed: () -> Unit = {},
    onNavigateBack: () -> Unit,
    onScanBarcode: () -> Unit,
    onSaved: (productId: String, openComboEditor: Boolean) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(scannedBarcode) {
        if (!scannedBarcode.isNullOrBlank()) {
            viewModel.onEvent(ProductFormUiEvent.OnBarcodeScanned(scannedBarcode))
            onScannedConsumed()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ProductFormUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                is ProductFormUiEffect.Saved -> onSaved(effect.productId, effect.openComboEditor)
            }
        }
    }

    ProductFormContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        newCaptureUri = viewModel::newCaptureUri,
        onNavigateBack = onNavigateBack,
        onScanBarcode = onScanBarcode,
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductFormContent(
    uiState: ProductFormUiState,
    onEvent: (ProductFormUiEvent) -> Unit,
    newCaptureUri: () -> Uri,
    onNavigateBack: () -> Unit,
    onScanBarcode: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(if (uiState.isEdit) R.string.m2_form_title_edit else R.string.m2_form_title_add),
                    onBack = onNavigateBack
                )
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                !uiState.canWrite -> EmptyState(Icons.Default.Lock, stringResource(R.string.m2_no_access))
                uiState.isLoading -> LoadingState()
                uiState.loadError != null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(ProductFormUiEvent.OnRetryLoad) }
                )
                else -> FormBody(uiState, onEvent, newCaptureUri, onScanBarcode)
            }
        }
    }

    uiState.newCategory?.let { draft ->
        AppDialog(
            title = stringResource(R.string.ux_cat_add_inline_title),
            icon = Icons.Default.Category,
            onDismiss = { onEvent(ProductFormUiEvent.OnDismissNewCategory) },
            confirmLabel = stringResource(R.string.common_save),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(ProductFormUiEvent.OnSubmitNewCategory) },
            loading = draft.isSaving
        ) {
            AppTextField(
                value = draft.name,
                onValueChange = { onEvent(ProductFormUiEvent.OnNewCategoryNameChanged(it)) },
                label = stringResource(R.string.m2_cat_name),
                error = draft.error,
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
                onImeAction = { onEvent(ProductFormUiEvent.OnSubmitNewCategory) },
                maxLength = 255
            )
        }
    }
}

@Composable
private fun FormBody(
    uiState: ProductFormUiState,
    onEvent: (ProductFormUiEvent) -> Unit,
    newCaptureUri: () -> Uri,
    onScanBarcode: () -> Unit
) {
    val busy = uiState.isSaving
    Column(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionCard(stringResource(R.string.m2_form_type), Icons.Default.Category) {
            TypeSelector(uiState, onEvent)
        }

        SectionCard(stringResource(R.string.m2_form_section_images), Icons.Default.PhotoLibrary) {
            ImagesRow(uiState, onEvent, newCaptureUri)
            Text(
                stringResource(R.string.m2_form_images_hint, MAX_PRODUCT_IMAGES),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard(stringResource(R.string.m2_form_section_basic), Icons.Default.Info) {
            AppTextField(
                value = uiState.name,
                onValueChange = { onEvent(ProductFormUiEvent.OnNameChanged(it)) },
                label = stringResource(R.string.m2_form_name),
                error = uiState.errors.name,
                capitalization = KeyboardCapitalization.Sentences,
                maxLength = 255,
                enabled = !busy
            )
            // Nút quét phải ngang đúng ô nhập: nhãn của AppTextField cao bằng dòng nhãn + 6dp đệm, nên đẩy nút xuống đúng chừng đó
            val labelOffset = with(androidx.compose.ui.platform.LocalDensity.current) {
                MaterialTheme.typography.labelMedium.lineHeight
                    .let { if (it.isSpecified) it else 16.sp }.toDp()
            } + 6.dp
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(
                    value = uiState.barcode,
                    onValueChange = { onEvent(ProductFormUiEvent.OnBarcodeChanged(it)) },
                    label = stringResource(R.string.m2_form_barcode),
                    error = uiState.errors.barcode,
                    helper = stringResource(R.string.m1_field_optional),
                    keyboardType = KeyboardType.Number,
                    maxLength = 50,
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                )
                FilledTonalIconButton(
                    onClick = onScanBarcode,
                    enabled = !busy,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.padding(top = labelOffset).size(56.dp)
                ) {
                    Icon(Icons.Default.QrCodeScanner, stringResource(R.string.m2_form_scan_barcode))
                }
            }
            AppTextField(
                value = uiState.unit,
                onValueChange = { onEvent(ProductFormUiEvent.OnUnitChanged(it)) },
                label = stringResource(R.string.m2_form_unit),
                helper = stringResource(R.string.m1_field_optional),
                maxLength = 30,
                enabled = !busy
            )
            PickerField(
                label = stringResource(R.string.m2_form_category),
                valueText = uiState.categories.firstOrNull { it.id == uiState.categoryId }?.name
                    ?: stringResource(R.string.m2_form_category_none),
                options = listOf<Pair<String?, String>>(null to stringResource(R.string.m2_form_category_none)) +
                    uiState.categories.map { it.id to it.name },
                onSelect = { onEvent(ProductFormUiEvent.OnCategoryChanged(it)) },
                enabled = !busy,
                footerLabel = stringResource(R.string.ux_cat_add_inline),
                onFooterClick = { onEvent(ProductFormUiEvent.OnAddCategoryClick) }
            )
        }

        SectionCard(stringResource(R.string.m2_form_section_price), Icons.Default.Sell) {
            AppTextField(
                value = uiState.sellingPrice,
                onValueChange = { onEvent(ProductFormUiEvent.OnSellingPriceChanged(it)) },
                label = stringResource(R.string.m2_form_selling_price),
                error = uiState.errors.sellingPrice,
                suffixText = stringResource(R.string.m2_currency_suffix),
                thousandsSeparator = true,
                keyboardType = KeyboardType.Number,
                maxLength = 12,
                enabled = !busy
            )
            if (uiState.isGoods) {
                AppTextField(
                    value = uiState.purchasePrice,
                    onValueChange = { onEvent(ProductFormUiEvent.OnPurchasePriceChanged(it)) },
                    label = stringResource(R.string.m2_form_purchase_price),
                    helper = stringResource(R.string.m2_form_purchase_price_hint),
                    error = uiState.errors.purchasePrice,
                    suffixText = stringResource(R.string.m2_currency_suffix),
                    thousandsSeparator = true,
                    keyboardType = KeyboardType.Number,
                    maxLength = 12,
                    enabled = !busy
                )
            }
            var showUnsupportedTax by remember { mutableStateOf(false) }
            PickerField(
                label = stringResource(R.string.m2_form_tax_group),
                valueText = stringResource(taxGroupLabelRes(uiState.taxCode)),
                options = TaxGroups.map { it.code to stringResource(it.labelRes) },
                onSelect = { code -> code?.let { onEvent(ProductFormUiEvent.OnTaxCodeChanged(it)) } },
                enabled = !busy,
                blockedKeys = TaxGroups.filter { !it.supported }.map { it.code }.toSet(),
                blockedBadge = stringResource(R.string.m2_tax_unsupported_badge),
                onBlockedClick = { showUnsupportedTax = true }
            )
            if (showUnsupportedTax) {
                AppDialog(
                    title = stringResource(R.string.m2_tax_unsupported_title),
                    icon = Icons.Default.Info,
                    centered = true,
                    onDismiss = { showUnsupportedTax = false },
                    confirmLabel = stringResource(R.string.m2_tax_unsupported_ok),
                    onConfirm = { showUnsupportedTax = false }
                ) {
                    DialogMessage(stringResource(R.string.m2_tax_unsupported_message), centered = true)
                }
            }
        }

        if (uiState.isGoods) {
            SectionCard(stringResource(R.string.m2_form_section_stock), Icons.Default.Inventory2) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                        .padding(12.dp)
                ) {
                    Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(
                        stringResource(R.string.m2_form_initial_stock_locked),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                AppTextField(
                    value = uiState.minStock,
                    onValueChange = { onEvent(ProductFormUiEvent.OnMinStockChanged(it)) },
                    label = stringResource(R.string.m2_form_min_stock),
                    helper = stringResource(R.string.m1_field_optional),
                    error = uiState.errors.minStock,
                    keyboardType = KeyboardType.Decimal,
                    maxLength = 12,
                    enabled = !busy
                )
            }
        }

        SectionCard(stringResource(R.string.m2_form_section_extra), Icons.Default.VerifiedUser) {
            if (uiState.isGoods) {
                SwitchRow(stringResource(R.string.m2_form_track_warranty), uiState.trackWarranty, !busy) {
                    onEvent(ProductFormUiEvent.OnTrackWarrantyChanged(it))
                }
                if (uiState.trackWarranty) {
                    AppTextField(
                        value = uiState.warrantyDays,
                        onValueChange = { onEvent(ProductFormUiEvent.OnWarrantyDaysChanged(it)) },
                        label = stringResource(R.string.m2_form_warranty_days),
                        error = uiState.errors.warrantyDays,
                        keyboardType = KeyboardType.Number,
                        maxLength = 4,
                        imeAction = ImeAction.Done,
                        enabled = !busy
                    )
                }
                // Backend chỉ cho bật theo dõi hạn dùng khi tồn kho bằng 0: khóa công tắc sớm kèm lý do thay vì báo lỗi lúc lưu.
                val expiryLocked = uiState.isEdit && !uiState.trackExpiry && uiState.stockQuantity != 0.0
                var confirmOffExpiry by remember { mutableStateOf(false) }
                SwitchRow(
                    label = stringResource(R.string.m2_form_track_expiry),
                    checked = uiState.trackExpiry,
                    enabled = !busy && !expiryLocked,
                    subtitle = stringResource(if (uiState.trackExpiry) R.string.prod_ui_expiry_sub_on else R.string.prod_ui_expiry_sub_off)
                ) { value ->
                    if (!value && uiState.hadTrackExpiry) confirmOffExpiry = true
                    else onEvent(ProductFormUiEvent.OnTrackExpiryChanged(value))
                }
                if (expiryLocked) {
                    FormNote(
                        text = stringResource(R.string.prod_ui_expiry_locked, formatQuantity(uiState.stockQuantity)),
                        icon = Icons.Default.Lock,
                        warning = true
                    )
                } else if (uiState.trackExpiry) {
                    FormNote(text = stringResource(R.string.prod_ui_expiry_note_on), icon = Icons.Default.Info)
                }
                if (confirmOffExpiry) {
                    AppDialog(
                        title = stringResource(R.string.prod_ui_expiry_off_title),
                        icon = Icons.Default.CalendarMonth,
                        centered = true,
                        onDismiss = { confirmOffExpiry = false },
                        confirmLabel = stringResource(R.string.prod_ui_expiry_off_confirm),
                        dismissLabel = stringResource(R.string.prod_ui_expiry_off_keep),
                        onConfirm = {
                            confirmOffExpiry = false
                            onEvent(ProductFormUiEvent.OnTrackExpiryChanged(false))
                        }
                    ) {
                        DialogMessage(stringResource(R.string.prod_ui_expiry_off_message), centered = true)
                    }
                }
            }
            SwitchRow(stringResource(R.string.m2_form_status), uiState.onSale, !busy, subtitle = stringResource(R.string.prod_ui_status_hint)) {
                onEvent(ProductFormUiEvent.OnOnSaleChanged(it))
            }
        }

        if (uiState.productType == ProductType.COMBO && !uiState.isEdit) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                    .padding(14.dp)
            ) {
                Icon(Icons.Default.Layers, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                Text(
                    stringResource(R.string.m2_form_combo_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Spacer(Modifier.height(8.dp))
    }
    AppBottomActionBar {
        AppPrimaryButton(
            text = stringResource(R.string.m2_form_save),
            onClick = { onEvent(ProductFormUiEvent.OnSubmit) },
            loading = uiState.isSaving
        )
    }
    }
}
