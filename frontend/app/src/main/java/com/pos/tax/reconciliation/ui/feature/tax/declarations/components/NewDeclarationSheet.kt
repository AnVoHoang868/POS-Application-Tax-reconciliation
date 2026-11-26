package com.pos.tax.reconciliation.ui.feature.tax.declarations.components

import androidx.annotation.StringRes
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.WifiOff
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
import com.pos.tax.reconciliation.domain.model.tax.TaxScope
import com.pos.tax.reconciliation.ui.common.AppBottomSheet
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxYearChips
import com.pos.tax.reconciliation.ui.feature.tax.components.scopeMessageRes
import com.pos.tax.reconciliation.ui.feature.tax.declarations.NewDeclarationAction
import com.pos.tax.reconciliation.ui.feature.tax.declarations.NewDeclarationError
import com.pos.tax.reconciliation.ui.feature.tax.declarations.NewDeclarationSheetState
import com.pos.tax.reconciliation.ui.feature.tax.declarations.SheetEvent
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Những gì bảng cần biết ngoài [NewDeclarationSheetState]: năm chọn được, quyền, gói, mạng và phạm vi hỗ trợ của năm đang chọn. */
data class NewDeclarationSheetEnv(
    val years: List<Int>,
    val canManage: Boolean,
    val writeEnabled: Boolean,
    val isOnline: Boolean,
    val isReadOnly: Boolean = false,
    val scope: TaxScope = TaxScope.DEFAULT
)

/** Lý do duy nhất khiến nút "Tạo bản nháp"/"Xem thử" đang mờ, theo thứ tự ưu tiên; null = bấm được. */
enum class SheetWhy(@StringRes val textRes: Int) {
    OutOfScope(R.string.m11_new_why_scope),
    ReadOnly(R.string.m11_new_why_read_only),
    Offline(R.string.m11_new_why_offline),
    PickType(R.string.m11_new_why_type),
    PickQuarter(R.string.m11_new_why_quarter)
}

/** Tính [SheetWhy] cho nút chính; người chỉ xem không bị chặn bởi gói hết hạn (xem thử vẫn dùng được). */
fun sheetWhy(sheet: NewDeclarationSheetState, env: NewDeclarationSheetEnv): SheetWhy? = when {
    env.scope.isOutOfScope -> SheetWhy.OutOfScope
    env.canManage && env.isReadOnly -> SheetWhy.ReadOnly
    !env.isOnline -> SheetWhy.Offline
    sheet.type == null -> SheetWhy.PickType
    sheet.type == TaxPeriodType.QUARTER && sheet.quarter == null -> SheetWhy.PickQuarter
    else -> null
}

/** S3b: bảng "Lập tờ khai". Các nút nằm ngoài vùng cuộn nên luôn thấy được kể cả khi có lỗi. */
@Composable
fun NewDeclarationSheet(sheet: NewDeclarationSheetState, env: NewDeclarationSheetEnv, onEvent: (SheetEvent) -> Unit) {
    AppBottomSheet(
        title = stringResource(R.string.m11_new_title),
        onDismiss = { onEvent(SheetEvent.Dismiss) },
        footer = { SheetButtons(sheet, env, onEvent) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            SheetYear(sheet, env, onEvent)
            if (env.scope.isOutOfScope) {
                TaxAlertCard(ChipTone.Warning, Icons.Default.Block, stringResource(scopeMessageRes(env.scope.reason)), title = stringResource(R.string.m11_prof_scope_out_title))
            } else {
                SheetLabel(stringResource(R.string.m11_new_type))
                SheetTypeOptions(sheet, env.scope, onEvent)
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
            }
            sheet.error?.let { SheetError(it, onEvent) }
        }
    }
}

