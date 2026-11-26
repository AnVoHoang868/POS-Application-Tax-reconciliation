package com.pos.tax.reconciliation.ui.feature.tax.overview

import com.pos.tax.reconciliation.ui.theme.PosSpacing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.TaxSummary
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxOverviewSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxScopeAlert
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxWarningGroup
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.missingCountOf
import androidx.compose.material.icons.filled.Receipt
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxYearChips
import com.pos.tax.reconciliation.ui.feature.tax.overview.components.TaxBlockedBanner
import com.pos.tax.reconciliation.ui.feature.tax.overview.components.TaxCurrentQuarterCard
import com.pos.tax.reconciliation.ui.feature.tax.overview.components.TaxEinvoiceCard
import com.pos.tax.reconciliation.ui.feature.tax.overview.components.TaxQuartersCard
import com.pos.tax.reconciliation.ui.feature.tax.overview.components.TaxRevenueHeroCard
import com.pos.tax.reconciliation.ui.feature.tax.overview.components.TaxShortcutRow

/** M11-S1: tổng quan thuế. Thu state, bắt effect, điều hướng; giao diện nằm ở [TaxOverviewContent]. */
@Composable
fun TaxOverviewScreen(
    onNavigateBack: () -> Unit,
    onOpenProfile: (Int) -> Unit,
    onOpenDeclarations: (Int) -> Unit,
    onOpenEinvoices: (String?) -> Unit = {},
    onOpenEinvoiceMissing: (Int) -> Unit = {},
    onOpenBooks: () -> Unit = {},
    profileSavedYear: Int? = null,
    onProfileSavedConsumed: () -> Unit = {},
    viewModel: TaxOverviewViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxOverviewUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(profileSavedYear) {
        if (profileSavedYear != null) {
            viewModel.onEvent(TaxOverviewUiEvent.OnProfileSaved(profileSavedYear))
            onProfileSavedConsumed()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(TaxOverviewUiEvent.OnScreenResumed) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxOverviewUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val text = effect.intArg?.let { context.getString(effect.messageRes, it) } ?: context.getString(effect.messageRes)
                    snackbarHostState.showSnackbar(text)
                }
                is TaxOverviewUiEffect.NavigateToProfile -> onOpenProfile(effect.year)
                is TaxOverviewUiEffect.NavigateToDeclarations -> onOpenDeclarations(effect.year)
                is TaxOverviewUiEffect.NavigateToEinvoices -> onOpenEinvoices(effect.status)
                is TaxOverviewUiEffect.NavigateToEinvoiceMissing -> onOpenEinvoiceMissing(effect.year)
                TaxOverviewUiEffect.NavigateToBooks -> onOpenBooks()
            }
        }
    }

    TaxOverviewContent(uiState, snackbarHostState, viewModel::onEvent, onNavigateBack)
}

@Composable
fun TaxOverviewContent(
    uiState: TaxOverviewUiState,
    snackbarHostState: SnackbarHostState,
    onEvent: (TaxOverviewUiEvent) -> Unit,
    onNavigateBack: () -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_ov_title),
                    subtitle = if (uiState.noPermission) null else stringResource(R.string.m11_ov_subtitle, uiState.year),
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
            TaxBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            // Chỉ có một năm thì bỏ hàng chip (năm đã nằm ở phụ đề hero).
            if (uiState.years.size > 1) {
                TaxYearChips(
                    years = uiState.years,
                    selected = uiState.year,
                    onSelect = { onEvent(TaxOverviewUiEvent.OnYearSelected(it)) },
                    modifier = Modifier.padding(top = PosSpacing.s)
                )
            }
            if (uiState.isRefreshing) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = PosSpacing.l).testTag("tax_overview_refreshing"))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val summary = uiState.summary
                when {
                    summary != null && uiState.isEmpty -> OverviewEmpty(uiState, onEvent)
                    summary != null -> OverviewBody(summary, uiState, onEvent)
                    uiState.loadError != null -> TaxLoadErrorState(
                        error = uiState.loadError,
                        title = stringResource(R.string.m11_ov_error_title),
                        onRetry = { onEvent(TaxOverviewUiEvent.OnRetry) }
                    )
                    // Chưa có dữ liệu và chưa có lỗi: đang tải (hoặc chờ quyền nạp xong).
                    else -> TaxOverviewSkeleton(Modifier.testTag("tax_overview_loading"))
                }
            }
        }
    }
}

