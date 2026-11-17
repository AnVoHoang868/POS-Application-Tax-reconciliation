package com.pos.tax.reconciliation.ui.feature.tax.declarations.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.TaxPeriodType
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxYearChips
import com.pos.tax.reconciliation.ui.feature.tax.declarations.NewDeclarationAction
import com.pos.tax.reconciliation.ui.feature.tax.declarations.NewDeclarationError
import com.pos.tax.reconciliation.ui.feature.tax.declarations.NewDeclarationSheetState
import com.pos.tax.reconciliation.ui.feature.tax.declarations.SheetEvent
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Những gì bảng cần biết ngoài [NewDeclarationSheetState]: năm chọn được, quyền và mạng. */
data class NewDeclarationSheetEnv(
    val years: List<Int>,
    val canManage: Boolean,
    val writeEnabled: Boolean,
    val isOnline: Boolean
)

/** S3b: bảng "Lập tờ khai". Các nút nằm ngoài vùng cuộn nên luôn thấy được kể cả khi có lỗi. */
@Composable
fun NewDeclarationSheet(sheet: NewDeclarationSheetState, env: NewDeclarationSheetEnv, onEvent: (SheetEvent) -> Unit) {
    AppBottomSheet(
        title = stringResource(R.string.m11_new_title),
        onDismiss = { onEvent(SheetEvent.Dismiss) },
        footer = { SheetButtons(sheet, env, onEvent) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            SheetLabel(stringResource(R.string.m11_new_year))
            TaxYearChips(
                years = env.years,
                selected = sheet.year,
                onSelect = { onEvent(SheetEvent.YearSelected(it)) },
                horizontalPadding = 0.dp
            )
            SheetLabel(stringResource(R.string.m11_new_type))
            SheetTypeOptions(sheet, onEvent)
            if (sheet.type == TaxPeriodType.QUARTER) {
                SheetLabel(stringResource(R.string.m11_new_quarter))
                AppSegmentedControl(
                    options = (1..4).map { it to stringResource(R.string.m11_new_quarter_n, it) },
                    // 0 = chưa chọn quý nào: không ô nào được tô.
                    selected = sheet.quarter ?: 0,
                    onSelect = { onEvent(SheetEvent.QuarterSelected(it)) },
                    enabled = !sheet.isBusy
                )
            }
            sheet.error?.let { SheetError(it, onEvent) }
        }
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Ba loại tờ khai kèm điều kiện áp dụng. */
@Composable
private fun SheetTypeOptions(sheet: NewDeclarationSheetState, onEvent: (SheetEvent) -> Unit) {
    val options = listOf(
        Triple(TaxPeriodType.QUARTER, R.string.m11_new_type_quarter, null),
        Triple(TaxPeriodType.ANNUAL_NOTICE, R.string.m11_new_type_notice, R.string.m11_new_type_notice_desc),
        Triple(TaxPeriodType.ANNUAL_SETTLEMENT, R.string.m11_new_type_settlement, R.string.m11_new_type_settlement_desc)
    )
    options.forEach { (type, title, description) ->
        TypeOption(
            title = stringResource(title),
            description = description?.let { stringResource(it) },
            selected = sheet.type == type,
            enabled = !sheet.isBusy,
            onClick = { onEvent(SheetEvent.TypeSelected(type)) }
        )
    }
}

/** Hai nút: người quản lý có "Tạo bản nháp" + "Xem thử"; người chỉ xem chỉ có "Xem thử" (nút chính). */
@Composable
private fun ColumnScope.SheetButtons(sheet: NewDeclarationSheetState, env: NewDeclarationSheetEnv, onEvent: (SheetEvent) -> Unit) {
    val previewEnabled = sheet.isComplete && env.isOnline && !sheet.isBusy
    val previewText = stringResource(R.string.m11_new_btn_preview)
    if (env.canManage) {
        AppPrimaryButton(
            text = stringResource(R.string.m11_new_btn_create),
            onClick = { onEvent(SheetEvent.Create) },
            enabled = sheet.isComplete && env.writeEnabled && !sheet.isBusy,
            loading = sheet.action == NewDeclarationAction.Create,
            modifier = Modifier.fillMaxWidth()
        )
        AppOutlinedButton(text = previewText, onClick = { onEvent(SheetEvent.Preview) }, enabled = previewEnabled, modifier = Modifier.fillMaxWidth())
    } else {
        AppPrimaryButton(text = previewText, onClick = { onEvent(SheetEvent.Preview) }, enabled = previewEnabled, modifier = Modifier.fillMaxWidth())
    }
}

/** Thẻ chọn loại tờ khai: cao tối thiểu 56dp, có nút chọn tròn và mô tả điều kiện áp dụng. */
@Composable
private fun TypeOption(title: String, description: String?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = RoundedCornerShape(PosRadius.field),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border),
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = PosSpacing.s, vertical = 6.dp)) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(PosSpacing.s))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                if (description != null) {
                    Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Lỗi ngay dưới nhóm chọn loại, kèm nút hành động nếu có. */
@Composable
private fun SheetError(error: NewDeclarationError, onEvent: (SheetEvent) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
        val text = when (error) {
            is NewDeclarationError.Finalized -> stringResource(R.string.m11_new_err_finalized)
            is NewDeclarationError.DraftExists -> stringResource(R.string.m11_new_err_draft_exists)
            is NewDeclarationError.ProfileRequired -> stringResource(R.string.m11_new_err_profile, error.year)
            is NewDeclarationError.NotApplicable -> stringResource(error.messageRes)
            is NewDeclarationError.Message -> stringResource(error.messageRes)
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        when (error) {
            is NewDeclarationError.Finalized -> error.declarationId?.let { id ->
                ErrorAction(stringResource(R.string.m11_new_open_finalized)) { onEvent(SheetEvent.OpenDeclaration(id)) }
            }
            is NewDeclarationError.DraftExists -> error.declarationId?.let { id ->
                ErrorAction(stringResource(R.string.m11_new_open_draft)) { onEvent(SheetEvent.OpenDeclaration(id)) }
            }
            is NewDeclarationError.ProfileRequired ->
                ErrorAction(stringResource(R.string.m11_new_open_profile)) { onEvent(SheetEvent.OpenProfile(error.year)) }
            else -> Unit
        }
    }
}

@Composable
private fun ErrorAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text(label) }
}
