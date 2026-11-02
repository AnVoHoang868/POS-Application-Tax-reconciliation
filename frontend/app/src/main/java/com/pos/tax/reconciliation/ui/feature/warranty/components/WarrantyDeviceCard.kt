package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.pos.tax.reconciliation.domain.model.warranty.DaysText
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyMatchType
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.domain.model.warranty.warrantyDate
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.feature.warranty.SpeechPart
import com.pos.tax.reconciliation.ui.feature.warranty.cardSpeechParts
import com.pos.tax.reconciliation.ui.feature.warranty.formatPhone
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Cỡ riêng của thẻ thiết bị. */
private object CardDims {
    val minHeight = 72.dp
    val outline = 1.dp

    /** Nửa PosSpacing.xs: đệm dọc của nhãn nhỏ (Đã xóa, loại khớp). */
    val labelPadV = 2.dp
}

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

/** Dòng hạn ngắn của thẻ: "Hạn {ngày}", "Hạn ban đầu {ngày}" (đã trả); rỗng khi không có hạn. Ngày mua chỉ ở chi tiết. */
@Composable
internal fun expiryShort(item: WarrantyItem): String {
    val end = warrantyDate(item.warrantyEndDate)
    return when {
        item.status == WarrantyStatus.NO_WARRANTY || end.isEmpty() -> ""
        item.status == WarrantyStatus.RETURNED -> stringResource(R.string.m6_card_expiry_returned_short, end)
        else -> stringResource(R.string.m6_card_expiry_short, end)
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
 * Thẻ thiết bị, bốn dòng: tên (toàn chiều rộng) / serial (nhẹ hơn tên một bậc, cách tên một khoảng nhỏ, ngắt ký tự bất
 * kỳ) / huy hiệu trạng thái duy nhất + số ngày (+ chip loại khớp) / "Hạn … · khách". Ngày mua và SĐT chỉ ở chi tiết và
 * trong mô tả đọc. [showCustomer] = false khi tiêu đề nhóm đã nêu khách.
 */
@Composable
fun WarrantyDeviceCard(
    item: WarrantyItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showCustomer: Boolean = true,
    showMatchChip: Boolean = false
) {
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
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
            modifier = Modifier.fillMaxWidth().heightIn(min = CardDims.minHeight).padding(PosSpacing.l)
        ) {
            CardIdentity(item)
            CardStatusRow(item, showMatchChip)
            SubLine(item, showCustomer)
        }
    }
}

/** Tên sản phẩm (chính) và serial (phụ: nhỏ hơn một bậc, màu onSurfaceVariant, cách tên [PosSpacing.xs] thêm). */
@Composable
private fun CardIdentity(item: WarrantyItem) {
    val large = LocalDensity.current.fontScale >= 1.3f
    Text(
        item.productName,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = if (large) 3 else 2,
        overflow = TextOverflow.Ellipsis
    )
    Text(
        stringResource(R.string.m6_card_serial, item.serial),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 3,
        modifier = Modifier.padding(top = PosSpacing.xs)
    )
}

/** Huy hiệu trạng thái + số ngày (chữ thường đậm, không tô màu) + chip loại khớp; xuống dòng khi font lớn. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardStatusRow(item: WarrantyItem, showMatchChip: Boolean) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(PosSpacing.s),
        verticalArrangement = Arrangement.spacedBy(PosSpacing.xs),
        modifier = Modifier.fillMaxWidth()
    ) {
        WarrantyStatusBadge(item.status)
        daysText(item)?.let {
            Text(
                daysLabel(it),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterVertically)
            )
        }
        if (showMatchChip) item.matchType?.let { MatchChip(matchLabel(it)) }
    }
}

/** Dòng phụ: "Hạn … · tên khách" (nhãn "Đã xóa" không dùng màu đỏ). Không SĐT. */
@Composable
private fun SubLine(item: WarrantyItem, showCustomer: Boolean) {
    val expiry = expiryShort(item)
    val customer = item.customer
    val name = if (showCustomer) customer?.name ?: stringResource(R.string.m6_customer_walkin) else ""
    val text = when {
        expiry.isEmpty() -> name
        name.isEmpty() -> expiry
        else -> stringResource(R.string.m6_card_customer, expiry, name)
    }
    if (text.isEmpty()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, modifier = Modifier.weight(1f, fill = false))
        if (showCustomer && customer?.isDeleted == true) DeletedLabel()
    }
}

@Composable
internal fun DeletedLabel() {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Transparent,
        border = BorderStroke(CardDims.outline, MaterialTheme.colorScheme.outline),
        modifier = Modifier.clearAndSetSemantics {}
    ) {
        Text(
            stringResource(R.string.m6_customer_deleted),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = PosSpacing.s, vertical = CardDims.labelPadV)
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
            modifier = Modifier.padding(horizontal = PosSpacing.s, vertical = CardDims.labelPadV)
        )
    }
}
