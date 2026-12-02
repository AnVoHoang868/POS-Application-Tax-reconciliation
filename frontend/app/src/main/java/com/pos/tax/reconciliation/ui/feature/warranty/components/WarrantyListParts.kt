package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
    val chipHeight = 36.dp
    val chipIcon = 16.dp
    val outline = 1.dp
    val avatar = 40.dp
}

private data class BrowseChipSpec(val target: WarrantyBrowse, val labelRes: Int, val toggles: Boolean)

/** Năm trạng thái trên một hàng chip cuộn ngang; ba trạng thái đầu luôn chọn được, hai chip sau bấm lại để bỏ chọn. */
private val BROWSE_CHIPS = listOf(
    BrowseChipSpec(WarrantyBrowse.ACTIVE, R.string.m6_tab_active, false),
    BrowseChipSpec(WarrantyBrowse.EXPIRING, R.string.m6_tab_expiring, false),
    BrowseChipSpec(WarrantyBrowse.EXPIRED, R.string.m6_tab_expired, false),
    BrowseChipSpec(WarrantyBrowse.RETURNED, R.string.m6_filter_returned, true),
    BrowseChipSpec(WarrantyBrowse.NO_WARRANTY, R.string.m6_filter_no_warranty, true)
)

/** Bộ lọc trạng thái: một hàng chip duy nhất (cuộn ngang khi hẹp hoặc font lớn); chip đang chọn tô màu theo trạng thái. */
@Composable
fun WarrantyBrowseControls(browse: WarrantyBrowse, enabled: Boolean, onSelect: (WarrantyBrowse?) -> Unit, modifier: Modifier = Modifier) {
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val accents = mapOf(WarrantyBrowse.ACTIVE to successContent(), WarrantyBrowse.EXPIRING to warningContent())
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BROWSE_CHIPS.forEach { spec ->
            BrowseChip(
                label = stringResource(spec.labelRes),
                selected = browse == spec.target,
                accent = accents[spec.target] ?: neutral,
                enabled = enabled
            ) { onSelect(if (spec.toggles && browse == spec.target) null else spec.target) }
        }
    }
}

/** Chip lọc: hiển thị cao 36dp, vùng chạm 48dp; chưa chọn chỉ viền, chọn thì nền nhạt + viền + chữ theo màu trạng thái và dấu tick. */
@Composable
private fun BrowseChip(label: String, selected: Boolean, accent: Color, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .defaultMinSize(minWidth = ListDims.touch, minHeight = ListDims.touch)
            .clip(RoundedCornerShape(ListDims.touch / 2))
            .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = onClick)
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = if (selected) accent.copy(alpha = 0.14f) else Color.Transparent,
            border = BorderStroke(if (selected) 1.5.dp else ListDims.outline, if (selected) accent else scheme.outlineVariant),
            modifier = Modifier.defaultMinSize(minHeight = ListDims.chipHeight)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PosSpacing.xs),
                modifier = Modifier.heightIn(min = ListDims.chipHeight).padding(horizontal = PosSpacing.m, vertical = PosSpacing.xs)
            ) {
                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(ListDims.chipIcon))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) accent else scheme.onSurface,
                    maxLines = 1,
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
