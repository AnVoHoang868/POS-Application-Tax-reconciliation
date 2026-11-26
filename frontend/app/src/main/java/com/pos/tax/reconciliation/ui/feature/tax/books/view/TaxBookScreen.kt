package com.pos.tax.reconciliation.ui.feature.tax.books.view

import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.share.ReceiptFile
import com.pos.tax.reconciliation.core.share.shareChooser
import com.pos.tax.reconciliation.domain.model.tax.Book
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.books.list.BookCatalog
import com.pos.tax.reconciliation.ui.feature.tax.books.view.components.BookPeriodBar
import com.pos.tax.reconciliation.ui.feature.tax.books.view.components.bookTable
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxSkeletonBlock
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11-B2: view a book. Collects state, handles effects (toast, share sheet), navigates. */
@Composable
fun TaxBookScreen(
    onNavigateBack: () -> Unit,
    viewModel: TaxBookViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxBookUiEvent.OnConnectivityChanged(online)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(TaxBookUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxBookUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxBookUiEffect.ShareFile -> context.startActivity(
                    shareChooser(ReceiptFile(Uri.parse(effect.file.uriString), effect.file.mime), context.getString(R.string.m11_book_share_title))
                )
            }
        }
    }

    TaxBookContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun TaxBookContent(
    uiState: TaxBookUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxBookUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    val entry = BookCatalog.find(uiState.code)
    val title = uiState.book?.title?.takeIf { it.isNotBlank() } ?: entry?.let { stringResource(it.nameRes) } ?: stringResource(R.string.m11_book_list_title)
    val subtitle = uiState.book?.formRef?.takeIf { it.isNotBlank() } ?: entry?.formRef
    val showExport = !uiState.noPermission && !uiState.forbidden

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { AppHero { AppHeroTopBar(title = title, subtitle = subtitle, onBack = onNavigateBack) } },
        bottomBar = { if (showExport) ExportBar(uiState, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.noPermission -> TaxNoPermission()
                uiState.forbidden -> ForbiddenState(onNavigateBack)
                else -> {
                    // No read-only banner: an expired plan can still read and export books (BR-SUB-03).
                    TaxBanners(isReadOnly = false, isOnline = uiState.isOnline)
                    BookPeriodBar(uiState, onEvent)
                    if (uiState.isLoading && uiState.book != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PosSpacing.l).testTag("book_refreshing"))
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) { Body(uiState, onEvent) }
                }
            }
        }
    }
}

@Composable
private fun Body(uiState: TaxBookUiState, onEvent: (TaxBookUiEvent) -> Unit) {
    val book = uiState.book
    when {
        book != null -> BookBody(book, uiState, onEvent)
        uiState.loadError != null -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(R.string.m11_book_load_error_title),
            onRetry = { onEvent(TaxBookUiEvent.OnRetry) }
        )
        else -> BookSkeleton()
    }
}

@Composable
private fun BookBody(book: Book, uiState: TaxBookUiState, onEvent: (TaxBookUiEvent) -> Unit) {
    // ONE horizontal scroll state for the header and every row of the table.
    val scroll: ScrollState = rememberScrollState()
    // While another period loads the old table stays visible but dimmed.
    val dim = if (uiState.isLoading) DIMMED_ALPHA else 1f
    LazyColumn(
        contentPadding = PaddingValues(bottom = PosSpacing.l),
        modifier = Modifier.fillMaxSize().alpha(dim).testTag("book_body")
    ) {
        item(key = "alerts") {
            Column(Modifier.padding(horizontal = PosSpacing.l, vertical = PosSpacing.s), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
                StoreCard(book, uiState.storeOpen, onEvent)
                if (book.assumedLayout) {
                    TaxAlertCard(ChipTone.Info, Icons.Default.Info, stringResource(R.string.m11_book_assumed_note), modifier = Modifier.testTag("book_assumed"))
                }
                if (book.truncated) {
                    TaxAlertCard(ChipTone.Warning, Icons.Default.WarningAmber, stringResource(R.string.m11_book_truncated, BOOK_ROW_LIMIT), modifier = Modifier.testTag("book_truncated"))
                }
                // Notes are always visible: they carry the "reference only" wording of the tax lines.
                if (book.notes.isNotEmpty()) {
                    TaxAlertCard(
                        ChipTone.Info, Icons.Default.Info, book.notes.joinToString("\n"),
                        title = stringResource(R.string.m11_book_notes, book.notes.size),
                        modifier = Modifier.testTag("book_notes")
                    )
                }
            }
        }
        if (book.isEmpty) {
            item(key = "empty") {
                ArtEmptyState(
                    art = { EmptyArt(Icons.Default.TableChart, CashflowKind.Neutral, badges = false) },
                    title = stringResource(R.string.m11_book_empty_title),
                    message = stringResource(R.string.m11_book_empty_msg),
                    modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin * 4).testTag("book_empty")
                )
            }
        } else {
            bookTable(book, scroll)
        }
    }
}

