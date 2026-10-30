package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyBrowse
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppSegmentedControl
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.products.components.PillChip
import com.pos.tax.reconciliation.ui.feature.warranty.ResultHeader
import com.pos.tax.reconciliation.ui.feature.warranty.StatusMix
import com.pos.tax.reconciliation.ui.feature.warranty.formatPhone
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.ui.theme.successContent
import com.pos.tax.reconciliation.ui.theme.warningContent

private val TABS = listOf(
    WarrantyBrowse.ACTIVE to R.string.m6_tab_active,
    WarrantyBrowse.EXPIRING to R.string.m6_tab_expiring,
    WarrantyBrowse.EXPIRED to R.string.m6_tab_expired
)

/** Ba tab (chữ + biểu tượng; font >= 130% bỏ biểu tượng) và hai chip phụ Đã trả / Không có hạn. Nhãn không kèm số lượng. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WarrantyBrowseControls(browse: WarrantyBrowse, enabled: Boolean, onSelect: (WarrantyBrowse?) -> Unit, modifier: Modifier = Modifier) {
    val large = LocalDensity.current.fontScale >= 1.3f
    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 480
    val inTabs = TABS.any { it.first == browse }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppSegmentedControl<WarrantyBrowse?>(
            options = TABS.map { (b, res) -> b to stringResource(res) },
            selected = if (inTabs) browse else null,
            onSelect = { if (enabled && it != null) onSelect(it) },
            enabled = enabled,
            leadingIcons = if (large || narrow) null else listOf(Icons.Default.VerifiedUser, Icons.Default.Schedule, Icons.Default.EventBusy),
            selectedContentColors = listOf(successContent(), warningContent(), MaterialTheme.colorScheme.onSurfaceVariant),
            animatedIndicator = true
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChipItem(WarrantyBrowse.RETURNED, browse, R.string.m6_filter_returned, Icons.Default.Undo, enabled, onSelect)
            FilterChipItem(WarrantyBrowse.NO_WARRANTY, browse, R.string.m6_filter_no_warranty, Icons.Default.RemoveCircleOutline, enabled, onSelect)
        }
    }
}

@Composable
private fun FilterChipItem(
    target: WarrantyBrowse,
    current: WarrantyBrowse,
    labelRes: Int,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onSelect: (WarrantyBrowse?) -> Unit
) {
    val selected = current == target
    PillChip(
        label = stringResource(labelRes),
        selected = selected,
        onClick = { if (enabled) onSelect(if (selected) null else target) },
        leadingIcon = if (selected) Icons.Default.Check else icon
    )
}

/** Tiêu đề "n máy" (chế độ duyệt) hoặc tóm tắt kết quả tìm; đọc lại khi đổi (liveRegion). */
@Composable
fun WarrantyCountLine(text: String, mix: StatusMix?, modifier: Modifier = Modifier) {
    Column(modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                Modifier.padding(16.dp).semantics(mergeDescendants = true) { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AppAvatar(header.customer.name, size = 48.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(header.customer.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                        if (header.customer.isDeleted) DeletedLabel()
                    }
                    formatPhone(header.customer.phone).takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
                    Text(
                        stringResource(R.string.m6_group_count, total?.toInt() ?: 0) + " · " +
                            stringResource(R.string.m6_group_last_purchase, warrantyDate(header.lastSoldAt)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        is ResultHeader.Invoice -> Text(
            stringResource(R.string.m6_group_invoice, header.invoiceCode, warrantyDate(header.soldAt), total?.toInt() ?: 0),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = modifier.fillMaxWidth().semantics { heading() }
        )
    }
}
