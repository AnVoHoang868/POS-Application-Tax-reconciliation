package com.pos.tax.reconciliation.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** CR-M9-04: chữ số tiền (thu, đối ứng) đạt tương phản WCAG 4,5:1 ở cả giao diện sáng và tối. */
class SemanticContentContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private val lightSurfaces = listOf(AppSurface, AppBackground, Color(0xFFF3F5F8), AppSurfaceVariant)
    private val darkSurfaces = listOf(Color(0xFF161C20), Color(0xFF0F1417), Color(0xFF1A2125), Color(0xFF232B30))

    @Test
    fun `chu thu va doi ung tren giao dien sang dat 4,5 den 1`() {
        lightSurfaces.forEach { bg ->
            assertTrue("success/$bg", contrast(SuccessContentLight, bg) >= 4.5)
            assertTrue("warning/$bg", contrast(WarningContentLight, bg) >= 4.5)
        }
    }

    @Test
    fun `chu thu va doi ung tren giao dien toi dat 4,5 den 1`() {
        darkSurfaces.forEach { bg ->
            assertTrue("success/$bg", contrast(SuccessContentDark, bg) >= 4.5)
            assertTrue("warning/$bg", contrast(WarningContentDark, bg) >= 4.5)
        }
    }

    @Test
    fun `mau chip cu SemanticSuccess khong du lam chu tren nen sang, nen dung mau content`() {
        assertTrue(contrast(SemanticSuccess, AppSurface) < 4.5)
        assertTrue(contrast(SemanticWarning, AppSurface) < 4.5)
    }
}

/** Token Chi (chàm): chữ >= 4,5:1 và biểu tượng/hình >= 3:1, cả hai giao diện (Q-10). */
class ExpenseTokensContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private val light = listOf(AppSurface, AppBackground, Color(0xFFF3F5F8))
    private val dark = listOf(Color(0xFF161C20), Color(0xFF0F1417), Color(0xFF1A2125))

    @Test
    fun `chu tren nen nut va nen tonal Chi dat 4,5 den 1`() {
        assertTrue(contrast(ExpenseOnAccentLight, ExpenseAccentLight) >= 4.5)
        assertTrue(contrast(ExpenseOnAccentDark, ExpenseAccentDark) >= 4.5)
        assertTrue(contrast(ExpenseOnContainerLight, ExpenseContainerLight) >= 4.5)
        assertTrue(contrast(ExpenseOnContainerDark, ExpenseContainerDark) >= 4.5)
    }

    @Test
    fun `thanh va bieu tuong Chi tren be mat dat 3 den 1`() {
        light.forEach { assertTrue("light/$it", contrast(ExpenseAccentLight, it) >= 3.0) }
        dark.forEach { assertTrue("dark/$it", contrast(ExpenseAccentDark, it) >= 3.0) }
    }

    @Test
    fun `thu tren nen tonal va nut dat 4,5 den 1`() {
        assertTrue(contrast(SuccessContentLight, Color(0xFFE7F6EF)) >= 4.5)
        assertTrue(contrast(Color(0xFFBFF0DB), Color(0xFF0A5C3D)) >= 4.5)
        assertTrue(contrast(AppWhite, SuccessDark) >= 4.5)
    }
}

/** M9P-BUG-01 / OBS-04: huy hiệu "ĐÃ HỦY" (chữ đỏ trên nền đỏ 13%) và nút nguy hiểm (chữ trắng trên đỏ) >= 4,5:1. */
class ErrorTokensContrastTest {
    private fun contrast(a: Color, b: Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    /** Nền chip: màu chữ pha 13% lên bề mặt (giống AppStatusChip). */
    private fun chipBackground(fg: Color, surface: Color): Color = Color(
        red = surface.red * 0.87f + fg.red * 0.13f,
        green = surface.green * 0.87f + fg.green * 0.13f,
        blue = surface.blue * 0.87f + fg.blue * 0.13f
    )

    private val light = listOf(AppSurface, AppBackground, Color(0xFFF3F5F8))
    private val dark = listOf(Color(0xFF161C20), Color(0xFF0F1417), Color(0xFF1A2125))
    private val darkError = Color(0xFFFF8A84)
    private val darkOnError = Color(0xFF4A0E0B)

    @Test
    fun `huy hieu da huy va nut nguy hiem dat 4,5 den 1 giao dien sang`() {
        light.forEach { s ->
            assertTrue("chip/$s", contrast(ErrorAccessibleLight, chipBackground(ErrorAccessibleLight, s)) >= 4.5)
            assertTrue("text/$s", contrast(ErrorAccessibleLight, s) >= 4.5)
        }
        assertTrue(contrast(AppWhite, ErrorAccessibleLight) >= 4.5)
    }

    @Test
    fun `huy hieu da huy va nut nguy hiem dat 4,5 den 1 giao dien toi`() {
        dark.forEach { s ->
            assertTrue("chip/$s", contrast(darkError, chipBackground(darkError, s)) >= 4.5)
        }
        assertTrue(contrast(darkOnError, darkError) >= 4.5)
        assertTrue(contrast(Color(0xFFFFD9D6), Color(0xFF5C1F1C)) >= 4.5)
    }
}
