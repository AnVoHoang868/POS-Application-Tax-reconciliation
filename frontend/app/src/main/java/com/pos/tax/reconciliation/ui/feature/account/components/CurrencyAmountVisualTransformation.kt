package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * VisualTransformation that formats digit strings into Vietnamese Dong style
 * thousand separated strings (e.g., 1000000 -> 1.000.000) with synchronized cursor mapping.
 */
class CurrencyAmountVisualTransformation : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val originalText = text.text
        if (originalText.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val cleanDigits = originalText.filter { it.isDigit() }
        if (cleanDigits.isEmpty()) {
            return TransformedText(text, OffsetMapping.Identity)
        }

        val out = StringBuilder()
        val len = cleanDigits.length
        for (i in 0 until len) {
            out.append(cleanDigits[i])
            val remaining = len - 1 - i
            if (remaining > 0 && remaining % 3 == 0) {
                out.append('.')
            }
        }

        val formatted = out.toString()

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                if (offset <= 0) return 0
                val clampedOffset = offset.coerceAtMost(cleanDigits.length)
                var dots = 0
                val totalDots = if (len > 0) (len - 1) / 3 else 0
                val dotsAfter = (len - clampedOffset) / 3
                dots = totalDots - dotsAfter
                return (clampedOffset + dots).coerceIn(0, formatted.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                if (offset <= 0) return 0
                val clampedOffset = offset.coerceAtMost(formatted.length)
                var dotsBefore = 0
                for (i in 0 until clampedOffset) {
                    if (formatted[i] == '.') dotsBefore++
                }
                return (clampedOffset - dotsBefore).coerceIn(0, cleanDigits.length)
            }
        }

        return TransformedText(AnnotatedString(formatted), offsetMapping)
    }
}
