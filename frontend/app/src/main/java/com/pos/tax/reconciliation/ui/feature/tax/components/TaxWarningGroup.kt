package com.pos.tax.reconciliation.ui.feature.tax.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.TaxWarning
import com.pos.tax.reconciliation.domain.model.tax.WarningSeverity
import com.pos.tax.reconciliation.domain.model.tax.sortedForDisplay
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Cảnh báo gom theo mức (thay danh sách mỗi cảnh báo một khung): CHẶN CHỐT nổi bật trong một thẻ riêng; CẢNH BÁO và
 * NGHIÊM TRỌNG gom một thẻ nhiều dòng có vạch phân; THÔNG TIN gập thành một dòng "N thông tin". Thứ tự và nhãn giữ như cũ.
 * [hideCode] bỏ một mã (đã có biểu ngữ riêng).
 */
@Composable
fun TaxWarningGroup(
    warnings: List<TaxWarning>,
    modifier: Modifier = Modifier,
    hideCode: String? = null,
    onWarningClick: ((TaxWarning) -> Unit)? = null,
    openableCodes: Set<String> = emptySet()
) {
    val shown = warnings.filter { it.code != hideCode }.sortedForDisplay()
    if (shown.isEmpty()) return
    val blocking = shown.filter { it.severity == WarningSeverity.BLOCKING }
    val attention = shown.filter { it.severity == WarningSeverity.WARNING || it.severity == WarningSeverity.CRITICAL }
    val info = shown.filter { it.severity == WarningSeverity.INFO }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
        if (blocking.isNotEmpty()) {
            TaxAlertCard(
                tone = ChipTone.Error,
                icon = Icons.Default.Block,
                title = stringResource(R.string.m11_sev_blocking),
                message = blocking.map { taxWarningText(it) }.joinToString("\n")
            )
        }
        if (attention.isNotEmpty()) {
            AppSurfaceCard {
                Column(Modifier.padding(horizontal = PosSpacing.m)) {
                    attention.forEachIndexed { index, w ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        WarningLine(w, if (onWarningClick != null && w.code in openableCodes) ({ onWarningClick(w) }) else null)
                    }
                }
            }
        }
        if (info.isNotEmpty()) InfoGroup(info)
    }
}

/** Một dòng cảnh báo: biểu tượng theo mức + nhãn mức (chữ) + nội dung. */
@Composable
private fun WarningLine(w: TaxWarning, onClick: (() -> Unit)? = null) {
    val critical = w.severity == WarningSeverity.CRITICAL
    val tone = statusTone(if (critical) ChipTone.Error else ChipTone.Warning)
    val label = stringResource(if (critical) R.string.m11_sev_critical else R.string.m11_sev_warning)
    val text = taxWarningText(w)
    Row(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.heightIn(min = PosSize.touch).clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = PosSpacing.m)
            .semantics(mergeDescendants = true) { contentDescription = "$label. $text" }
    ) {
        Icon(if (critical) Icons.Default.ErrorOutline else Icons.Default.WarningAmber, contentDescription = null, tint = tone.accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs / 2)) {
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = tone.onContainer)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
        if (onClick != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Mức THÔNG TIN gập: một dòng "N thông tin" chạm để xem; trạng thái mở nhớ qua xoay màn hình. */
@Composable
private fun InfoGroup(info: List<TaxWarning>) {
    var open by rememberSaveable { mutableStateOf(false) }
    val tone = statusTone(ChipTone.Info)
    AppSurfaceCard {
        Column(Modifier.padding(horizontal = PosSpacing.m)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
                modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch).clickable(role = Role.Button) { open = !open }
            ) {
                Icon(Icons.Default.Info, contentDescription = null, tint = tone.accent)
                Text(
                    stringResource(R.string.m11_warn_info_count, info.size),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (open) info.forEach { w ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(taxWarningText(w), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = PosSpacing.m))
            }
        }
    }
}