/** Một năm thì chỉ hiện dòng "Năm 2026"; từ hai năm mới hiện hàng chip. */
@Composable
private fun SheetYear(sheet: NewDeclarationSheetState, env: NewDeclarationSheetEnv, onEvent: (SheetEvent) -> Unit) {
    if (env.years.size <= 1) {
        Text(stringResource(R.string.m11_new_year_fixed, sheet.year), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    } else {
        SheetLabel(stringResource(R.string.m11_new_year))
        TaxYearChips(env.years, sheet.year, { onEvent(SheetEvent.YearSelected(it)) }, horizontalPadding = 0.dp)
    }
}

@Composable
private fun SheetLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Dữ liệu một thẻ loại: tên một dòng, mã mẫu ở chip, mô tả điều kiện áp dụng. */
private class TypeSpec(val type: TaxPeriodType, @StringRes val title: Int, @StringRes val form: Int, @StringRes val description: Int?)

private val TYPE_SPECS = listOf(
    TypeSpec(TaxPeriodType.QUARTER, R.string.m11_new_type_quarter_short, R.string.m11_new_form_quarter, null),
    TypeSpec(TaxPeriodType.ANNUAL_NOTICE, R.string.m11_new_type_notice_short, R.string.m11_new_form_notice, R.string.m11_new_type_notice_desc),
    // Loại quyết toán chỉ hiện khi máy chủ báo trong `available_types` (hiện bị ẩn vì chỉ tính TNCN theo doanh thu).
    TypeSpec(TaxPeriodType.ANNUAL_SETTLEMENT, R.string.m11_new_type_settlement_short, R.string.m11_new_form_settlement, null)
)

/** Chỉ các loại nằm trong `available_types` của máy chủ; không tự so ngưỡng. */
@Composable
private fun SheetTypeOptions(sheet: NewDeclarationSheetState, scope: TaxScope, onEvent: (SheetEvent) -> Unit) {
    TYPE_SPECS.filter { scope.offers(it.type) }.forEach { spec ->
        TypeOption(
            title = stringResource(spec.title),
            form = stringResource(spec.form),
            description = spec.description?.let { stringResource(it) },
            selected = sheet.type == spec.type,
            enabled = !sheet.isBusy,
            onClick = { onEvent(SheetEvent.TypeSelected(spec.type)) }
        )
    }
}

/** Lý do mờ (chip một dòng) rồi hai nút: người quản lý có "Tạo bản nháp" + "Xem thử"; người chỉ xem chỉ có "Xem thử" (nút chính). */
@Composable
private fun ColumnScope.SheetButtons(sheet: NewDeclarationSheetState, env: NewDeclarationSheetEnv, onEvent: (SheetEvent) -> Unit) {
    val why = sheetWhy(sheet, env)
    val previewText = stringResource(R.string.m11_new_btn_preview)
    val enabled = why == null && !sheet.isBusy
    if (why != null) {
        AppStatusChip(
            stringResource(why.textRes),
            if (why == SheetWhy.PickType || why == SheetWhy.PickQuarter || why == SheetWhy.Offline) ChipTone.Neutral else ChipTone.Warning,
            icon = Icons.Default.Info,
            accessible = true
        )
    }
    if (env.canManage) {
        AppPrimaryButton(
            text = stringResource(R.string.m11_new_btn_create),
            onClick = { onEvent(SheetEvent.Create) },
            enabled = enabled && env.writeEnabled,
            loading = sheet.action == NewDeclarationAction.Create,
            legibleDisabled = true,
            modifier = Modifier.fillMaxWidth()
        )
        AppOutlinedButton(text = previewText, onClick = { onEvent(SheetEvent.Preview) }, enabled = enabled, legibleDisabled = true, modifier = Modifier.fillMaxWidth())
    } else {
        AppPrimaryButton(text = previewText, onClick = { onEvent(SheetEvent.Preview) }, enabled = enabled, legibleDisabled = true, modifier = Modifier.fillMaxWidth())
    }
}

/** Thẻ chọn loại: tiêu đề một dòng, mã mẫu là chip, điều kiện áp dụng dòng phụ; chọn thì nền tonal + viền 2dp. */
@Composable
private fun TypeOption(title: String, form: String, description: String?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val info = statusTone(ChipTone.Info)
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Surface(
        shape = RoundedCornerShape(PosRadius.field),
        color = if (selected) info.container else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, border),
        modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = PosSpacing.s, vertical = PosSpacing.s)) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.padding(PosSpacing.s))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs / 2)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold)
                if (description != null) Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AppStatusChip(form, ChipTone.Neutral, accessible = true)
        }
    }
}

/** Lỗi nghiệp vụ là thẻ có tông, biểu tượng và nút hành động trong cột nội dung (cao 48dp). */
@Composable
private fun SheetError(error: NewDeclarationError, onEvent: (SheetEvent) -> Unit) {
    when (error) {
        is NewDeclarationError.Finalized -> TaxAlertCard(
            ChipTone.Error, Icons.Default.Lock, stringResource(R.string.m11_new_err_finalized),
            action = error.declarationId?.let { id -> { ErrorAction(stringResource(R.string.m11_new_open_finalized)) { onEvent(SheetEvent.OpenDeclaration(id)) } } }
        )
        is NewDeclarationError.DraftExists -> TaxAlertCard(
            ChipTone.Warning, Icons.Default.Edit, stringResource(R.string.m11_new_err_draft_exists),
            action = error.declarationId?.let { id -> { ErrorAction(stringResource(R.string.m11_new_open_draft)) { onEvent(SheetEvent.OpenDeclaration(id)) } } }
        )
        is NewDeclarationError.ProfileRequired -> TaxAlertCard(
            ChipTone.Info, Icons.Default.Assignment, stringResource(R.string.m11_new_err_profile, error.year),
            action = { ErrorAction(stringResource(R.string.m11_new_open_profile)) { onEvent(SheetEvent.OpenProfile(error.year)) } }
        )
        is NewDeclarationError.NotApplicable -> TaxAlertCard(ChipTone.Info, Icons.Default.Info, stringResource(error.messageRes))
        is NewDeclarationError.ScopeOut -> TaxAlertCard(
            ChipTone.Warning, Icons.Default.Block, stringResource(if (error.reason == null) R.string.m11_new_err_scope_out else scopeMessageRes(error.reason)),
            title = stringResource(R.string.m11_prof_scope_out_title)
        )
        NewDeclarationError.ProfitUnsupported -> TaxAlertCard(ChipTone.Warning, Icons.Default.Block, stringResource(R.string.m11_new_err_profit_unsupported))
        is NewDeclarationError.Message -> TaxAlertCard(
            if (error.messageRes == R.string.m11_err_network) ChipTone.Neutral else ChipTone.Error,
            if (error.messageRes == R.string.m11_err_network) Icons.Default.WifiOff else Icons.Default.ErrorOutline,
            stringResource(error.messageRes)
        )
    }
}

@Composable
private fun ErrorAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = PosSize.touch)) { Text(label) }
}
