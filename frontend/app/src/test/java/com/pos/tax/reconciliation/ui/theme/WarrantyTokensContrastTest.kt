package com.pos.tax.reconciliation.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M6 mục 2.3: chữ huy hiệu trạng thái >= 4,5:1 trên nền thẻ và nền tonal, sáng và tối. Màu nền/chữ chung đọc từ
 * PosTaxLightColorScheme / PosTaxDarkColorScheme (không hex rời), nên đổi token là test theo.
 */
class WarrantyTokensContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun over(fg: Color, bg: Color): Color = Color(
        red = bg.red * (1 - fg.alpha) + fg.red * fg.alpha,
        green = bg.green * (1 - fg.alpha) + fg.green * fg.alpha,
        blue = bg.blue * (1 - fg.alpha) + fg.blue * fg.alpha
    )

    private val light = PosTaxLightColorScheme
    private val dark = PosTaxDarkColorScheme

    private val lightSurface = light.surface
    private val lightBg = light.background
    private val lightHigh = light.surfaceContainerHigh
    private val darkSurface = dark.surface
    private val darkHigh = dark.surfaceContainerHigh

    /** Nền thẻ tối: thẻ thường (surfaceContainer) và thẻ nổi (surfaceContainerHigh) của AppSurfaceCard. */
    private val darkCards = listOf(dark.surfaceContainer, dark.surfaceContainerHigh)

    @Test
    fun `info chu va nen tonal ban sang dat 4,5`() {
        assertTrue(contrast(InfoContentLight, lightSurface) >= 4.5)
        assertTrue(contrast(InfoContentLight, lightBg) >= 4.5)
        assertTrue(contrast(InfoContentLight, InfoContainer) >= 4.5)
    }

    @Test
    fun `info chu va nen tonal ban toi dat 4,5`() {
        assertTrue(contrast(InfoContentDark, darkSurface) >= 4.5)
        assertTrue(contrast(InfoContentDark, over(SemanticInfo.copy(alpha = 0.22f), darkSurface)) >= 4.5)
        darkCards.forEach { card ->
            assertTrue(contrast(InfoContentDark, card) >= 4.5)
            assertTrue(contrast(InfoContentDark, over(SemanticInfo.copy(alpha = 0.22f), card)) >= 4.5)
        }
    }

    @Test
    fun `cam sap het han chu tren nen tonal dat 4,5 sang va toi`() {
        assertTrue(contrast(WarningContentLight, WarningContainer) >= 4.5)
        assertTrue(contrast(WarningContentLight, lightSurface) >= 4.5)
        assertTrue(contrast(WarningContentDark, over(SemanticWarning.copy(alpha = 0.22f), darkSurface)) >= 4.5)
        darkCards.forEach { card ->
            assertTrue(contrast(WarningContentDark, over(SemanticWarning.copy(alpha = 0.22f), card)) >= 4.5)
        }
    }

    @Test
    fun `xanh con bao hanh chu tren nen tonal dat 4,5`() {
        assertTrue(contrast(SuccessContentLight, SuccessContainer) >= 4.5)
        // Nền tonal tối là tertiaryContainer; chữ dùng onTertiaryContainer (SuccessContentDark chỉ khoảng 4,4:1 trên nền đó).
        assertTrue(contrast(dark.onTertiaryContainer, dark.tertiaryContainer) >= 4.5)
        assertTrue(contrast(SuccessContentDark, darkSurface) >= 4.5)
    }

    @Test
    fun `anh chia se pill trang thai va chu mo tren nen sang dat 4,5`() {
        val c = com.pos.tax.reconciliation.ui.feature.warranty.warrantyShareColors()
        fun col(argb: Int) = Color(argb)
        assertTrue(contrast(col(c.active), col(c.activeContainer)) >= 4.5)
        assertTrue(contrast(col(c.expiring), col(c.expiringContainer)) >= 4.5)
        assertTrue(contrast(col(c.returned), col(c.returnedContainer)) >= 4.5)
        assertTrue(contrast(col(c.neutral), col(c.neutralContainer)) >= 4.5)
        assertTrue(contrast(col(c.ink), col(c.background)) >= 4.5)
        assertTrue(contrast(col(c.muted), col(c.background)) >= 4.5)
    }

    @Test
    fun `nut Tim vo hieu va scrim quet dat 4,5`() {
        // Chữ nút Tìm vô hiệu (readableDisabledContent): ExpiredContentLight (sáng) / onSurfaceVariant (tối) trên surfaceContainerHigh.
        assertTrue(contrast(ExpiredContentLight, lightHigh) >= 4.5)
        assertTrue(contrast(dark.onSurfaceVariant, darkHigh) >= 4.5)
        // Chữ trắng trên scrim đen 55% đặt trên nền camera sáng nhất (trắng): vẫn >= 4,5.
        assertTrue(contrast(ScanOverlayContent, over(ScanOverlayScrim, Color.White)) >= 4.5)
    }

    @Test
    fun `het bao hanh va khong co han chu dat 4,5 sang va toi`() {
        assertTrue(contrast(ExpiredContentLight, lightHigh) >= 4.5)
        assertTrue(contrast(ExpiredContentLight, lightSurface) >= 4.5)
        assertTrue(contrast(dark.onSurfaceVariant, darkHigh) >= 4.5)
        assertTrue(contrast(AppTextSecondary, lightSurface) >= 4.5)
        assertTrue(contrast(AppTextSecondary, lightBg) >= 4.5)
        assertTrue(contrast(dark.onSurfaceVariant, darkSurface) >= 4.5)
    }

    @Test
    fun `serial the W1 mau onSurfaceVariant dat 4,5 tren nen the sang va toi`() {
        assertTrue(contrast(light.onSurfaceVariant, lightSurface) >= 4.5)
        assertTrue(contrast(dark.onSurfaceVariant, darkSurface) >= 4.5)
        darkCards.forEach { assertTrue(contrast(dark.onSurfaceVariant, it) >= 4.5) }
    }
}
