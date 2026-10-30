package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.DetailRow
import com.pos.tax.reconciliation.ui.common.ReceiptCard
import com.pos.tax.reconciliation.ui.common.ReceiptDivider
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.domain.model.warranty.DaysText
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.ui.feature.warranty.formatPhone
import com.pos.tax.reconciliation.ui.feature.warranty.toKind
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.ui.theme.warrantyTone

/** Thẻ trạng thái đầu trang W2: nhãn, dòng lớn (số ngày do máy chủ trả), ngày hết hạn theo trạng thái. */
@Composable
fun WarrantyStatusCard(item: WarrantyItem, modifier: Modifier = Modifier) {
    val tone = warrantyTone(item.status.toKind())
    val status = stringResource(warrantyStatusLabel(item.status))
    val statusCd = stringResource(R.string.m6_detail_status_cd, status)
    val end = warrantyDate(item.warrantyEndDate)
    val headline = daysText(item)?.let { daysLabel(it) }.orEmpty()
    AppSurfaceCard(modifier.fillMaxWidth(), raised = true, tone = tone.container) {
        Column(Modifier.padding(16.dp).semantics(mergeDescendants = true) { contentDescription = "$statusCd. $headline" }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIconTile(warrantyStatusIcon(item.status), MaterialTheme.colorScheme.surface, tone.content, size = 56.dp)
                Text(status, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = tone.content, modifier = Modifier.semantics { heading() })
            }
            if (item.status != WarrantyStatus.NO_WARRANTY && headline.isNotEmpty() && item.status != WarrantyStatus.RETURNED) {
                Text(headline, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = tone.content)
            }
            note(item)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = tone.content) }
            expiryBlock(item, end)
        }
    }
}

@Composable
private fun note(item: WarrantyItem): String? = when (item.status) {
    WarrantyStatus.EXPIRING -> stringResource(R.string.m6_detail_expiring_note)
    WarrantyStatus.RETURNED -> stringResource(R.string.m6_detail_returned_note)
    else -> null
}

@Composable
private fun expiryBlock(item: WarrantyItem, end: String) {
    if (item.status == WarrantyStatus.NO_WARRANTY || end.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        when (item.status) {
            WarrantyStatus.RETURNED -> Text(
                stringResource(R.string.m6_detail_returned_original, end),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            WarrantyStatus.EXPIRED -> {
                Text(stringResource(R.string.m6_detail_expiry_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.m6_detail_expired_since, end), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            else -> {
                Text(stringResource(R.string.m6_detail_expiry_label), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.m6_detail_expiry_value, end), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Biên lai thông tin thiết bị: sản phẩm, serial, ngày mua, ngày hết hạn, số ngày bảo hành, rồi mã hóa đơn (chữ, không bấm). */
@Composable
fun WarrantyDeviceReceipt(item: WarrantyItem, modifier: Modifier = Modifier) {
    ReceiptCard(modifier) {
        Text(
            stringResource(R.string.m6_detail_section_device).uppercase(java.util.Locale("vi")),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp).semantics { heading() }
        )
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DetailRow(stringResource(R.string.m6_detail_product), item.productName)
            item.comboParentProductName?.let {
                Text(stringResource(R.string.m6_detail_combo, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DetailRow(stringResource(R.string.m6_detail_serial), item.serial)
            DetailRow(stringResource(R.string.m6_detail_bought), warrantyDate(item.soldAt))
            val end = warrantyDate(item.warrantyEndDate)
            DetailRow(
                stringResource(R.string.m6_detail_expires),
                if (end.isEmpty()) stringResource(R.string.m6_detail_none) else stringResource(R.string.m6_detail_expiry_value, end)
            )
            DetailRow(
                stringResource(R.string.m6_detail_warranty_days),
                if (item.warrantyDays > 0) stringResource(R.string.m6_detail_days_value, item.warrantyDays) else stringResource(R.string.m6_detail_none)
            )
        }
        ReceiptDivider()
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            DetailRow(stringResource(R.string.m6_detail_invoice), item.invoiceCode)
        }
    }
}

/** Thẻ khách: tên, SĐT đầy đủ, nhãn "Đã xóa"; khách lẻ có dòng chú thích. */
@Composable
fun WarrantyCustomerCard(item: WarrantyItem, modifier: Modifier = Modifier) {
    val customer = item.customer
    AppSurfaceCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.m6_detail_section_customer).uppercase(java.util.Locale("vi")),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() }
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppAvatar(customer?.name ?: stringResource(R.string.m6_customer_walkin), size = 48.dp, muted = customer == null)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (customer == null) {
                        Text(stringResource(R.string.m6_customer_walkin), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.m6_detail_walkin_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(customer.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                            if (customer.isDeleted) DeletedLabel()
                        }
                        // Khách đã xóa: máy chủ che SĐT (null) nên không hiện dòng SĐT; khách còn: SĐT hoặc "Chưa có SĐT".
                        if (customer.phone != null) {
                            Text(formatPhone(customer.phone), style = MaterialTheme.typography.bodyLarge)
                        } else if (!customer.isDeleted) {
                            Text(stringResource(R.string.m6_customer_no_phone), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        }
    }
}

/** Khung xương đúng khuôn W2: thẻ trạng thái, biên lai 6 hàng, thẻ khách. */
@Composable
fun WarrantyDetailSkeleton(modifier: Modifier = Modifier) {
    SkeletonScope {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppSurfaceCard(Modifier.fillMaxWidth(), raised = true) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShimmerBlock(Modifier.size(56.dp), RoundedCornerShape(16.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShimmerBlock(Modifier.width(160.dp).height(20.dp))
                        ShimmerBlock(Modifier.width(110.dp).height(28.dp))
                    }
                }
            }
            AppSurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(6) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            ShimmerBlock(Modifier.width(90.dp).height(16.dp))
                            ShimmerBlock(Modifier.width(130.dp).height(16.dp))
                        }
                    }
                }
            }
            AppSurfaceCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShimmerBlock(Modifier.size(48.dp), RoundedCornerShape(24.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ShimmerBlock(Modifier.width(140.dp).height(18.dp))
                        ShimmerBlock(Modifier.width(100.dp).height(16.dp))
                    }
                }
            }
        }
    }
}

