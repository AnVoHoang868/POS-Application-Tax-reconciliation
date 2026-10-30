package com.pos.tax.reconciliation.ui.feature.warranty


import com.pos.tax.reconciliation.domain.model.warranty.WarrantyCustomer
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyItem
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyMatchType
import com.pos.tax.reconciliation.domain.model.warranty.WarrantyStatus
import com.pos.tax.reconciliation.domain.model.warranty.daysText
import com.pos.tax.reconciliation.ui.theme.WarrantyKind

/** Hàm thuần định dạng/nhóm cho M6. Ứng dụng KHÔNG tự tính trạng thái hay số ngày: chỉ ánh xạ giá trị máy chủ trả. */

fun WarrantyStatus.toKind(): WarrantyKind = when (this) {
    WarrantyStatus.ACTIVE -> WarrantyKind.Active
    WarrantyStatus.EXPIRING -> WarrantyKind.Expiring
    WarrantyStatus.EXPIRED -> WarrantyKind.Expired
    WarrantyStatus.RETURNED -> WarrantyKind.Returned
    WarrantyStatus.NO_WARRANTY -> WarrantyKind.NoWarranty
}


/** SĐT nhóm chữ số: 10 số "0912 345 678", 11 số "0912 345 6789"; dạng khác giữ nguyên. */
fun formatPhone(phone: String?): String {
    val raw = phone?.trim().orEmpty()
    val digits = raw.filter { it.isDigit() }
    if (raw.isEmpty() || raw.startsWith("+") || digits.length !in 10..11 || digits.length != raw.count { !it.isWhitespace() }) return raw
    return buildString {
        append(digits.substring(0, 4)).append(' ').append(digits.substring(4, 7)).append(' ').append(digits.substring(7))
    }
}

/** Tiêu đề nhóm của kết quả tìm (design 3.1.6). */
sealed interface ResultHeader {
    data object None : ResultHeader
    data class Customer(val customer: WarrantyCustomer, val lastSoldAt: String) : ResultHeader
    data class Invoice(val invoiceCode: String, val soldAt: String) : ResultHeader
}

fun resultHeader(items: List<WarrantyItem>): ResultHeader {
    if (items.isEmpty()) return ResultHeader.None
    val first = items.first()
    if (items.all { it.matchType == WarrantyMatchType.PHONE }) {
        val c = first.customer
        if (c != null && items.all { it.customer?.id == c.id }) return ResultHeader.Customer(c, first.soldAt)
    }
    if (items.all { it.matchType == WarrantyMatchType.INVOICE_CODE } && items.all { it.invoiceCode == first.invoiceCode }) {
        return ResultHeader.Invoice(first.invoiceCode, first.soldAt)
    }
    return ResultHeader.None
}

/** Chip loại khớp chỉ hiện khi kết quả có nhiều hơn một loại (chuỗi mơ hồ, UC-M6-01 A5). */
fun showMatchChips(items: List<WarrantyItem>): Boolean = items.mapNotNull { it.matchType }.distinct().size > 1

/** Đếm "còn bảo hành" (ACTIVE + EXPIRING) và "hết bảo hành" (EXPIRED) cho dòng tóm tắt; null khi trang chỉ có một nhóm. */
data class StatusMix(val inWarranty: Int, val expired: Int)

fun statusMix(items: List<WarrantyItem>): StatusMix? {
    val inW = items.count { it.status == WarrantyStatus.ACTIVE || it.status == WarrantyStatus.EXPIRING }
    val ex = items.count { it.status == WarrantyStatus.EXPIRED }
    return if (inW > 0 && ex > 0) StatusMix(inW, ex) else null
}

/** Các mệnh đề đọc của thẻ thiết bị theo trạng thái (hàm thuần để kiểm thử; lời đọc do tầng UI dựng). */
enum class SpeechPart { Product, Serial, Status, Days, ReturnedNote, Expires, Bought, Customer, Phone, Match }

fun cardSpeechParts(item: WarrantyItem): List<SpeechPart> = buildList {
    add(SpeechPart.Product); add(SpeechPart.Serial); add(SpeechPart.Status)
    when (item.status) {
        WarrantyStatus.RETURNED -> add(SpeechPart.ReturnedNote)
        // Không hạn: nhãn trạng thái đã đủ, không có "hết hạn ngày".
        WarrantyStatus.NO_WARRANTY -> Unit
        else -> {
            if (daysText(item) != null) add(SpeechPart.Days)
            if (!item.warrantyEndDate.isNullOrBlank()) add(SpeechPart.Expires)
        }
    }
    add(SpeechPart.Bought); add(SpeechPart.Customer)
    // Khách lẻ, khách đã xóa (phone null) hoặc rỗng: bỏ mệnh đề số điện thoại.
    if (!item.customer?.phone.isNullOrBlank()) add(SpeechPart.Phone)
    if (item.matchType != null) add(SpeechPart.Match)
}
