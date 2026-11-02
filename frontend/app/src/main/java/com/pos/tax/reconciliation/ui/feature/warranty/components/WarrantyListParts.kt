package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyBrowse
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.warranty.ResultHeader
import com.pos.tax.reconciliation.ui.feature.warranty.StatusMix
import com.pos.tax.reconciliation.ui.feature.warranty.formatPhone
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

/** Cỡ riêng của bộ lọc và tiêu đề nhóm. */
private object ListDims {
    /** Vùng chạm tối thiểu. */
    val touch = 48.dp

    /** Chiều cao hiển thị tối thiểu của chip phụ (cao hơn khi font lớn hoặc nhãn hai dòng). */
    val chip = 32.dp
    val chipIcon = 16.dp
    val outline = 1.dp
    val avatar = 40.dp
}

private val TABS = listOf(
    WarrantyBrowse.ACTIVE to R.string.m6_tab_active,
    WarrantyBrowse.EXPIRING to R.string.m6_tab_expiring,
    WarrantyBrowse.EXPIRED to R.string.m6_tab_expired
)

private const val STACK_TAB_FONT_SCALE = 1.3f

/** Ba tab xếp dọc, mỗi tab full chiều ngang, không giới hạn số dòng; cùng ngữ nghĩa chọn một (RadioButton) như bản ngang. */
@Composable
private fun StackedTabs(selected: WarrantyBrowse?, enabled: Boolean, accents: List<Color>, onSelect: (WarrantyBrowse?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHigh).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TABS.forEachIndexed { i, (b, res) ->
            val isSel = b == selected
            val color = when {
                !enabled -> scheme.onSurface.copy(alpha = 0.38f)
                isSel -> accents[i]
                else -> scheme.onSurfaceVariant
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ListDims.touch)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (isSel) scheme.surface else Color.Transparent)
                    .selectable(selected = isSel, enabled = enabled, role = Role.RadioButton) { onSelect(b) }
                    .padding(horizontal = PosSpacing.m, vertical = PosSpacing.s)
            ) {
                Text(
                    stringResource(res),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    color = color,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Ba tab (chữ, màu chữ mục chọn theo trạng thái) và hai chip phụ nhẹ Đã trả / Không có hạn. Nhãn không kèm số lượng. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WarrantyBrowseControls(browse: WarrantyBrowse, enabled: Boolean, onSelect: (WarrantyBrowse?) -> Unit, modifier: Modifier = Modifier) {
    val inTabs = TABS.any { it.first == browse }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        val accents = listOf(successContent(), warningContent(), MaterialTheme.colorScheme.onSurfaceVariant)
        if (LocalDensity.current.fontScale >= STACK_TAB_FONT_SCALE) {
            // Font rất lớn: nhãn có thể cần 3 dòng trong ô 1/3 chiều ngang (tối đa 2 dòng) nên xếp 1 cột, mỗi tab một hàng.
            StackedTabs(browse.takeIf { inTabs }, enabled, accents, onSelect)
        } else AppSegmentedControl<WarrantyBrowse?>(
            options = TABS.map { (b, res) -> b to stringResource(res) },
            selected = if (inTabs) browse else null,
            onSelect = { if (enabled && it != null) onSelect(it) },
            enabled = enabled,
            leadingIcons = null,
            selectedContentColors = accents,
            animatedIndicator = true
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
            FilterChipItem(WarrantyBrowse.RETURNED, browse, R.string.m6_filter_returned, enabled, onSelect)
            FilterChipItem(WarrantyBrowse.NO_WARRANTY, browse, R.string.m6_filter_no_warranty, enabled, onSelect)
        }
    }
}

/** Chip phụ nhẹ: hiển thị cao 32dp, vùng chạm 48dp; chưa chọn chỉ viền + chữ thường, chọn thì nền tonal + dấu tick. */
@Composable
private fun FilterChipItem(
    target: WarrantyBrowse,
    current: WarrantyBrowse,
    labelRes: Int,
    enabled: Boolean,
    onSelect: (WarrantyBrowse?) -> Unit
) {
    val selected = current == target
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = ListDims.touch, minHeight = ListDims.touch)
            .clip(RoundedCornerShape(ListDims.touch / 2))
            .selectable(selected = selected, role = Role.Tab, onClick = { if (enabled) onSelect(if (selected) null else target) })
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (selected) scheme.secondaryContainer else Color.Transparent,
            border = if (selected) null else BorderStroke(ListDims.outline, scheme.outlineVariant),
            modifier = Modifier.defaultMinSize(minHeight = ListDims.chip)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs),
                modifier = Modifier.heightIn(min = ListDims.chip).padding(horizontal = PosSpacing.m, vertical = PosSpacing.xs)
            ) {
                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = scheme.onSecondaryContainer, modifier = Modifier.size(ListDims.chipIcon))
                Text(
                    stringResource(labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) scheme.onSecondaryContainer else scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Tiêu đề "n máy" (chế độ duyệt) hoặc tóm tắt kết quả tìm; đọc lại khi đổi (liveRegion). */
@Composable
fun WarrantyCountLine(text: String, mix: StatusMix?, modifier: Modifier = Modifier) {
    Column(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        mix?.let {
            Text(
                stringResource(R.string.m6_result_mix, it.inWarranty, it.expired),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Tiêu đề nhóm khi tìm theo SĐT (một khách) hoặc mã hóa đơn: không bấm được. */
@Composable
fun WarrantyGroupHeader(header: ResultHeader, total: Long?, modifier: Modifier = Modifier) {
    when (header) {
        ResultHeader.None -> Unit
        is ResultHeader.Customer -> AppSurfaceCard(modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(PosSpacing.l).semantics(mergeDescendants = true) { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)
            ) {
                // Avatar muted: không thêm màu nhấn thứ ba cạnh huy hiệu trạng thái. Số máy đã ở dòng đếm phía trên.
                AppAvatar(header.customer.name, size = ListDims.avatar, muted = true)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                        Text(header.customer.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                        if (header.customer.isDeleted) DeletedLabel()
                    }
                    formatPhone(header.customer.phone).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Text(
                        stringResource(R.string.m6_group_last_purchase, warrantyDate(header.lastSoldAt)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        is ResultHeader.Invoice -> Text(
            stringResource(R.string.m6_group_invoice, header.invoiceCode, warrantyDate(header.soldAt), total?.toInt() ?: 0),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.fillMaxWidth().semantics { heading() }
        )
    }
}
