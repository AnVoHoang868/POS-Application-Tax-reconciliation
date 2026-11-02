package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration

/** Khoảng trắng không ngắt: "đ" luôn dính số, không bao giờ tách xuống dòng riêng. */
fun String.keepCurrencyTogether(): String = replace(" đ", " đ")

/**
 * Hiển thị số tiền. [autoSize] co chữ theo bước 0,05 tới [minScale] khi tràn, rồi mới cho xuống dòng (không bao giờ cắt "…").
 * [semanticsText] thay nội dung đọc cho trình đọc màn hình (giá trị đích khi số đang đếm lên).
 */
@Composable
fun MoneyText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    strikethrough: Boolean = false,
    autoSize: Boolean = false,
    minScale: Float = 0.6f,
    textAlign: TextAlign? = null,
    semanticsText: String? = null,
    fillWidth: Boolean = false
) {
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    val atMin = scale <= minScale
    val semantic = if (semanticsText != null) {
        Modifier.clearAndSetSemantics { contentDescription = semanticsText }
    } else Modifier
    Box(modifier.then(semantic)) {
        Text(
            text = text.keepCurrencyTogether(),
            style = if (autoSize && scale < 1f) style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale) else style,
            color = color,
            textAlign = textAlign,
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
            textDecoration = if (strikethrough) TextDecoration.LineThrough else null,
            maxLines = if (autoSize && !atMin) 1 else Int.MAX_VALUE,
            softWrap = !autoSize || atMin,
            onTextLayout = { if (autoSize && it.hasVisualOverflow && scale > minScale) scale = (scale - 0.05f).coerceAtLeast(minScale) }
        )
    }
}
