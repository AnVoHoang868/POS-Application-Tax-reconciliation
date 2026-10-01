package com.pos.tax.reconciliation.ui.feature.account

import androidx.compose.ui.text.AnnotatedString
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyAmountVisualTransformation
import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyAmountVisualTransformationTest {

    private val transformation = CurrencyAmountVisualTransformation()

    @Test
    fun `empty input returns empty transformed text`() {
        val result = transformation.filter(AnnotatedString(""))
        assertEquals("", result.text.text)
    }

    @Test
    fun `single digit input returns single digit`() {
        val result = transformation.filter(AnnotatedString("5"))
        assertEquals("5", result.text.text)
    }

    @Test
    fun `three digits input returns without separator`() {
        val result = transformation.filter(AnnotatedString("500"))
        assertEquals("500", result.text.text)
    }

    @Test
    fun `four digits input formats with dot thousands separator`() {
        val result = transformation.filter(AnnotatedString("5000"))
        assertEquals("5.000", result.text.text)
    }

    @Test
    fun `eight digits input formats with multiple dot thousands separators`() {
        val result = transformation.filter(AnnotatedString("15000000"))
        assertEquals("15.000.000", result.text.text)
    }

    @Test
    fun `cursor offset mapping maps accurately at boundaries`() {
        val result = transformation.filter(AnnotatedString("15000000"))
        // Original: "15000000" (len 8)
        // Transformed: "15.000.000" (len 10)
        val mapping = result.offsetMapping

        assertEquals(0, mapping.originalToTransformed(0))
        assertEquals(0, mapping.transformedToOriginal(0))

        assertEquals(10, mapping.originalToTransformed(8))
        assertEquals(8, mapping.transformedToOriginal(10))
    }
}
