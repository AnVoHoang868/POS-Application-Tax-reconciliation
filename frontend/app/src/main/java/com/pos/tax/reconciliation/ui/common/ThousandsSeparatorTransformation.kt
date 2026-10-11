package com.pos.tax.reconciliation.ui.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** Hiển thị số có dấu chấm ngăn cách hàng nghìn (1.250.000) mà giá trị lưu vẫn là chuỗi số thuần. */
object ThousandsSeparatorTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = StringBuilder()
        val originalToTransformed = IntArray(raw.length + 1)
        val transformedToOriginal = ArrayList<Int>(raw.length * 2)
        raw.forEachIndexed { index, char ->
            if (index > 0 && (raw.length - index) % GROUP_SIZE == 0) {
                out.append('.')
                transformedToOriginal.add(index)
            }
            originalToTransformed[index] = out.length
            out.append(char)
            transformedToOriginal.add(index)
        }
        originalToTransformed[raw.length] = out.length
        transformedToOriginal.add(raw.length)

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                originalToTransformed[offset.coerceIn(0, raw.length)]

            override fun transformedToOriginal(offset: Int): Int =
                transformedToOriginal[offset.coerceIn(0, transformedToOriginal.lastIndex)]
        }
        return TransformedText(AnnotatedString(out.toString()), mapping)
    }

    private const val GROUP_SIZE = 3
}
