package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.cashflowTone

enum class Emphasis { Solid, Tonal }

/**
 * Nút Chi / Thu: màu cố định theo loại ở sáng và tối, cùng độ nổi. Vô hiệu giữ viền accent mờ để vẫn nhận ra loại.
 * Font lớn (>= 1,3): biểu tượng nằm TRÊN chữ, nút tự cao thêm, không để biểu tượng lệch.
 */
@Composable
fun CashflowActionButton(
    kind: CashflowKind,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    emphasis: Emphasis = Emphasis.Solid,
    height: Dp = 56.dp
) {
    val tone = cashflowTone(kind)
    val scheme = MaterialTheme.colorScheme
    val container = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.12f)
        emphasis == Emphasis.Solid -> tone.accent
        else -> tone.container
    }
    val content = when {
        !enabled -> scheme.onSurface.copy(alpha = 0.38f)
        emphasis == Emphasis.Solid -> tone.onAccent
        else -> tone.onContainer
    }
    val source = remember { MutableInteractionSource() }
    val haptics = rememberCashbookHaptics()
    val stacked = LocalDensity.current.fontScale >= 1.3f
    Surface(
        onClick = { haptics.tick(); onClick() },
        enabled = enabled && !loading,
        interactionSource = source,
        shape = RoundedCornerShape(50),
        color = container,
        contentColor = content,
        modifier = modifier.heightIn(min = height).pressScale(source, 0.97f)
    ) {
        if (stacked) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            ) { ButtonContent(kind, text, loading, content) }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            ) { ButtonContent(kind, text, loading, content) }
        }
    }
}

@Composable
private fun ButtonContent(kind: CashflowKind, text: String, loading: Boolean, color: Color) {
    if (loading) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = color)
    } else {
        Icon(cashflowIcon(kind), contentDescription = null, modifier = Modifier.size(20.dp))
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center
    )
}
