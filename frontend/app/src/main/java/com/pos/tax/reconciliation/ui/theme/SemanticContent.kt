package com.pos.tax.reconciliation.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/*
 * Màu CHỮ cho ngữ nghĩa thành công/cảnh báo (số tiền thu, dòng đối ứng): đạt tương phản 4,5:1 trên bề mặt
 * của từng giao diện. SemanticSuccess/SemanticWarning chỉ dùng cho chip, nền, biểu tượng (không đủ tương phản làm chữ).
 */
val SuccessContentLight = SuccessDark                 // 0A5C3D trên trắng: khoảng 8:1
val WarningContentLight = Color(0xFF8A5A00)           // khoảng 5,9:1 trên trắng
val SuccessContentDark = Color(0xFF4CD6A0)            // trên 161C20: khoảng 9:1
val WarningContentDark = Color(0xFFF2C262)            // trên 161C20: khoảng 10:1

@Composable
private fun isDarkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Chữ số tiền thu, trạng thái thành công. */
@Composable
fun successContent(): Color = if (isDarkSurface()) SuccessContentDark else SuccessContentLight

/** Chữ cảnh báo (dòng đối ứng hủy phiếu). */
@Composable
fun warningContent(): Color = if (isDarkSurface()) WarningContentDark else WarningContentLight

/** Loại dòng tiền cho ngôn ngữ thị giác M9 (không phụ thuộc domain; feature ánh xạ sang đây). */
enum class CashflowKind { Expense, Income, Reversal, Neutral }

/** Bốn màu của một loại dòng tiền: nhấn (nút, thanh, chấm), chữ trên nhấn, nền tonal, chữ/biểu tượng trên tonal. */
data class CashflowTone(val accent: Color, val onAccent: Color, val container: Color, val onContainer: Color)

/**
 * Màu theo loại: Chi = chàm (không đỏ), Thu = xanh lá, Đối ứng = cảnh báo, Neutral = trung tính.
 * Chữ số tiền dùng [amountTextColor], không dùng [CashflowTone.accent].
 */
@Composable
fun cashflowTone(kind: CashflowKind): CashflowTone {
    val dark = isDarkSurface()
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        CashflowKind.Expense -> if (dark) {
            CashflowTone(ExpenseAccentDark, ExpenseOnAccentDark, ExpenseContainerDark, ExpenseOnContainerDark)
        } else {
            CashflowTone(ExpenseAccentLight, ExpenseOnAccentLight, ExpenseContainerLight, ExpenseOnContainerLight)
        }
        CashflowKind.Income -> if (dark) {
            CashflowTone(scheme.tertiary, scheme.onTertiary, scheme.tertiaryContainer, scheme.onTertiaryContainer)
        } else {
            CashflowTone(SuccessDark, AppWhite, scheme.tertiaryContainer, SuccessContentLight)
        }
        CashflowKind.Reversal -> CashflowTone(
            accent = SemanticWarning,
            onAccent = scheme.onSurface,
            container = if (dark) SemanticWarning.copy(alpha = 0.22f) else WarningContainer,
            onContainer = warningContent()
        )
        CashflowKind.Neutral -> CashflowTone(
            scheme.onSurfaceVariant, scheme.surface, scheme.surfaceContainerHigh, scheme.onSurfaceVariant
        )
    }
}

/** Màu chữ số tiền: Thu xanh, Chi trung tính (C-7), đối ứng cảnh báo, phiếu hủy mờ. */
@Composable
fun amountTextColor(kind: CashflowKind, voided: Boolean = false): Color = when {
    voided -> MaterialTheme.colorScheme.onSurfaceVariant
    kind == CashflowKind.Income -> successContent()
    kind == CashflowKind.Reversal -> warningContent()
    else -> MaterialTheme.colorScheme.onSurface
}

/** Chữ thông tin (Đã trả hàng). */
@Composable
fun infoContent(): Color = if (isDarkSurface()) InfoContentDark else InfoContentLight

/** Năm trạng thái bảo hành do máy chủ trả (M6); app không tự tính. */
enum class WarrantyKind { Active, Expiring, Expired, Returned, NoWarranty }

/** Màu chữ/biểu tượng, nền và viền (null = không viền) của huy hiệu trạng thái bảo hành. */
data class WarrantyTone(val content: Color, val container: Color, val outline: Color?)

/** Tông theo trạng thái; Returned nền xanh dương nhạt có viền, NoWarranty chỉ viền (khác kiểu ba màu còn lại). */
@Composable
fun warrantyTone(kind: WarrantyKind): WarrantyTone {
    val dark = isDarkSurface()
    val scheme = MaterialTheme.colorScheme
    return when (kind) {
        WarrantyKind.Active -> WarrantyTone(if (dark) scheme.onTertiaryContainer else successContent(), scheme.tertiaryContainer, null)
        WarrantyKind.Expiring -> WarrantyTone(
            warningContent(), if (dark) SemanticWarning.copy(alpha = 0.22f) else WarningContainer, null
        )
        WarrantyKind.Expired -> WarrantyTone(if (dark) scheme.onSurfaceVariant else ExpiredContentLight, scheme.surfaceContainerHigh, null)
        WarrantyKind.Returned -> WarrantyTone(
            infoContent(), if (dark) SemanticInfo.copy(alpha = 0.22f) else InfoContainer, infoContent().copy(alpha = 0.5f)
        )
        WarrantyKind.NoWarranty -> WarrantyTone(scheme.onSurfaceVariant, Color.Transparent, scheme.outline)
    }
}

/**
 * Màu chữ cho nút vô hiệu trên nền surfaceContainerHigh (nút Tìm khi ô rỗng): đọc được >= 4,5:1, cùng giá trị với chữ
 * "Hết bảo hành" nhưng không mượn tông trạng thái.
 */
@Composable
fun readableDisabledContent(): Color =
    if (isDarkSurface()) MaterialTheme.colorScheme.onSurfaceVariant else ExpiredContentLight

/** Lớp phủ trên camera (W3): MỘT scrim chung cho Back, đèn pin, gợi ý, Nhập tay; chữ/biểu tượng trắng; nền sau camera. */
data class ScanOverlayColors(val scrim: Color, val content: Color, val backdrop: Color)

fun scanOverlayColors() = ScanOverlayColors(ScanOverlayScrim, ScanOverlayContent, ScanOverlayBackdrop)
