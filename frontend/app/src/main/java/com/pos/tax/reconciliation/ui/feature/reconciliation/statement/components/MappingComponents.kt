package com.pos.tax.reconciliation.ui.feature.reconciliation.statement.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementAmountMode
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementColumnField
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementDateFormat
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementThousandSeparator
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.SwitchRow
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookSheet
import com.pos.tax.reconciliation.ui.feature.cashbook.components.ChoiceField
import com.pos.tax.reconciliation.ui.feature.cashbook.components.SheetOptionRow
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.ImportLabels
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.MappingDraft
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.MappingFieldError
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.MappingSaveStatus
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.MappingSheet
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportUiEvent
import com.pos.tax.reconciliation.ui.feature.reconciliation.statement.StatementImportUiState

/** Thẻ tóm tắt: tên tài khoản đã chọn và tên tệp (thiết kế M10 mục 3.2, mục 4). Tên tệp chỉ để hiển thị. */
@Composable
fun MappingSummaryCard(accountName: String, fileName: String, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = accountName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = fileName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Khung xương các ô chọn khi đang lấy gợi ý từ cấu hình đã lưu (thiết kế mục 3.2, trạng thái "Đang tải"). */
@Composable
fun MappingSkeleton(modifier: Modifier = Modifier) {
    SkeletonScope {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(5) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ShimmerBlock(Modifier.fillMaxWidth(0.4f).height(14.dp))
                    ShimmerBlock(Modifier.fillMaxWidth().height(56.dp))
                }
            }
        }
    }
}

/** Một ô chọn cột. Trùng cột với ô khác thì hiện lỗi `recon_map_err_duplicate_column` (chữ, không chỉ màu). */
@Composable
fun MappingFieldChoice(
    field: StatementColumnField,
    draft: MappingDraft,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val value = draft.labelOf(field)
    val required = draft.isRequired(field)
    val error = if (draft.fieldErrors[field] == MappingFieldError.DUPLICATE) {
        stringResource(R.string.recon_map_err_duplicate_column)
    } else {
        null
    }
    val helper = when {
        value == null && required -> stringResource(R.string.recon_map_err_required)
        else -> ImportLabels.mappingFieldHintRes(field)?.let { stringResource(it) }
    }
    ChoiceField(
        label = stringResource(ImportLabels.mappingFieldRes(field)),
        value = value,
        placeholder = stringResource(if (required) R.string.recon_map_placeholder else R.string.recon_map_none_option),
        onClick = onClick,
        modifier = modifier,
        error = error,
        enabled = enabled,
        helper = helper
    )
}

/** Ô chọn định dạng ngày giờ (bắt buộc; danh sách đóng theo máy chủ). */
@Composable
fun MappingDateFormatChoice(
    format: StatementDateFormat?,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ChoiceField(
        label = stringResource(R.string.recon_map_field_date_format),
        value = format?.let { stringResource(ImportLabels.dateFormatRes(it)) },
        placeholder = stringResource(R.string.recon_map_placeholder),
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        helper = stringResource(if (format == null) R.string.recon_map_err_required else R.string.recon_map_date_hint)
    )
}

/** Chọn cách ghi số tiền: ba dòng chọn một (mỗi dòng >= 56dp), vì nhãn dài không vừa điều khiển phân đoạn ở 375dp. */
@Composable
fun MappingAmountModeSelector(
    selected: StatementAmountMode,
    enabled: Boolean,
    onSelect: (StatementAmountMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.recon_map_field_amount_mode),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        AppSurfaceCard {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                StatementAmountMode.entries.forEach { mode ->
                    SheetOptionRow(
                        text = stringResource(ImportLabels.amountModeRes(mode)),
                        selected = mode == selected,
                        enabled = enabled,
                        onClick = { onSelect(mode) }
                    )
                }
            }
        }
    }
}

/** Dấu ngăn nghìn của số tiền: điều khiển phân đoạn hai mục. */
@Composable
fun MappingThousandSelector(
    selected: StatementThousandSeparator,
    enabled: Boolean,
    onSelect: (StatementThousandSeparator) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.recon_map_field_thousand),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        AppSegmentedControl(
            options = StatementThousandSeparator.entries.map { it to stringResource(ImportLabels.thousandRes(it)) },
            selected = selected,
            onSelect = onSelect,
            enabled = enabled
        )
    }
}

