package com.pos.tax.reconciliation.ui.feature.tax.einvoice.setup.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Minh họa đơn giản một màn hình điện thoại: vài thanh xám và một thanh được tô nổi (phần cần bấm). Vẽ bằng Compose
 * nên không phụ thuộc ảnh chụp của SePay, theo được chế độ tối và cỡ chữ.
 *
 * @param lines số thanh trong khung (2 đến 5).
 * @param highlightIndex thanh được tô nổi, tính từ 0.
 * @param highlightLabel chữ trên thanh được tô nổi (tên nút hay mục thật trên SePay).
 */
@Composable
fun GuideIllustration(lines: Int, highlightIndex: Int, highlightLabel: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val description = stringResource(R.string.m11_guide_illustration_desc)
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = description }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(PosSpacing.s),
            modifier = Modifier
                .width(220.dp)
                .border(BorderStroke(2.dp, scheme.outline), RoundedCornerShape(PosRadius.card))
                .padding(PosSpacing.m)
                .clearAndSetSemantics { }
        ) {
            // Thanh trạng thái giả của điện thoại.
            Box(
                Modifier
                    .width(48.dp)
                    .height(6.dp)
                    .background(scheme.outlineVariant, RoundedCornerShape(PosRadius.tile))
                    .align(Alignment.CenterHorizontally)
            )
            repeat(lines.coerceIn(2, 5)) { index ->
                if (index == highlightIndex) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(32.dp)
                            .background(scheme.primaryContainer, RoundedCornerShape(PosRadius.tile))
                            .border(BorderStroke(2.dp, scheme.primary), RoundedCornerShape(PosRadius.tile))
                            .padding(horizontal = PosSpacing.s)
                    ) {
                        Text(
                            highlightLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }
                } else {
                    Box(
                        Modifier
                            .fillMaxWidth(if (index % 2 == 0) 1f else 0.7f)
                            .height(14.dp)
                            .background(scheme.surfaceVariant, RoundedCornerShape(PosRadius.tile))
                    )
                }
            }
        }
        Text(
            stringResource(R.string.m11_guide_tap_here),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.primary,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}