/** Store card, collapsed by default: name, tax code and address only. The tax code is never logged. */
@Composable
private fun StoreCard(book: Book, open: Boolean, onEvent: (TaxBookUiEvent) -> Unit) {
    val store = book.store
    AppSurfaceCard(modifier = Modifier.fillMaxWidth().testTag("book_store")) {
        Column(Modifier.padding(horizontal = PosSpacing.l)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.touch)
                    .clickable(role = Role.Button) { onEvent(TaxBookUiEvent.OnToggleStore) }
            ) {
                Text(stringResource(R.string.m11_book_store_card), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (open) {
                Column(Modifier.padding(bottom = PosSpacing.m), verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)) {
                    Text(store.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    store.taxCode?.let { Text(stringResource(R.string.m11_book_store_tax_code, it), style = MaterialTheme.typography.bodyMedium) }
                    store.address?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
    }
}

/** Header row plus six 48dp rows, like the table. */
@Composable
private fun BookSkeleton() {
    val loading = stringResource(R.string.m11_loading)
    SkeletonScope {
        Column(
            Modifier.fillMaxWidth().padding(PosSpacing.l).testTag("book_loading").semantics { contentDescription = loading },
            verticalArrangement = Arrangement.spacedBy(PosSpacing.xs)
        ) {
            repeat(SKELETON_ROWS + 1) { TaxSkeletonBlock(PosSize.touch, Modifier.fillMaxWidth()) }
        }
    }
}

/** 403 PERMISSION_DENIED: the user may not read this book. */
@Composable
private fun ForbiddenState(onBackToList: () -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Block, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m11_book_err_permission),
        message = stringResource(R.string.m11_book_forbidden_msg),
        modifier = Modifier.fillMaxSize().testTag("book_forbidden"),
        primary = {
            AppPrimaryButton(text = stringResource(R.string.m11_book_back_list), onClick = onBackToList, modifier = Modifier.fillMaxWidth().testTag("book_back_list"))
        }
    )
}

/** Bottom action bar: "Xuất Excel" (loading while exporting) with a small reason line when it is dimmed or the file is empty. */
@Composable
private fun ExportBar(uiState: TaxBookUiState, onEvent: (TaxBookUiEvent) -> Unit) {
    val hint = when {
        !uiState.isOnline -> R.string.m11_book_export_needs_network
        uiState.isEmptyBook -> R.string.m11_book_export_empty_hint
        else -> null
    }
    AppBottomActionBar {
        if (hint != null) {
            Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("book_export_hint"))
        }
        AppPrimaryButton(
            text = stringResource(if (uiState.isExporting) R.string.m11_book_btn_export_busy else R.string.m11_book_btn_export),
            onClick = { onEvent(TaxBookUiEvent.OnExport) },
            enabled = uiState.exportEnabled || uiState.isExporting,
            loading = uiState.isExporting,
            legibleDisabled = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin).testTag("book_export")
        )
    }
}

private const val DIMMED_ALPHA = 0.5f
private const val SKELETON_ROWS = 6
