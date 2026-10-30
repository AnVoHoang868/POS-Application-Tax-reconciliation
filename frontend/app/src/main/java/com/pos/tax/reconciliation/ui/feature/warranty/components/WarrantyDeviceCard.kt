package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyCustomer
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyMatchType
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.domain.model.warranty.DaysText
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.ui.feature.warranty.SpeechPart
import com.pos.tax.reconciliation.ui.feature.warranty.cardSpeechParts
import com.pos.tax.reconciliation.ui.feature.warranty.formatPhone
import com.pos.tax.reconciliation.ui.feature.warranty.toKind
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.ui.theme.warrantyTone

@Composable
fun daysLabel(text: DaysText): String = when (text) {
    is DaysText.Left -> stringResource(R.string.m6_days_left, text.days)
    DaysText.LeftOne -> stringResource(R.string.m6_days_left_one)
    DaysText.Today -> stringResource(R.string.m6_days_left_today)
    is DaysText.Overdue -> stringResource(R.string.m6_days_overdue, text.days)
    DaysText.Returned -> stringResource(R.string.m6_status_returned)
    DaysText.NoWarranty -> stringResource(R.string.m6_status_no_warranty)
}

@Composable
private fun matchLabel(type: WarrantyMatchType): String = stringResource(
    when (type) {
        WarrantyMatchType.SERIAL -> R.string.m6_match_serial
        WarrantyMatchType.INVOICE_CODE -> R.string.m6_match_invoice
        WarrantyMatchType.PHONE -> R.string.m6_match_phone
    }
)

/** Dòng ngày theo trạng thái: "Mua … · Hết hạn …", "Mua … · Hạn ban đầu …" (đã trả) hoặc "Mua …" (không hạn). */
@Composable
internal fun datesLine(item: WarrantyItem): String {
    val bought = warrantyDate(item.soldAt)
    val end = warrantyDate(item.warrantyEndDate)
    return when {
        item.status == WarrantyStatus.NO_WARRANTY || end.isEmpty() -> stringResource(R.string.m6_card_bought, bought)
        item.status == WarrantyStatus.RETURNED -> stringResource(R.string.m6_card_dates_returned, bought, end)
        else -> stringResource(R.string.m6_card_dates, bought, end)
    }
}

/** Câu đọc một lần cho trình đọc màn hình (design 4.9). */
@Composable
private fun cardDescription(item: WarrantyItem): String {
    val customer = item.customer
    val name = when {
        customer == null -> stringResource(R.string.m6_customer_walkin)
        customer.isDeleted -> customer.name + ", " + stringResource(R.string.m6_cd_customer_deleted)
        else -> customer.name
    }
    val end = warrantyDate(item.warrantyEndDate)
    val phone = formatPhone(customer?.phone)
    val statusLabel = stringResource(warrantyStatusLabel(item.status))
    val days = daysText(item)?.let { daysLabel(it) }.orEmpty()
    // Theo trạng thái, không lặp nhãn: không hạn thì không có "hết hạn ngày"; đã trả đọc "Đã trả hàng, không còn được bảo hành".
    val parts = cardSpeechParts(item).map { part ->
        when (part) {
            SpeechPart.Product -> item.productName
            SpeechPart.Serial -> stringResource(R.string.m6_cd_part_serial, item.serial)
            SpeechPart.Status -> statusLabel
            SpeechPart.Days -> days
            SpeechPart.ReturnedNote -> stringResource(R.string.m6_cd_returned_note)
            SpeechPart.Expires -> stringResource(R.string.m6_cd_part_expires, end)
            SpeechPart.Bought -> stringResource(R.string.m6_cd_part_bought, warrantyDate(item.soldAt))
            SpeechPart.Customer -> stringResource(R.string.m6_cd_part_customer, name)
            SpeechPart.Phone -> stringResource(R.string.m6_cd_part_phone, phone)
            SpeechPart.Match -> stringResource(R.string.m6_cd_match, item.matchType?.let { matchLabel(it) }.orEmpty())
        }
    }
    return parts.joinToString(", ")
}

/**
 * Thẻ thiết bị: tile trạng thái, tên, huy hiệu, serial (ngắt ký tự bất kỳ), ngày, dòng số ngày, khách. Font >= 130%:
 * huy hiệu xuống dòng riêng. [showCustomer] = false khi tiêu đề nhóm đã nêu khách.
 */
@Composable
fun WarrantyDeviceCard(
    item: WarrantyItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCustomer: Boolean = true,
    showMatchChip: Boolean = false
) {
    val tone = warrantyTone(item.status.toKind())
    val large = LocalDensity.current.fontScale >= 1.3f
    val description = cardDescription(item)
    val openLabel = stringResource(R.string.m6_cd_open_detail)
    AppSurfaceCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = description
            role = Role.Button
            onClick(label = openLabel) { onClick(); true }
        }
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(16.dp)
        ) {
            AppIconTile(warrantyStatusIcon(item.status), tone.container, tone.content, size = 40.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TitleRow(item, large)
                Text(
                    stringResource(R.string.m6_card_serial, item.serial),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 3
                )
                Text(datesLine(item), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                daysText(item)?.let {
                    Text(daysLabel(it), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = tone.content)
                }
                if (showCustomer) CustomerLine(item.customer)
                if (showMatchChip) item.matchType?.let { MatchChip(matchLabel(it)) }
            }
        }
    }
}

@Composable
private fun TitleRow(item: WarrantyItem, large: Boolean) {
    if (large) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.productName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            WarrantyStatusBadge(item.status)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Text(
                item.productName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            WarrantyStatusBadge(item.status)
        }
    }
}

/** Dòng khách: người + "Tên · SĐT" (khách lẻ, chưa có SĐT, nhãn "Đã xóa" không dùng màu đỏ). */
@Composable
internal fun CustomerLine(customer: WarrantyCustomer?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
        val text = when {
            customer == null -> stringResource(R.string.m6_customer_walkin)
            customer.isDeleted && customer.phone == null -> customer.name // khách đã xóa: không SĐT, không "Chưa có SĐT"
            else -> stringResource(
                R.string.m6_card_customer, customer.name,
                customer.phone?.let { formatPhone(it) } ?: stringResource(R.string.m6_customer_no_phone)
            )
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
        if (customer?.isDeleted == true) DeletedLabel()
    }
}

@Composable
internal fun DeletedLabel() {
    Surface(
        shape = RoundedCornerShape(50),
        color = androidx.compose.ui.graphics.Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.clearAndSetSemantics {}
    ) {
        Text(
            stringResource(R.string.m6_customer_deleted),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun MatchChip(label: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.clearAndSetSemantics {}
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}
