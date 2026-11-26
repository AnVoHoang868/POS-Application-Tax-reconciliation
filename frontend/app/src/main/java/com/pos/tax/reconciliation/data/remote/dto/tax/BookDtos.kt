package com.pos.tax.reconciliation.data.remote.dto.tax

import com.pos.tax.reconciliation.core.util.VnDate
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.domain.model.tax.BookCell
import com.pos.tax.reconciliation.domain.model.tax.BookColumn
import com.pos.tax.reconciliation.domain.model.tax.BookColumnKind
import com.pos.tax.reconciliation.domain.model.tax.BookRow
import com.pos.tax.reconciliation.domain.model.tax.BookRowType
import com.pos.tax.reconciliation.domain.model.tax.BookStore
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

/**
 * Book (`GET /tax/books/{code}`). Rows are `Map<String, String?>` on purpose: Moshi's String adapter returns the literal
 * text of a JSON number, so a 10^13 amount never passes through `Double`. Cells are typed later from `columns[].kind`.
 * The response content (sales, store tax code) must never be logged.
 */
@JsonClass(generateAdapter = true)
data class BookDto(
    @Json(name = "code") val code: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "form_ref") val formRef: String = "",
    @Json(name = "column_source") val columnSource: String = "",
    @Json(name = "period_from") val periodFrom: String? = null,
    @Json(name = "period_to") val periodTo: String? = null,
    @Json(name = "store") val store: BookStoreDto = BookStoreDto(),
    @Json(name = "columns") val columns: List<BookColumnDto> = emptyList(),
    @Json(name = "rows") val rows: List<Map<String, String?>> = emptyList(),
    @Json(name = "notes") val notes: List<String> = emptyList(),
    @Json(name = "truncated") val truncated: Boolean = false
) {
    fun toDomain(): Book {
        val cols = columns.map { it.toDomain() }
        val kinds = cols.associate { it.key to it.kind }
        return Book(
            code = code, title = title, formRef = formRef,
            assumedLayout = columnSource == COLUMN_ASSUMED || cols.any { it.assumed },
            periodFrom = VnDate.parse(periodFrom), periodTo = VnDate.parse(periodTo),
            store = store.toDomain(), columns = cols,
            rows = rows.map { it.toRow(kinds) }, notes = notes.filter { it.isNotBlank() }, truncated = truncated
        )
    }

    private companion object {
        const val COLUMN_ASSUMED = "assumed"
    }
}

@JsonClass(generateAdapter = true)
data class BookColumnDto(
    @Json(name = "key") val key: String = "",
    @Json(name = "label") val label: String = "",
    @Json(name = "ref") val ref: String = "",
    @Json(name = "kind") val kind: String = "",
    @Json(name = "source") val source: String = ""
) {
    fun toDomain() = BookColumn(key, label, ref, BookColumnKind.fromCode(kind), assumed = source == "assumed")
}

@JsonClass(generateAdapter = true)
data class BookStoreDto(
    @Json(name = "name") val name: String = "",
    @Json(name = "tax_code") val taxCode: String? = null,
    @Json(name = "address") val address: String? = null,
    @Json(name = "location_code") val locationCode: String? = null
) {
    fun toDomain() = BookStore(
        name, taxCode?.takeIf { it.isNotBlank() }, address?.takeIf { it.isNotBlank() }, locationCode?.takeIf { it.isNotBlank() }
    )
}

private const val ROW_TYPE_KEY = "row_type"

/** Types every cell by its column kind. A money cell that is not a whole number falls back to text instead of failing. */
internal fun Map<String, String?>.toRow(kinds: Map<String, BookColumnKind>): BookRow {
    val cells = HashMap<String, BookCell>()
    for ((key, raw) in this) {
        if (key == ROW_TYPE_KEY) continue
        cells[key] = when {
            raw == null -> BookCell.Empty
            kinds[key] == BookColumnKind.MONEY -> raw.trim().toLongOrNull()?.let { BookCell.Money(it) } ?: BookCell.Text(raw)
            kinds[key] == BookColumnKind.QTY -> BookCell.Qty(raw)
            else -> BookCell.Text(raw)
        }
    }
    return BookRow(BookRowType.fromCode(this[ROW_TYPE_KEY]), cells)
}
