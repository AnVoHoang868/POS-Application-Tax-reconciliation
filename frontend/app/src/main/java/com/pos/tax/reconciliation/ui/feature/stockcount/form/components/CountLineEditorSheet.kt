package com.pos.tax.reconciliation.ui.feature.stockcount.form.components

import com.pos.tax.reconciliation.ui.feature.stockcount.components.AdjustmentIconTile
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.stockcount.form.CountLineEditor
import com.pos.tax.reconciliation.ui.feature.stockcount.form.CountQuantityRules
import com.pos.tax.reconciliation.ui.feature.stockcount.form.NewBatchRules
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppDateField
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside

/**
 * Bảng nhập số đếm của một sản phẩm. Sản phẩm theo dõi hạn dùng phải chọn lô trước; nút xác nhận chỉ bật
 * khi số đếm hợp lệ (và đã chọn lô nếu cần). Không hiển thị tồn hệ thống.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CountLineEditorSheet(
    editor: CountLineEditor,
    onBatchSelected: (String) -> Unit,
    onNewBatchToggled: (Boolean) -> Unit,
    onNewBatchCodeChanged: (String) -> Unit,
    onNewBatchExpiryPicked: (Long) -> Unit,
    onQuantityChanged: (String) -> Unit,
    onBatchesRetry: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .clearFocusOnTapOutside()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(
                    if (editor.isEdit) R.string.stockcount_editor_title_edit else R.string.stockcount_editor_title_add
                ),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AdjustmentIconTile(Icons.Default.Inventory2)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = editor.productName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (editor.sku.isNotBlank()) {
                        Text(
                            text = editor.sku,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (editor.trackExpiry) {
                BatchSection(
                    editor, onBatchSelected, onBatchesRetry, onNewBatchToggled, onNewBatchCodeChanged, onNewBatchExpiryPicked
                )
            }
            AppTextField(
                value = editor.quantityText,
                onValueChange = onQuantityChanged,
                label = stringResource(R.string.stockcount_editor_qty_label),
                placeholder = stringResource(R.string.stockcount_editor_qty_placeholder),
                error = editor.quantityErrorRes()?.let { stringResource(it) },
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Done,
                onImeAction = { if (editor.canConfirm) onConfirm() },
                maxLength = CountQuantityRules.MAX_INPUT_LENGTH,
                suffixText = editor.unit?.takeIf { it.isNotBlank() }
            )
            AppPrimaryButton(
                text = stringResource(
                    if (editor.isEdit) R.string.stockcount_editor_confirm_update else R.string.stockcount_editor_confirm_add
                ),
                onClick = onConfirm,
                enabled = editor.canConfirm
            )
        }
    }
}

@Composable
private fun BatchSection(
    editor: CountLineEditor,
    onBatchSelected: (String) -> Unit,
    onBatchesRetry: () -> Unit,
    onNewBatchToggled: (Boolean) -> Unit,
    onNewBatchCodeChanged: (String) -> Unit,
    onNewBatchExpiryPicked: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.stockcount_editor_batch_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        when {
            editor.isLoadingBatches -> Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
            editor.batchLoadError != null -> {
                Text(
                    text = editor.batchLoadError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = onBatchesRetry) { Text(stringResource(R.string.stockcount_retry)) }
            }
            editor.isNewBatch -> NewBatchFields(
                editor, onNewBatchToggled, onNewBatchCodeChanged, onNewBatchExpiryPicked
            )
            editor.batches.isEmpty() -> Text(
                text = stringResource(R.string.stockcount_editor_batch_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> {
                Column(Modifier.selectableGroup()) {
                    editor.batches.forEach { choice ->
                        key(choice.id) {
                            BatchChoiceRow(
                                choice = choice,
                                selected = choice.id == editor.selectedBatchId,
                                onClick = { onBatchSelected(choice.id) }
                            )
                        }
                    }
                }
                if (editor.selectedBatchId == null) {
                    Text(
                        text = stringResource(R.string.stockcount_error_batch_required),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (editor.allowNewBatch) {
                    TextButton(onClick = { onNewBatchToggled(true) }) {
                        Text(stringResource(R.string.stockcount_editor_new_batch_action))
                    }
                }
            }
        }
    }
}

/** Khai báo lô mới (mã lô và hạn dùng) cho phiếu tồn đầu kỳ; nếu đã có lô thì cho quay lại chọn lô. */
@Composable
private fun NewBatchFields(
    editor: CountLineEditor,
    onNewBatchToggled: (Boolean) -> Unit,
    onNewBatchCodeChanged: (String) -> Unit,
    onNewBatchExpiryPicked: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppTextField(
            value = editor.newBatchCode,
            onValueChange = onNewBatchCodeChanged,
            label = stringResource(R.string.stockcount_editor_new_batch_code),
            maxLength = NewBatchRules.CODE_MAX_LENGTH
        )
        AppDateField(
            pickMillis = editor.newBatchExpiryMillis,
            onPicked = onNewBatchExpiryPicked,
            label = stringResource(R.string.stockcount_editor_new_batch_expiry)
        )
        if (editor.batches.isNotEmpty()) {
            TextButton(onClick = { onNewBatchToggled(false) }) {
                Text(stringResource(R.string.stockcount_editor_existing_batch_action))
            }
        }
    }
}
