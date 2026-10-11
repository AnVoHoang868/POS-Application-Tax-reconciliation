package com.pos.tax.reconciliation.ui.common

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class ThousandsSeparatorTransformationTest {

    private fun format(raw: String) = ThousandsSeparatorTransformation.filter(AnnotatedString(raw))

    @Test
    fun `them dau cham ngan cach hang nghin`() {
        assertEquals("1.250.000", format("1250000").text.text)
        assertEquals("999", format("999").text.text)
        assertEquals("1.000", format("1000").text.text)
        assertEquals("", format("").text.text)
    }

    @Test
    fun `anh xa vi tro con tro hai chieu`() {
        val result = format("1250000")
        // "1.250.000": con trỏ trước ký tự gốc thứ 2 nằm sau dấu chấm (vị trí 2); trước ký tự thứ 3 là vị trí 3.
        assertEquals(2, result.offsetMapping.originalToTransformed(1))
        assertEquals(3, result.offsetMapping.originalToTransformed(2))
        assertEquals(9, result.offsetMapping.originalToTransformed(7))
        assertEquals(2, result.offsetMapping.transformedToOriginal(3))
        assertEquals(7, result.offsetMapping.transformedToOriginal(9))
    }
}
