package com.pos.tax.reconciliation.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * ============================================================
 * Brand Colors
 * ============================================================
 */

val BrandPrimary = Color(0xFF087E8B)
val BrandPrimaryDark = Color(0xFF075C66)

val BrandSecondary = Color(0xFF3A7CA5)
val BrandSecondaryDark = Color(0xFF123B50)


/*
 * Màu cho đầu trang thương hiệu của nhóm màn xác thực (luôn là nền teal đậm ở cả sáng/tối).
 */
val BrandDeep = Color(0xFF053F47)
val BrandGlow = Color(0xFF12A9B8)
val BrandAccent = Color(0xFFF5B544)
val OnBrandMuted = Color(0xFFCFEEF1)
val SuccessDark = Color(0xFF0A5C3D)


/*
 * ============================================================
 * Semantic Colors
 * ============================================================
 *
 * These colors are used across the application for business
 * states such as payment, reconciliation, stock and errors.
 */

val SemanticSuccess = Color(0xFF16A36A)
val SemanticWarning = Color(0xFFE9A23B)
val SemanticError = Color(0xFFD9534F)

/** Đỏ chữ/nút nguy hiểm ở giao diện sáng: >= 4,5:1 trên trắng, trên nền xám nhạt và trên nền chip đỏ 13%. */
val ErrorAccessibleLight = Color(0xFFB3302C)
val SemanticInfo = Color(0xFF3A8DDE)


/*
 * ============================================================
 * Semantic Containers
 * ============================================================
 *
 * Light backgrounds for badges, alerts and status surfaces.
 */

val SuccessContainer = Color(0xFFE7F6EF)
val WarningContainer = Color(0xFFFFF4DD)
val ErrorContainer = Color(0xFFFDE9E8)
val InfoContainer = Color(0xFFE8F3FB)

/** Chữ/biểu tượng thông tin (trạng thái "Đã trả hàng"): >= 4,5:1 trên nền sáng và nền tonal. */
val InfoContentLight = Color(0xFF1F5F9E)
val InfoContentDark = Color(0xFF8CC4F5)

/** Chữ trạng thái "Hết bảo hành" trên nền xám nhạt (onSurfaceVariant chỉ đạt khoảng 4,4:1 trên nền đó). */
val ExpiredContentLight = Color(0xFF4F5A6E)

/** Lớp phủ màn quét camera (cố định ở cả hai giao diện vì nằm trên hình camera): scrim đen 55%, chữ trắng, nền đen. */
val ScanOverlayScrim = Color(0x8C000000)
val ScanOverlayContent = Color(0xFFFFFFFF)
val ScanOverlayBackdrop = Color(0xFF000000)


/*
 * ============================================================
 * Application Surfaces
 * ============================================================
 */

val AppBackground = Color(0xFFF7F8FA)
val AppSurface = Color(0xFFFFFFFF)

val AppSurfaceVariant = Color(0xFFF0F2F5)

val AppOutline = Color(0xFFD9DEE5)
val AppOutlineVariant = Color(0xFFE5E8EC)


/*
 * ============================================================
 * Text
 * ============================================================
 */

val AppTextPrimary = Color(0xFF172033)
val AppTextSecondary = Color(0xFF657084)
val AppTextTertiary = Color(0xFF8A94A6)
val AppTextDisabled = Color(0xFFB6BDC8)


/*
 * ============================================================
 * Utility
 * ============================================================
 */

val AppWhite = Color(0xFFFFFFFF)
val AppTransparent = Color.Transparent


/*
 * ============================================================
 * Avatar
 * ============================================================
 *
 * Màu nhấn cho ảnh đại diện chữ cái (khách hàng...). Dùng với độ trong suốt thấp làm nền,
 * màu đặc làm chữ nên đọc được ở cả giao diện sáng và tối.
 */

val AvatarTeal = Color(0xFF087E8B)
val AvatarBlue = Color(0xFF3A7CA5)
val AvatarPurple = Color(0xFF7B5EA7)
val AvatarOrange = Color(0xFFD9822B)
val AvatarPink = Color(0xFFC2548A)
val AvatarGreen = Color(0xFF3F9F6B)
val AvatarPalette = listOf(AvatarTeal, AvatarBlue, AvatarPurple, AvatarOrange, AvatarPink, AvatarGreen)


/*
 * ============================================================
 * Material 3 Light Color Scheme
 * ============================================================
 *
 * Keep all Material color mapping in Color.kt.
 * Theme.kt should not contain hardcoded color values.
 */


/*
 * ============================================================
 * Chi (M9) - tông chàm
 * ============================================================
 *
 * Chi KHÔNG dùng đỏ (đỏ chỉ cho lỗi, xóa, hủy; quyết định C-7). Tông chàm chỉ dùng cho biểu tượng, nút, thanh,
 * chấm timeline; chữ số tiền Chi vẫn là onSurface. Đo tương phản WCAG trong ExpenseTokensContrastTest.
 */

val ExpenseAccentLight = Color(0xFF4B55C8)
val ExpenseAccentDark = Color(0xFFA5ADFF)
val ExpenseOnAccentLight = Color(0xFFFFFFFF)
val ExpenseOnAccentDark = Color(0xFF1A1F5C)
val ExpenseContainerLight = Color(0xFFE8EAFB)
val ExpenseContainerDark = Color(0xFF2B3270)
val ExpenseOnContainerLight = Color(0xFF2E3690)
val ExpenseOnContainerDark = Color(0xFFDDE0FF)