@Composable
private fun OverviewBody(summary: TaxSummary, uiState: TaxOverviewUiState, onEvent: (TaxOverviewUiEvent) -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(PosSpacing.m),
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(PosSpacing.l).testTag("tax_overview_body")
    ) {
        TaxScopeAlert(summary.scope, short = true, onOpenProfile = { onEvent(TaxOverviewUiEvent.OnOpenProfile) })
        if (summary.blocked) TaxBlockedBanner(summary)
        TaxRevenueHeroCard(summary)
        TaxCurrentQuarterCard(summary)
        TaxWarningGroup(
            warnings = summary.warnings,
            onWarningClick = { w -> einvoiceWarningEvent(w.code)?.let(onEvent) },
            openableCodes = EINVOICE_WARNING_CODES
        )
        TaxQuartersCard(summary.quarters, summary.currentQuarter.quarter)
        TaxEinvoiceCard(summary, onClick = { onEvent(TaxOverviewUiEvent.OnOpenEinvoices()) })
        TaxShortcutRow(
            title = stringResource(R.string.m11_ov_link_profile, uiState.year),
            icon = Icons.Default.FolderOpen,
            onClick = { onEvent(TaxOverviewUiEvent.OnOpenProfile) }
        )
        TaxShortcutRow(
            title = stringResource(R.string.m11_ov_link_declarations, uiState.year),
            icon = Icons.Default.Description,
            onClick = { onEvent(TaxOverviewUiEvent.OnOpenDeclarations) }
        )
        TaxShortcutRow(
            title = stringResource(R.string.m11_ov_link_einv),
            icon = Icons.Default.Receipt,
            supporting = missingCountOf(summary.warnings)?.let { stringResource(R.string.m11_ov_link_einv_pending, it.toString()) },
            onClick = { onEvent(TaxOverviewUiEvent.OnOpenEinvoices()) }
        )
        TaxShortcutRow(
            title = stringResource(R.string.m11_ov_link_books),
            icon = Icons.AutoMirrored.Filled.MenuBook,
            supporting = stringResource(R.string.m11_ov_link_books_desc),
            onClick = { onEvent(TaxOverviewUiEvent.OnOpenBooks) },
            modifier = Modifier.testTag("tax_overview_books")
        )
    }
}

/** Chưa có hồ sơ và chưa có doanh thu: nút "Lập hồ sơ thuế" chỉ cho người có tax.manage (mờ khi gói hết hạn hoặc mất mạng). */
@Composable
private fun OverviewEmpty(uiState: TaxOverviewUiState, onEvent: (TaxOverviewUiEvent) -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.Assignment, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m11_ov_empty_title, uiState.year),
        message = stringResource(if (uiState.canManage) R.string.m11_ov_empty_message else R.string.m11_ov_empty_view_only),
        modifier = Modifier.fillMaxSize().testTag("tax_overview_empty"),
        primary = if (uiState.canManage) {
            {
                AppPrimaryButton(
                    text = stringResource(R.string.m11_ov_empty_cta),
                    onClick = { onEvent(TaxOverviewUiEvent.OnOpenProfile) },
                    enabled = uiState.writeEnabled
                )
            }
        } else null,
        secondary = { EmptySteps() }
    )
}

/** Ba bước gợi ý (chỉ là chữ có biểu tượng, không phải nút). */
@Composable
private fun EmptySteps() {
    Column(verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
        listOf(
            Icons.Default.FolderOpen to R.string.m11_ov_empty_step_profile,
            Icons.Default.PointOfSale to R.string.m11_ov_empty_step_sell,
            Icons.Default.Description to R.string.m11_ov_empty_step_declare
        ).forEachIndexed { index, (icon, text) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${index + 1}. " + stringResource(text), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Cảnh báo của S1 chạm được: thiếu hóa đơn dẫn tới E3, nghĩa vụ đăng ký dẫn tới E1. Mã khác không chạm. */
internal fun einvoiceWarningEvent(code: String): TaxOverviewUiEvent? = when (code) {
    com.pos.tax.reconciliation.ui.feature.tax.einvoice.WARNING_EINVOICE_MISSING -> TaxOverviewUiEvent.OnOpenEinvoiceMissing
    com.pos.tax.reconciliation.ui.feature.tax.einvoice.WARNING_EINVOICE_REGISTRATION_REQUIRED,
    com.pos.tax.reconciliation.ui.feature.tax.einvoice.WARNING_EINVOICE_REGISTRATION_OVERDUE -> TaxOverviewUiEvent.OnOpenEinvoices()
    else -> null
}

private val EINVOICE_WARNING_CODES = setOf(
    com.pos.tax.reconciliation.ui.feature.tax.einvoice.WARNING_EINVOICE_MISSING,
    com.pos.tax.reconciliation.ui.feature.tax.einvoice.WARNING_EINVOICE_REGISTRATION_REQUIRED,
    com.pos.tax.reconciliation.ui.feature.tax.einvoice.WARNING_EINVOICE_REGISTRATION_OVERDUE
)
