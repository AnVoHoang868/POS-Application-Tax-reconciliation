package com.pos.tax.reconciliation.ui.feature.cashbook.list.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.MoneyInput
import com.pos.tax.reconciliation.core.util.VnTime
import com.pos.tax.reconciliation.domain.model.cashbook.Expense
import com.pos.tax.reconciliation.domain.model.cashbook.ExpenseType
import com.pos.tax.reconciliation.ui.common.CashflowIconTile
import com.pos.tax.reconciliation.ui.common.LocalReduceMotion
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.cashflowIcon
import com.pos.tax.reconciliation.ui.common.pressScale
import com.pos.tax.reconciliation.ui.feature.cashbook.components.CashbookStatusBadge
import com.pos.tax.reconciliation.ui.feature.cashbook.components.StatusBadgeKind
import com.pos.tax.reconciliation.ui.feature.cashbook.components.formatSignedAmount
import com.pos.tax.reconciliation.ui.feature.cashbook.components.toKind
import com.pos.tax.reconciliation.ui.feature.cashbook.list.GroupPosition
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.amountTextColor
import com.pos.tax.reconciliation.ui.theme.cashflowTone

/** Bo góc theo vị trí trong thẻ chung của ngày: đầu bo trên, cuối bo dưới, giữa vuông. */
internal fun groupShape(position: GroupPosition): Shape {
    val r = PosRadius.card
    return when (position) {
        GroupPosition.Only -> RoundedCornerShape(r)
        GroupPosition.First -> RoundedCornerShape(topStart = r, topEnd = r)
        GroupPosition.Last -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
        GroupPosition.Middle -> RoundedCornerShape(0.dp)
    }
}

/**
 * Hàng phiếu trong thẻ chung của ngày (không viền riêng từng hàng): tile theo loại, tên danh mục và
 * "tài khoản · giờ" ở giữa, số tiền có dấu và mã phiếu ở bên phải. Font lớn: tên xuống 2 dòng, từ 1,6 số tiền xuống
 * dưới tên. Cả hàng là vùng chạm >= 64dp.
 */
@Composable
internal fun ExpenseRowCard(
    expense: Expense,
    position: GroupPosition,
    showIncomePrefix: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val kind = expense.type.toKind()
    val tone = cashflowTone(kind)
    val reduce = LocalReduceMotion.current
    val fontScale = LocalDensity.current.fontScale
    val shape = groupShape(position)
    val base = if (dark) scheme.surfaceContainer else scheme.surface
    val flash by animateColorAsState(
        if (highlighted) tone.container.copy(alpha = 0.5f) else Color.Transparent,
        tween(if (reduce) 0 else if (highlighted) 150 else 750), label = "rowFlash"
    )
    val source = remember { MutableInteractionSource() }
    val typeLabel = stringResource(if (expense.type == ExpenseType.EXPENSE) R.string.m9_type_expense else R.string.m9_type_income)
    val amountText = formatSignedAmount(expense.type, expense.amount)
    val time = VnTime.formatTime(expense.expenseTime)
    val state = stringResource(if (expense.isVoided) R.string.m9_status_voided else R.string.m9_status_active)
    val description = stringResource(
        R.string.m9_list_row_desc_full, typeLabel, expense.category.name,
        MoneyInput.format(expense.amount).removeSuffix(" đ"), expense.account.name, time, expense.code, state
    )
    val openLabel = stringResource(R.string.m9_list_row_open)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .pressScale(source)
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), onClickLabel = openLabel, onClick = onClick)
            .drawBehind { drawRect(base); drawRect(flash) }
            .groupOutline(position, if (dark) null else scheme.outlineVariant, inset = 68f, divider = scheme.outlineVariant)
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .clearAndSetSemantics { contentDescription = description }
    ) {
        val tileKind = if (expense.isVoided) CashflowKind.Neutral else kind
        CashflowIconTile(tileKind, size = 40.dp, iconOverride = cashflowIcon(kind))
        if (fontScale >= 1.3f) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RowName(expense, fontScale)
                RowSubtitle(expense, time, showIncomePrefix)
                RowAmount(expense, amountText, horizontalAlign = false)
                RowTail(expense)
            }
        } else {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                RowName(expense, fontScale)
                RowSubtitle(expense, time, showIncomePrefix)
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.widthIn(min = 96.dp)) {
                RowAmount(expense, amountText, horizontalAlign = true)
                RowTail(expense)
            }
        }
    }
}

@Composable
private fun RowName(expense: Expense, fontScale: Float) {
    Text(
        expense.category.name,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = if (fontScale >= 1.3f) 2 else 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun RowSubtitle(expense: Expense, time: String, showIncomePrefix: Boolean) {
    val base = "${expense.account.name} · $time"
    val text = if (showIncomePrefix && expense.type == ExpenseType.OTHER_INCOME) {
        stringResource(R.string.m9_list_income_prefix, base)
    } else base
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun RowAmount(expense: Expense, amountText: String, horizontalAlign: Boolean) {
    MoneyText(
        text = amountText,
        style = MoneyTextStyles.row(),
        color = amountTextColor(expense.type.toKind(), expense.isVoided),
        strikethrough = expense.isVoided,
        textAlign = if (horizontalAlign) androidx.compose.ui.text.style.TextAlign.End else null
    )
}

/** Mã phiếu nhỏ (không cắt); phiếu hủy hiện huy hiệu "ĐÃ HỦY" thay mã. */
@Composable
private fun RowTail(expense: Expense) {
    if (expense.isVoided) {
        CashbookStatusBadge(StatusBadgeKind.Voided)
    } else {
        Text(
            expense.code,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Viền ngoài của cả nhóm (chỉ giao diện sáng) và đường kẻ giữa các hàng (lùi [inset] dp).
 * Vẽ bằng cách tô một hình bo lớn hơn hàng rồi cắt theo hàng, nên mép trên/dưới/cạnh khớp bo góc của nhóm.
 */
private fun Modifier.groupOutline(position: GroupPosition, border: Color?, inset: Float, divider: Color): Modifier =
    this.drawBehind {
        val r = PosRadius.card.toPx()
        val w = size.width
        val h = size.height
        if (border != null) {
            val stroke = Stroke(1.dp.toPx())
            val (top, height) = when (position) {
                GroupPosition.Only -> 0f to h
                GroupPosition.First -> 0f to h + 2 * r
                GroupPosition.Last -> -2 * r to h + 2 * r
                GroupPosition.Middle -> -2 * r to h + 4 * r
            }
            clipRect(0f, 0f, w, h) {
                drawRoundRect(border, Offset(0f, top), Size(w, height), CornerRadius(r), stroke)
            }
        }
        if (position == GroupPosition.First || position == GroupPosition.Middle) {
            drawLine(divider, Offset(inset.dp.toPx(), h - 0.5.dp.toPx()), Offset(w - 12.dp.toPx(), h - 0.5.dp.toPx()), 1.dp.toPx())
        }
    }
