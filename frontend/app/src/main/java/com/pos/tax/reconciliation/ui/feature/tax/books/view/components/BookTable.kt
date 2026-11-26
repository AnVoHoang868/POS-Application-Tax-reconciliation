package com.pos.tax.reconciliation.ui.feature.tax.books.view.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.formatBalance
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.BookCell
import com.pos.tax.reconciliation.domain.model.tax.BookColumn
import com.pos.tax.reconciliation.domain.model.tax.BookColumnKind
import com.pos.tax.reconciliation.domain.model.tax.BookRow
import com.pos.tax.reconciliation.domain.model.tax.BookRowType
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.common.statusTone
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Width of a column by its kind. The first column is pinned and always [PosSize.bookColFirst]. */
fun bookColumnWidth(column: BookColumn): Dp = when (column.kind) {
    BookColumnKind.TEXT -> PosSize.bookColText
    BookColumnKind.MONEY -> PosSize.bookColMoney
    BookColumnKind.QTY -> PosSize.bookColQty
}

/**
 * Adds the table to a lazy list: a sticky header row, then one item per row. The pinned first column stays put and every
 * other column scrolls sideways with ONE shared [scroll] state (header and body move together). Totals come from the
 * server as TOTAL/SUBTOTAL rows; nothing is added up on the device.
 */
@OptIn(ExperimentalFoundationApi::class)
fun LazyListScope.bookTable(book: Book, scroll: ScrollState) {
    if (book.columns.isEmpty()) return
    stickyHeader(key = "book_header") { BookHeaderRow(book.columns, scroll) }
    items(count = book.rows.size, key = { "book_row_$it" }) { index ->
        BookRowView(book.columns, book.rows[index], index, scroll)
    }
}

@Composable
private fun BookHeaderRow(columns: List<BookColumn>, scroll: ScrollState) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest).testTag("book_table_header")) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            HeaderCell(columns.first(), PosSize.bookColFirst, Modifier.fillMaxHeight())
            Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
                columns.drop(1).forEach { HeaderCell(it, bookColumnWidth(it), Modifier.fillMaxHeight()) }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun HeaderCell(column: BookColumn, width: Dp, modifier: Modifier) {
    val end = column.kind != BookColumnKind.TEXT
    val mark = if (column.assumed) stringResource(R.string.m11_book_col_assumed_mark) else ""
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (end) Alignment.End else Alignment.Start,
        modifier = modifier.width(width).heightIn(min = PosSize.touch).padding(horizontal = PosSpacing.s, vertical = PosSpacing.xs)
    ) {
        if (column.ref.isNotBlank()) {
            Text(column.ref, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(
            column.label + mark,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            textAlign = if (end) TextAlign.End else TextAlign.Start,
            maxLines = 3, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BookRowView(columns: List<BookColumn>, row: BookRow, index: Int, scroll: ScrollState) {
    val scheme = MaterialTheme.colorScheme
    val emptyText = stringResource(R.string.m11_book_cell_empty)
    when (row.type) {
        BookRowType.SECTION -> SectionRow(columns, row)
        else -> {
            val total = row.type == BookRowType.TOTAL
            val subtotal = row.type == BookRowType.SUBTOTAL
            val background = when {
                total -> statusTone(ChipTone.Info).container
                subtotal -> scheme.surfaceContainer
                index % 2 == 0 -> scheme.surface
                else -> scheme.surfaceContainerLow
            }
            val textColor = if (total) statusTone(ChipTone.Info).onContainer else scheme.onSurface
            val description = rowDescription(columns, row, emptyText)
            Column(
                Modifier.fillMaxWidth().background(background)
                    .testTag(if (total) "book_row_total" else if (subtotal) "book_row_subtotal" else "book_row_data")
                    .clearAndSetSemantics { contentDescription = description }
            ) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    DataCell(row.cell(columns.first().key), PosSize.bookColFirst, row.type, textColor, emptyText, Modifier.fillMaxHeight())
                    Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
                        columns.drop(1).forEach {
                            DataCell(row.cell(it.key), bookColumnWidth(it), row.type, textColor, emptyText, Modifier.fillMaxHeight())
                        }
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant)
            }
        }
    }
}

/** SECTION: one band across the whole table (not split in columns); the label is the first column's text. */
@Composable
private fun SectionRow(columns: List<BookColumn>, row: BookRow) {
    val label = (row.cell(columns.first().key) as? BookCell.Text)?.value
        ?: row.cells.values.filterIsInstance<BookCell.Text>().firstOrNull()?.value.orEmpty()
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = PosSpacing.s, vertical = PosSpacing.xs)
            .testTag("book_row_section").semantics { heading() }
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** One cell. Money is right-aligned with a real minus sign, quantity is the server string, null shows the dash. */
@Composable
private fun DataCell(cell: BookCell, width: Dp, type: BookRowType, color: Color, emptyText: String, modifier: Modifier) {
    val bold = type == BookRowType.SUBTOTAL || type == BookRowType.TOTAL
    val textStyle = when (type) {
        BookRowType.TOTAL -> MaterialTheme.typography.titleSmall
        else -> MaterialTheme.typography.bodyMedium
    }
    val weight = if (bold) FontWeight.Bold else null
    Box(
        contentAlignment = if (cell is BookCell.Money || cell is BookCell.Qty) Alignment.CenterEnd else Alignment.CenterStart,
        modifier = modifier.width(width).heightIn(min = PosSize.touch).padding(horizontal = PosSpacing.s, vertical = PosSpacing.xs)
    ) {
        when (cell) {
            BookCell.Empty -> Text(emptyText, style = textStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            is BookCell.Text -> Text(cell.value, style = textStyle, fontWeight = weight, color = color, maxLines = 3, overflow = TextOverflow.Ellipsis)
            is BookCell.Qty -> Text(cell.value, style = textStyle, fontWeight = weight, color = color, textAlign = TextAlign.End)
            is BookCell.Money -> MoneyText(
                formatBalance(cell.value),
                // TOTAL uses the larger style; autoSize shrinks it so a 10^13 amount still fits the column.
                if (type == BookRowType.TOTAL) MoneyTextStyles.medium() else MoneyTextStyles.row(),
                color, autoSize = true, textAlign = TextAlign.End, fillWidth = true
            )
        }
    }
}

/** "label: value, ..." for screen readers; one description per row. */
internal fun rowDescription(columns: List<BookColumn>, row: BookRow, emptyText: String): String =
    columns.joinToString(", ") { col ->
        val value = when (val c = row.cell(col.key)) {
            BookCell.Empty -> emptyText
            is BookCell.Text -> c.value
            is BookCell.Money -> formatBalance(c.value)
            is BookCell.Qty -> c.value
        }
        "${col.label}: $value"
    }
