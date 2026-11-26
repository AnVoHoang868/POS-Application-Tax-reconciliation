package com.pos.tax.reconciliation.ui.feature.tax.books.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxAlertCard
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** M11-B1: list of books. Collects state, handles effects, navigates. */
@Composable
fun TaxBookListScreen(
    onNavigateBack: () -> Unit,
    onOpenBook: (String) -> Unit,
    viewModel: TaxBookListViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()

    LaunchedEffect(online) { viewModel.onEvent(TaxBookListUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxBookListUiEffect.NavigateToBook -> onOpenBook(effect.code)
            }
        }
    }

    TaxBookListContent(uiState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun TaxBookListContent(
    uiState: TaxBookListUiState,
    onEvent: (TaxBookListUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_book_list_title),
                    subtitle = if (uiState.noPermission) null else stringResource(R.string.m11_book_subtitle_year, uiState.year),
                    onBack = onNavigateBack
                )
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            // No read-only banner: expired plans can still read books (BR-SUB-03).
            TaxBanners(isReadOnly = false, isOnline = uiState.isOnline)
            Column(
                verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PosSpacing.l).testTag("book_list")
            ) {
                TaxAlertCard(ChipTone.Info, Icons.Default.Info, stringResource(R.string.m11_book_list_note), modifier = Modifier.testTag("book_list_note"))
                Text(
                    stringResource(R.string.m11_book_group_revenue),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                uiState.entries.forEach { entry -> BookRow(entry, uiState.isOnline, onEvent) }
            }
        }
    }
}

/** One book row (at least 64dp, the whole row is tappable). Dimmed and not tappable offline. */
@Composable
private fun BookRow(entry: BookCatalogEntry, online: Boolean, onEvent: (TaxBookListUiEvent) -> Unit) {
    AppSurfaceCard(
        modifier = Modifier.fillMaxWidth().alpha(if (online) 1f else DISABLED_ALPHA).testTag("book_row_${entry.code}"),
        onClick = if (online) ({ onEvent(TaxBookListUiEvent.OnOpenBook(entry.code)) }) else null
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().heightIn(min = PosSize.rowMin + PosSpacing.s).padding(horizontal = PosSpacing.l, vertical = PosSpacing.s)
        ) {
            AppIconTile(Icons.AutoMirrored.Filled.MenuBook, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = PosSize.iconTileM)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(entry.nameRes),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                Text(entry.formRef, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val DISABLED_ALPHA = 0.5f
