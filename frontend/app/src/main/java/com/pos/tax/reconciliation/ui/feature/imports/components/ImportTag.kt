package com.pos.tax.reconciliation.ui.feature.imports.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.theme.SemanticError
import com.pos.tax.reconciliation.ui.theme.SemanticInfo
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/** Nhãn nhỏ bo góc 7dp theo thiết kế phiếu nhập (tồn, theo lô, ngừng bán, còn nợ...). */
@Composable
internal fun ImportTag(text: String, tone: ChipTone, modifier: Modifier = Modifier) {
    val color: Color = when (tone) {
        ChipTone.Success -> SemanticSuccess
        ChipTone.Warning -> SemanticWarning
        ChipTone.Error -> SemanticError
        ChipTone.Info -> SemanticInfo
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        color = color,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(7.dp))
            .background(color.copy(alpha = 0.13f))
            .heightIn(min = 21.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}
