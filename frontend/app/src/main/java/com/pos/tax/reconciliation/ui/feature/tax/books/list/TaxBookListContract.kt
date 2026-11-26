package com.pos.tax.reconciliation.ui.feature.tax.books.list

import com.pos.tax.reconciliation.ui.feature.tax.TaxAccess

/** M11-B1: the static list of books. No network call; opening a book needs the network. */
data class TaxBookListUiState(
    val year: Int = 0,
    val access: TaxAccess = TaxAccess(),
    val isOnline: Boolean = true,
    val entries: List<BookCatalogEntry> = BookCatalog.entries
) {
    val noPermission: Boolean get() = access.permissionsLoaded && !access.canView
}

sealed interface TaxBookListUiEvent {
    data class OnConnectivityChanged(val online: Boolean) : TaxBookListUiEvent
    data class OnOpenBook(val code: String) : TaxBookListUiEvent
}

sealed interface TaxBookListUiEffect {
    data class NavigateToBook(val code: String) : TaxBookListUiEffect
}
