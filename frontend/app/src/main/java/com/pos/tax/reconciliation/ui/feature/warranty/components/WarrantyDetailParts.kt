package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ReceiptCard
import com.pos.tax.reconciliation.ui.common.ReceiptDivider
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.feature.warranty.formatPhone
import com.pos.tax.reconciliation.ui.feature.warranty.toKind
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.warrantyTone

/**
 * Thẻ trạng thái đầu trang W2: MỘT huy hiệu Large (nhãn + biểu tượng), số ngày (do máy chủ trả; chỗ duy nhất số ngày
 * được tô màu), ghi chú, và chú thích "tính theo ngày hôm nay". Ngày hết hạn nằm ở biên lai; chỉ RETURNED giữ dòng
 * "Hạn bảo hành ban đầu" vì biên lai không có cụm đó.
 */
@Composable
fun WarrantyStatusCard(item: WarrantyItem, modifier: Modifier = Modifier) {
    val tone = warrantyTone(item.status.toKind())
    val status = stringResource(warrantyStatusLabel(item.status))
    val statusCd = stringResource(R.string.m6_detail_status_cd, status)
    val end = warrantyDate(item.warrantyEndDate)
    val headline = daysText(item)?.let { daysLabel(it) }.orEmpty()
    AppSurfaceCard(modifier.fillMaxWidth(), raised = true, tone = tone.container) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            // Khối trạng thái gộp một câu đọc (chuỗi cd như cũ); là heading của màn.
            Column(
                Modifier.semantics(mergeDescendants = true) { contentDescription = "$statusCd. $headline"; heading() },
                verticalArrangement = Arrangement.spacedBy(PosSpacing.m)
            ) {
                WarrantyStatusBadge(item.status, Modifier.semantics { heading() }, WarrantyBadgeSize.Large)
                if (item.status != WarrantyStatus.NO_WARRANTY && headline.isNotEmpty() && item.status != WarrantyStatus.RETURNED) {
                    Text(headline, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = tone.content)
                }
                note(item)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = tone.content) }
                if (item.status == WarrantyStatus.RETURNED && end.isNotEmpty()) {
                    Text(
                        stringResource(R.string.m6_detail_returned_original, end),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // Anh em, NGOÀI khối gộp: TalkBack vẫn đọc dòng này. Cùng cặp màu chữ/nền đã kiểm tương phản >= 4,5 của
            // huy hiệu (onSurfaceVariant trên nền xám nhạt chỉ ~4,4).
            Text(stringResource(R.string.m6_detail_today_note), style = MaterialTheme.typography.labelMedium, color = tone.content)
        }
    }
}

@Composable
private fun note(item: WarrantyItem): String? = when (item.status) {
    WarrantyStatus.EXPIRING -> stringResource(R.string.m6_detail_expiring_note)
    WarrantyStatus.RETURNED -> stringResource(R.string.m6_detail_returned_note)
    else -> null
}

/**
 * Biên lai thiết bị + khách trong MỘT thẻ: tên sản phẩm (tiêu đề), combo, Serial/IMEI nổi bật, Ngày mua, Ngày hết hạn,
 * Số ngày bảo hành, đường đứt, Mã hóa đơn (chữ, không bấm), khách. Không còn tiêu đề IN HOA.
 */
@Composable
fun WarrantyDeviceReceipt(item: WarrantyItem, modifier: Modifier = Modifier) {
    ReceiptCard(modifier) {
        Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            Text(
                item.productName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            item.comboParentProductName?.let {
                Text(stringResource(R.string.m6_detail_combo, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                Text(stringResource(R.string.m6_detail_serial), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(item.serial, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            WarrantyFieldRow(stringResource(R.string.m6_detail_bought), warrantyDate(item.soldAt))
            val end = warrantyDate(item.warrantyEndDate)
            WarrantyFieldRow(
                stringResource(R.string.m6_detail_expires),
                if (end.isEmpty()) stringResource(R.string.m6_detail_none) else stringResource(R.string.m6_detail_expiry_value, end)
            )
            WarrantyFieldRow(
                stringResource(R.string.m6_detail_warranty_days),
                if (item.warrantyDays > 0) stringResource(R.string.m6_detail_days_value, item.warrantyDays) else stringResource(R.string.m6_detail_none)
            )
        }
        ReceiptDivider()
        Column(Modifier.padding(start = PosSpacing.l, end = PosSpacing.l, bottom = PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            WarrantyFieldRow(stringResource(R.string.m6_detail_invoice), item.invoiceCode)
            CustomerBlock(item)
        }
    }
}

/** Khách: nhãn nhóm thường, avatar muted 40dp, tên, SĐT đầy đủ (M6-D5), nhãn "Đã xóa"; khách lẻ có dòng chú thích. */
@Composable
private fun CustomerBlock(item: WarrantyItem) {
    val customer = item.customer
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        Text(
            stringResource(R.string.m6_detail_section_customer),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() }
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            AppAvatar(customer?.name ?: stringResource(R.string.m6_customer_walkin), size = 40.dp, muted = true)
            Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                if (customer == null) {
                    Text(stringResource(R.string.m6_customer_walkin), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.m6_detail_walkin_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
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

/** Khung xương đúng khuôn W2: thẻ trạng thái (huy hiệu, số ngày, chú thích) + MỘT thẻ biên lai kèm khách. */
@Composable
fun WarrantyDetailSkeleton(modifier: Modifier = Modifier) {
    SkeletonScope {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            AppSurfaceCard(Modifier.fillMaxWidth(), raised = true) {
                Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    ShimmerBlock(Modifier.size(width = 150.dp, height = 32.dp), CircleShape)
                    ShimmerBlock(Modifier.width(110.dp).height(28.dp))
                    ShimmerBlock(Modifier.width(140.dp).height(16.dp))
                }
            }
            AppSurfaceCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                    ShimmerBlock(Modifier.fillMaxWidth(0.7f).height(20.dp))
                    ShimmerBlock(Modifier.fillMaxWidth(0.55f).height(28.dp))
                    repeat(3) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            ShimmerBlock(Modifier.width(90.dp).height(16.dp))
                            ShimmerBlock(Modifier.width(130.dp).height(16.dp))
                        }
                    }
                    ShimmerBlock(Modifier.fillMaxWidth().height(2.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        ShimmerBlock(Modifier.width(90.dp).height(16.dp))
                        ShimmerBlock(Modifier.width(130.dp).height(16.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.m), verticalAlignment = Alignment.CenterVertically) {
                        ShimmerBlock(Modifier.size(40.dp), CircleShape)
                        Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                            ShimmerBlock(Modifier.width(140.dp).height(18.dp))
                            ShimmerBlock(Modifier.width(100.dp).height(16.dp))
                        }
                    }
                }
            }
        }
    }
}
