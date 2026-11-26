package com.pos.tax.reconciliation.ui.feature.tax.books.list

import androidx.annotation.StringRes
import com.pos.tax.reconciliation.R

/** Route argument holding the server book code. */
const val ARG_BOOK_CODE = "code"

/** One book offered in the list. [code] is the server `BookCode`; [formRef] is the official form number. */
data class BookCatalogEntry(val code: String, @StringRes val nameRes: Int, val formRef: String)

/**
 * Static catalog. Owner decision: only S1A and S2A are shown (revenue books); the profit-method books (S2B..S2E, BK_*)
 * stay hidden, so there is no `profit_method_enabled` flag and no per-book permission here.
 */
object BookCatalog {
    const val S1A = "S1A"
    const val S2A = "S2A"

    val entries: List<BookCatalogEntry> = listOf(
        BookCatalogEntry(S1A, R.string.m11_book_name_s1a, "S1a-HKD"),
        BookCatalogEntry(S2A, R.string.m11_book_name_s2a, "S2a-HKD")
    )

    fun find(code: String?): BookCatalogEntry? = entries.firstOrNull { it.code == code }
}
