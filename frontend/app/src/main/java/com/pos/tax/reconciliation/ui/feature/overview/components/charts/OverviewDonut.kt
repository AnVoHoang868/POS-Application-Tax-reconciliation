package com.pos.tax.reconciliation.ui.feature.overview.components.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.overview.DonutArc
import com.pos.tax.reconciliation.ui.feature.overview.PaymentSplit
import com.pos.tax.reconciliation.ui.feature.overview.donutArcs
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.chartCash
import com.pos.tax.reconciliation.ui.theme.chartTransfer

/** Colors of the two sides, shared with the legend next to the donut. */
@Composable
fun cashColor(): Color = chartCash()

@Composable
fun transferColor(): Color = chartTransfer()

/** Ring split cash / transfer. The legend beside it names both sides with amounts, and [semantics] reads the same out. */
@Composable
fun OverviewDonut(split: PaymentSplit, modifier: Modifier = Modifier) {
    val arcs = donutArcs(split)
    val cash = cashColor()
    val transfer = transferColor()
    val percent = Math.round(split.cashFraction * PERCENT)
    val description = stringResource(R.string.ov_payment_desc, money(split.cash), percent, money(split.transfer), PERCENT - percent)
    Canvas(modifier.size(PosSize.overviewDonut).semantics { contentDescription = description; role = Role.Image }) {
        val ring = PosSize.overviewDonutRing.toPx()
        arcs.cash?.let { drawRing(it, cash, ring) }
        arcs.transfer?.let { drawRing(it, transfer, ring) }
    }
}

private const val PERCENT = 100

private fun DrawScope.drawRing(arc: DonutArc, color: Color, ring: Float) {
    val inset = ring / 2f
    drawArc(
        color, arc.start, arc.sweep, useCenter = false, topLeft = Offset(inset, inset),
        size = Size(size.width - ring, size.height - ring), style = Stroke(ring)
    )
}
