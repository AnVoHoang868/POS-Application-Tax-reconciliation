package com.pos.tax.reconciliation.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.pos.tax.reconciliation.R

/*
 * ============================================================
 * Inter Font Family
 * ============================================================
 *
 * Required files:
 *
 * res/font/inter_regular.ttf
 * res/font/inter_medium.ttf
 * res/font/inter_semibold.ttf
 * res/font/inter_bold.ttf
 */

val InterFontFamily = FontFamily(
    Font(
        resId = R.font.inter_regular,
        weight = FontWeight.Normal
    ),
    Font(
        resId = R.font.inter_medium,
        weight = FontWeight.Medium
    ),
    Font(
        resId = R.font.inter_semibold,
        weight = FontWeight.SemiBold
    ),
    Font(
        resId = R.font.inter_bold,
        weight = FontWeight.Bold
    )
)


/*
 * ============================================================
 * Application Typography
 * ============================================================
 */

val PosTaxTypography = Typography(

    /*
     * --------------------------------------------------------
     * Display
     * --------------------------------------------------------
     */

    displayLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.5).sp
    ),

    displayMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.4).sp
    ),

    displaySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp
    ),

    /*
     * --------------------------------------------------------
     * Headline
     * --------------------------------------------------------
     */

    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.3).sp
    ),

    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp
    ),

    headlineSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.1).sp
    ),

    /*
     * --------------------------------------------------------
     * Title
     * --------------------------------------------------------
     */

    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp
    ),

    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),

    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),

    /*
     * --------------------------------------------------------
     * Body
     * --------------------------------------------------------
     */

    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp
    ),

    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),

    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),

    /*
     * --------------------------------------------------------
     * Label
     * --------------------------------------------------------
     */

    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),

    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),

    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    )
)
/**
 * Kiểu chữ số tiền M9: đọc từ MaterialTheme.typography (không fontSize rời), thêm chữ số cùng bề rộng ("tnum").
 * Không đổi [PosTaxTypography].
 */
object MoneyTextStyles {
    private const val TABULAR = "tnum"

    /** Ô số tiền S2, số tiền biên lai S3, hộp xác nhận, tồn cuối kỳ S6. */
    @androidx.compose.runtime.Composable
    fun hero(): TextStyle = androidx.compose.material3.MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = TABULAR)

    /** Tổng chênh lệch S1. */
    @androidx.compose.runtime.Composable
    fun large(): TextStyle = androidx.compose.material3.MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = TABULAR)

    /** Thẻ thu/chi S6, tổng chi/thu S1. */
    @androidx.compose.runtime.Composable
    fun medium(): TextStyle = androidx.compose.material3.MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = TABULAR)

    /** Số tiền ở hàng phiếu, dòng sổ cái, timeline. */
    @androidx.compose.runtime.Composable
    fun row(): TextStyle = androidx.compose.material3.MaterialTheme.typography.titleMedium.copy(
        fontWeight = FontWeight.Bold, fontFeatureSettings = TABULAR
    )

    /** "Số dư sau", tổng ngày. */
    @androidx.compose.runtime.Composable
    fun small(): TextStyle = androidx.compose.material3.MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR)
}
