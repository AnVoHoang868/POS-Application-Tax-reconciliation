package com.pos.tax.reconciliation.ui.feature.imports.form.picker

import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportNoticeBox
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportNoticeTone
import com.pos.tax.reconciliation.ui.feature.imports.components.ImportPriceReference
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportDateOnly
import com.pos.tax.reconciliation.ui.feature.imports.components.formatImportQuantity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import com.pos.tax.reconciliation.ui.feature.products.components.ProductThumb
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppDateField
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_BATCH_CODE_MAX_LENGTH
import com.pos.tax.reconciliation.ui.feature.imports.IMPORT_MONEY_MAX_DIGITS
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportDates
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportFormLine
import com.pos.tax.reconciliation.ui.feature.imports.form.ImportLineRules

/**
 * Nhập số lượng, đơn giá nhập (không điền sẵn: máy chủ ẩn giá nhập với vai trò thấp và giá đổi theo từng lần nhập)
 * và, với hàng theo dõi hạn dùng, số lô cùng hạn dùng.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LineEditorSheet(
    draft: ImportFormLine,
    isEdit: Boolean,
    otherLines: List<ImportFormLine>,
    onDismiss: () -> Unit,
    onConfirm: (ImportFormLine) -> Unit,
    onRemove: () -> Unit
) {
    var quantity by rememberSaveable(draft.key) {
        mutableStateOf(if (isEdit) formatPlain(draft.quantity) else "1")
    }
    var price by rememberSaveable(draft.key) { mutableStateOf(if (isEdit) draft.unitPrice.toString() else "") }
    var batch by rememberSaveable(draft.key) { mutableStateOf(draft.batchCode.orEmpty()) }
    var expiry by rememberSaveable(draft.key) { mutableStateOf(ImportDates.fromIsoDate(draft.expiryDate)) }
    var touchedQuantity by rememberSaveable(draft.key) { mutableStateOf(false) }
    var touchedPrice by rememberSaveable(draft.key) { mutableStateOf(false) }
    var touchedBatch by rememberSaveable(draft.key) { mutableStateOf(false) }

    val errors = ImportLineRules.validate(quantity, price, draft.trackExpiry, batch, expiry)
    val parsedQty = ImportLineRules.parseQuantity(quantity)
    val parsedPrice = ImportLineRules.parsePrice(price)
    val expiryIso = expiry?.let { ImportDates.toIsoDate(it) }
    val conflict = if (draft.trackExpiry) {
        ImportLineRules.batchConflict(otherLines, draft.productId, batch, expiryIso)
    } else null
    val notBelowSelling = ImportLineRules.isPriceNotBelowSelling(parsedPrice, draft.sellingPrice)
    val preview = if (parsedQty != null && parsedPrice != null) {
        draft.copy(quantity = parsedQty, unitPrice = parsedPrice).amount
    } else 0L

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.clearFocusOnTapOutside().padding(horizontal = 16.dp).imePadding().verticalScroll(rememberScrollState())
        ) {
            Text(
                stringResource(if (isEdit) R.string.m3i_line_edit_title else R.string.m3i_line_add_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                ProductThumb(draft.imageUrl, draft.productName, Modifier.size(52.dp), cornerRadius = 13.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        draft.productName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = draft.stockQuantity?.let {
                            stringResource(R.string.m3i_line_sku_stock, draft.sku, formatImportQuantity(it))
                        } ?: draft.sku,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            ImportPriceReference(draft.lastPurchasePrice, draft.averageCost, draft.sellingPrice)
            QuantityStepperField(
                value = quantity,
                onValueChange = { quantity = it; touchedQuantity = true },
                error = errors.quantity?.takeIf { touchedQuantity }?.let { stringResource(it) }
            )
            AppTextField(
                value = price,
                onValueChange = { price = ImportLineRules.sanitizeMoney(it); touchedPrice = true },
                label = stringResource(R.string.m3i_field_unit_price),
                leadingIcon = Icons.Default.Payments,
                error = errors.price?.takeIf { touchedPrice }?.let { stringResource(it) },
                keyboardType = KeyboardType.Number,
                imeAction = if (draft.trackExpiry) ImeAction.Next else ImeAction.Done,
                maxLength = IMPORT_MONEY_MAX_DIGITS,
                suffixText = stringResource(R.string.m3i_currency_symbol),
                thousandsSeparator = true
            )
            if (notBelowSelling) {
                ImportNoticeBox(
                    stringResource(
                        R.string.m3i_line_warn_not_below,
                        CurrencyFormatter.formatVnd(requireNotNull(parsedPrice)),
                        CurrencyFormatter.formatVnd(requireNotNull(draft.sellingPrice))
                    ),
                    ImportNoticeTone.Warning
                )
            } else if (parsedPrice == 0L) {
                ImportNoticeBox(stringResource(R.string.m3i_line_warn_zero), ImportNoticeTone.Warning)
            } else {
                ImportNoticeBox(stringResource(R.string.m3i_line_price_notice), ImportNoticeTone.Info)
            }
            if (draft.trackExpiry) {
                AppTextField(
                    value = batch,
                    onValueChange = { batch = it; touchedBatch = true },
                    label = stringResource(R.string.m3i_field_batch),
                    leadingIcon = Icons.Default.Tag,
                    helper = stringResource(R.string.m3i_field_batch_hint),
                    error = errors.batch?.takeIf { touchedBatch }?.let { stringResource(it) },
                    maxLength = IMPORT_BATCH_CODE_MAX_LENGTH
                )
                AppDateField(
                    pickMillis = expiry,
                    onPicked = { expiry = it },
                    label = stringResource(R.string.m3i_field_expiry),
                    error = conflict?.let { stringResource(R.string.m3i_line_batch_conflict, formatImportDateOnly(it.expiryDate)) }
                        ?: errors.expiry?.takeIf { expiry != null }?.let { stringResource(it) }
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Text(
                    stringResource(R.string.m3i_line_amount),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    CurrencyFormatter.formatVnd(preview),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            AppPrimaryButton(
                text = stringResource(if (isEdit) R.string.m3i_line_update_btn else R.string.m3i_line_add_btn),
                enabled = !errors.hasError && conflict == null,
                onClick = {
                    onConfirm(
                        draft.copy(
                            quantity = requireNotNull(parsedQty),
                            unitPrice = requireNotNull(parsedPrice),
                            batchCode = batch.trim().takeIf { draft.trackExpiry && it.isNotEmpty() },
                            expiryDate = expiry?.takeIf { draft.trackExpiry }?.let { ImportDates.toIsoDate(it) }
                        )
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            if (isEdit) {
                TextButton(onClick = onRemove, modifier = Modifier.fillMaxWidth()) {
                    androidx.compose.material3.Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        stringResource(R.string.m3i_line_remove_btn),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.padding(bottom = 12.dp))
        }
    }
}

private fun formatPlain(quantity: Double): String =
    java.math.BigDecimal.valueOf(quantity).stripTrailingZeros().toPlainString()
