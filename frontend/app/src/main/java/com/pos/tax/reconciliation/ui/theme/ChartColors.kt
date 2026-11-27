package com.pos.tax.reconciliation.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/*
 * Colors of the Overview charts, chosen to stay far apart from each other (indigo, amber, green, gray, red) and to read
 * on both light and dark surfaces. Charts also carry labels, so color is never the only signal.
 */
private val ChartIndigoLight = ExpenseAccentLight
private val ChartIndigoDark = ExpenseAccentDark
private val ChartAmberLight = Color(0xFFC77700)
private val ChartAmberDark = Color(0xFFF2B84B)

@Composable
private fun darkSurface(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** Cash side of the money-in donut. */
@Composable
fun chartCash(): Color = if (darkSurface()) ChartIndigoDark else ChartIndigoLight

/** Transfer side of the money-in donut. */
@Composable
fun chartTransfer(): Color = if (darkSurface()) ChartAmberDark else ChartAmberLight

/** Revenue bar of the profit waterfall. */
@Composable
fun chartRevenue(): Color = chartCash()
