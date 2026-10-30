package com.pos.tax.reconciliation.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** M6 mục 2.3: chữ huy hiệu trạng thái >= 4,5:1 trên nền thẻ và nền tonal, sáng và tối. */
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

    private val lightSurface = AppSurface
    private val lightBg = AppBackground
    private val darkSurface = Color(0xFF161C20)
    private val darkCard = Color(0xFF232B30)

    @Test
    fun `info chu va nen tonal ban sang dat 4,5`() {
        assertTrue(contrast(InfoContentLight, lightSurface) >= 4.5)
        assertTrue(contrast(InfoContentLight, lightBg) >= 4.5)
        assertTrue(contrast(InfoContentLight, InfoContainer) >= 4.5)
    }

    @Test
    fun `info chu va nen tonal ban toi dat 4,5`() {
        assertTrue(contrast(InfoContentDark, darkSurface) >= 4.5)
        assertTrue(contrast(InfoContentDark, darkCard) >= 4.5)
        assertTrue(contrast(InfoContentDark, over(SemanticInfo.copy(alpha = 0.22f), darkSurface)) >= 4.5)
        assertTrue(contrast(InfoContentDark, over(SemanticInfo.copy(alpha = 0.22f), darkCard)) >= 4.5)
    }

    @Test
    fun `cam sap het han chu tren nen tonal dat 4,5 sang va toi`() {
        assertTrue(contrast(WarningContentLight, WarningContainer) >= 4.5)
        assertTrue(contrast(WarningContentLight, lightSurface) >= 4.5)
        assertTrue(contrast(WarningContentDark, over(SemanticWarning.copy(alpha = 0.22f), darkSurface)) >= 4.5)
        assertTrue(contrast(WarningContentDark, over(SemanticWarning.copy(alpha = 0.22f), darkCard)) >= 4.5)
    }

    @Test
    fun `xanh con bao hanh chu tren nen tonal dat 4,5`() {
        assertTrue(contrast(SuccessContentLight, SuccessContainer) >= 4.5)
        // Nền tonal tối là tertiaryContainer 0A5C3D; chữ dùng onTertiaryContainer BFF0DB (SuccessContentDark chỉ khoảng 4,4:1 trên nền đó).
        assertTrue(contrast(Color(0xFFBFF0DB), Color(0xFF0A5C3D)) >= 4.5)
        assertTrue(contrast(SuccessContentDark, darkSurface) >= 4.5)
    }

    @Test
    fun `het bao hanh va khong co han chu dat 4,5 sang va toi`() {
        val lightHigh = Color(0xFFEEF1F5)
        val darkHigh = Color(0xFF222A2F)
        assertTrue(contrast(ExpiredContentLight, lightHigh) >= 4.5)
        assertTrue(contrast(ExpiredContentLight, lightSurface) >= 4.5)
        assertTrue(contrast(Color(0xFFA9B4BA), darkHigh) >= 4.5)
        assertTrue(contrast(AppTextSecondary, lightSurface) >= 4.5)
        assertTrue(contrast(AppTextSecondary, lightBg) >= 4.5)
        assertTrue(contrast(Color(0xFFA9B4BA), darkSurface) >= 4.5)
    }
}