/** Công tắc "Lưu cách chọn này cho tài khoản <tên>" (mặc định bật, cả hàng chạm được). */
@Composable
fun MappingSaveSwitch(
    accountName: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    SwitchRow(
        title = stringResource(R.string.recon_map_save_switch, accountName),
        supporting = stringResource(R.string.recon_map_save_switch_hint),
        checked = checked,
        onCheckedChange = onCheckedChange,
        leadingIcon = Icons.Default.Save,
        modifier = modifier,
        enabled = enabled
    )
}

/**
 * Bảng đáy một lựa chọn. Chọn cột: chỉ hiện NHÃN cột lấy từ máy chủ, không có giá trị ô nào. Ô tùy chọn có thêm dòng "Không có".
 * Chọn định dạng ngày: danh sách đóng.
 */
@Composable
fun MappingSheetHost(
    sheet: MappingSheet?,
    draft: MappingDraft,
    onColumnSelected: (StatementColumnField, String?) -> Unit,
    onDateFormatSelected: (StatementDateFormat) -> Unit,
    onDismiss: () -> Unit
) {
    when (sheet) {
        null -> Unit
        is MappingSheet.Column -> CashbookSheet(
            title = stringResource(R.string.recon_map_sheet_title),
            onDismiss = onDismiss
        ) {
            if (!draft.isRequired(sheet.field)) {
                SheetOptionRow(
                    text = stringResource(R.string.recon_map_none_option),
                    selected = draft.labelOf(sheet.field) == null,
                    onClick = { onColumnSelected(sheet.field, null) }
                )
            }
            draft.headers.forEach { label ->
                SheetOptionRow(
                    text = label,
                    selected = draft.labelOf(sheet.field) == label,
                    onClick = { onColumnSelected(sheet.field, label) }
                )
            }
        }
        MappingSheet.DateFormat -> CashbookSheet(
            title = stringResource(R.string.recon_map_sheet_date_format_title),
            onDismiss = onDismiss
        ) {
            StatementDateFormat.entries.forEach { format ->
                SheetOptionRow(
                    text = stringResource(ImportLabels.dateFormatRes(format)),
                    selected = draft.dateFormat == format,
                    onClick = { onDateFormatSelected(format) }
                )
            }
        }
    }
}

/**
 * Thẻ ở màn xem trước khi bản xem trước dùng cột do người dùng chọn: trạng thái lưu cấu hình cột (đang lưu, đã lưu, lỗi kèm
 * "Thử lại") và nút "Chọn lại cột". Lỗi lưu chỉ hiện ở đây, không chặn xem trước hay ghi.
 */
@Composable
fun MappingUsedCard(
    state: StatementImportUiState,
    onEvent: (StatementImportUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val accountName = state.selectedAccount?.name.orEmpty()
    val mapping = state.mapping
    AppSurfaceCard(modifier = modifier) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.recon_prev_map_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            when (mapping.saveStatus) {
                MappingSaveStatus.SAVING -> Text(
                    text = stringResource(R.string.recon_prev_map_saving, accountName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                MappingSaveStatus.SAVED -> Text(
                    text = stringResource(R.string.recon_prev_map_saved, accountName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MappingSaveStatus.FAILED -> ReconErrorBlock(
                    message = stringResource(ImportLabels.saveFailureRes(mapping.saveFailure))
                ) {
                    if (state.canRetrySaveMapping) {
                        ReconOutlinedAction(
                            text = stringResource(R.string.recon_common_retry),
                            onClick = { onEvent(StatementImportUiEvent.OnRetrySaveMapping) }
                        )
                    }
                }
                MappingSaveStatus.IDLE -> Text(
                    text = stringResource(R.string.recon_prev_map_not_saved),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ReconOutlinedAction(
                text = stringResource(R.string.recon_prev_map_reselect),
                enabled = !state.committing,
                onClick = { onEvent(StatementImportUiEvent.OnMappingReselectClicked) }
            )
        }
    }
}
