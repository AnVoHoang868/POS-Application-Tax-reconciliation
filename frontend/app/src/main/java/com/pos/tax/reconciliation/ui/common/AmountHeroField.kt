package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.cashflowTone

/**
 * Ô số tiền cỡ hero: nền tonal theo loại, chữ ~32sp căn giữa, định dạng ngàn ngay khi gõ, đơn vị "đ" cạnh số.
 * Hành vi nhập giữ như AppTextField: bàn phím số, chạm vào ô đã có số thì chọn hết, chỉ giữ chữ số, giới hạn [maxLength].
 * Viền: 0 khi nghỉ, 2dp accent khi có tiêu điểm, 2dp error khi lỗi (chữ lỗi ngay dưới khối).
 * [footer] là chỗ cho chip cộng nhanh nằm trong khối.
 */
@Composable
fun AmountHeroField(
    value: String,
    onValueChange: (String) -> Unit,
    kind: CashflowKind,
    label: String,
    unit: String,
    placeholder: String,
    amountDescription: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    helper: String? = null,
    enabled: Boolean = true,
    maxLength: Int = MoneyInput.MAX_DIGITS,
    onDone: (() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null
) {
    val tone = cashflowTone(kind)
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    val border = when {
        error != null -> BorderStroke(2.dp, scheme.error)
        focused -> BorderStroke(2.dp, tone.accent)
        else -> null
    }
    val container = tone.container.copy(alpha = 0.55f).compositeOver(scheme.background)
    // Co chữ theo độ dài số và cỡ chữ hệ thống để 14 chữ số vẫn vừa khung (tối thiểu 60%).
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    val shown = value.length + (value.length - 1).coerceAtLeast(0) / 3
    val scale = (HERO_CAPACITY / (shown.coerceAtLeast(1) * fontScale)).coerceIn(0.6f, 1f)
    val base = MoneyTextStyles.hero()
    val heroStyle = base.copy(fontSize = base.fontSize * scale, lineHeight = base.lineHeight * scale)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = RoundedCornerShape(PosRadius.card), color = container, border = border, modifier = Modifier.fillMaxWidth()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp)
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = tone.onContainer, fontWeight = FontWeight.SemiBold)
                val unitStyle = SpanStyle(fontSize = MaterialTheme.typography.titleLarge.fontSize, color = tone.onContainer)
                BasicTextField(
                    value = field,
                    onValueChange = { new ->
                        val digits = new.text.filter { it in '0'..'9' }.take(maxLength)
                        field = if (digits == new.text) new else TextFieldValue(digits, TextRange(digits.length))
                        if (digits != value) onValueChange(digits)
                    },
                    enabled = enabled,
                    singleLine = true,
                    textStyle = heroStyle.copy(color = scheme.onSurface, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(tone.accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }, onNext = { onDone?.invoke() }),
                    visualTransformation = remember(unit, unitStyle) { ThousandsWithUnitTransformation("\u00A0$unit", unitStyle) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { state ->
                            focused = state.isFocused
                            if (state.isFocused && field.text.isNotEmpty()) field = field.copy(selection = TextRange(0, field.text.length))
                        }
                        .semantics { contentDescription = amountDescription },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            if (field.text.isEmpty()) {
                                Text(
                                    "$placeholder\u00A0$unit",
                                    style = heroStyle,
                                    color = scheme.onSurface.copy(alpha = 0.38f),
                                    textAlign = TextAlign.Center
                                )
                            }
                            inner()
                        }
                    }
                )
                footer?.invoke(this)
            }
        }
        if (error != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(start = 4.dp)) {
                Icon(Icons.Default.Error, contentDescription = null, tint = scheme.error, modifier = Modifier.width(16.dp))
                Text(error, style = MaterialTheme.typography.labelLarge, color = scheme.error)
            }
        } else if (helper != null && focused) {
            Text(helper, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

private const val HERO_CAPACITY = 10f

/**
 * Dấu chấm ngàn cho số tiền kèm hậu tố đơn vị nhỏ hơn ("1.500.000 đ"): hậu tố chỉ để hiển thị, con trỏ không bao giờ
 * đứng sau nó (chỉ thêm khi đã có số).
 */
private class ThousandsWithUnitTransformation(private val suffix: String, private val suffixStyle: SpanStyle) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.text.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val base = ThousandsSeparatorTransformation.filter(text)
        val combined = buildAnnotatedString {
            append(base.text)
            withStyle(suffixStyle) { append(suffix) }
        }
        val baseLength = base.text.length
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = base.offsetMapping.originalToTransformed(offset)
            override fun transformedToOriginal(offset: Int): Int =
                if (offset >= baseLength) text.length else base.offsetMapping.transformedToOriginal(offset)
        }
        return TransformedText(combined, mapping)
    }
}
