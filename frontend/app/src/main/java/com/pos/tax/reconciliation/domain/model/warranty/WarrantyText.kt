package com.pos.tax.reconciliation.domain.model.warranty

import com.pos.tax.reconciliation.core.util.VnTime

/**
 * Hàm thuần dùng chung cho UI và ảnh chia sẻ (core/share không được import ui). Ứng dụng KHÔNG tự tính trạng thái
 * hay số ngày: chỉ ánh xạ `status` và `days_remaining` của máy chủ.
 */

/** Dòng phụ số ngày theo `status` và `days_remaining` của máy chủ (spec 8.2 mục 3, AC-M6-66). */
sealed interface DaysText {
    data class Left(val days: Int) : DaysText
    data object LeftOne : DaysText
    data object Today : DaysText
    data class Overdue(val days: Int) : DaysText
    data object Returned : DaysText
    data object NoWarranty : DaysText
}

fun daysText(item: WarrantyItem): DaysText? = when (item.status) {
    WarrantyStatus.ACTIVE, WarrantyStatus.EXPIRING -> item.daysRemaining?.let { n ->
        when {
            n <= 0 -> DaysText.Today
            n == 1 -> DaysText.LeftOne
            else -> DaysText.Left(n)
        }
    }
    WarrantyStatus.EXPIRED -> item.daysRemaining?.let { DaysText.Overdue(kotlin.math.abs(it)) }
    WarrantyStatus.RETURNED -> DaysText.Returned
    WarrantyStatus.NO_WARRANTY -> DaysText.NoWarranty
}

/** Ngày dd/MM/yyyy theo giờ Việt Nam từ chuỗi ISO UTC; rỗng khi không có. */
fun warrantyDate(iso: String?): String = VnTime.dateOf(iso)?.toDisplay().orEmpty()

/** Tên tệp ảnh chia sẻ: chỉ A-Z a-z 0-9 _ - (design 3.2.5). */
fun warrantyFileName(serial: String): String {
    val safe = serial.map { if (it.isLetterOrDigit() && it.code < 128 || it == '_' || it == '-') it else '_' }.joinToString("")
    return "bao-hanh-${safe.take(40).ifEmpty { "may" }}.png"
}
