package com.pos.tax.reconciliation.ui.feature.tax.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppToastHost
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.rememberIsOnline
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxBanners
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxLoadErrorState
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxNoPermission
import com.pos.tax.reconciliation.ui.feature.tax.components.TaxProfileSkeleton
import com.pos.tax.reconciliation.ui.feature.tax.profile.components.ProfileFocus
import com.pos.tax.reconciliation.ui.feature.tax.profile.components.ProfileForm
import com.pos.tax.reconciliation.ui.theme.CashflowKind

/** M11-S2: hồ sơ thuế của một năm. */
@Composable
fun TaxProfileScreen(
    onNavigateBack: () -> Unit,
    onSaved: (Int) -> Unit,
    viewModel: TaxProfileViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val online by rememberIsOnline()
    val snackbarHostState = remember { SnackbarHostState() }
    val focus = remember { ProfileFocus() }
    val context = LocalContext.current

    LaunchedEffect(online) { viewModel.onEvent(TaxProfileUiEvent.OnConnectivityChanged(online)) }
    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is TaxProfileUiEffect.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(context.getString(effect.messageRes))
                }
                is TaxProfileUiEffect.Saved -> onSaved(effect.year)
                TaxProfileUiEffect.Close -> onNavigateBack()
                is TaxProfileUiEffect.FocusField -> when (effect.field) {
                    ProfileField.PRIOR_REVENUE -> runCatching { focus.prior.requestFocus() }
                    ProfileField.LOCATION -> runCatching { focus.location.requestFocus() }
                    // Ô ngày chỉ có bộ chọn, không nhận con trỏ bàn phím.
                    ProfileField.START_DATE -> Unit
                }
            }
        }
    }
    // Back hệ thống đi qua ViewModel để hỏi "Bỏ thay đổi?" khi đang sửa dở.
    BackHandler { viewModel.onEvent(TaxProfileUiEvent.OnBackClick) }

    TaxProfileContent(uiState, snackbarHostState, focus, viewModel::onEvent)
}

@Composable
fun TaxProfileContent(
    uiState: TaxProfileUiState,
    snackbarHostState: SnackbarHostState,
    focus: ProfileFocus,
    onEvent: (TaxProfileUiEvent) -> Unit
) {
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        snackbarHost = { AppToastHost(it) },
        drawBehindStatusBar = true,
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(R.string.m11_prof_title),
                    subtitle = if (uiState.noPermission) null else stringResource(R.string.m11_ov_subtitle, uiState.year),
                    onBack = { onEvent(TaxProfileUiEvent.OnBackClick) }
                )
            }
        },
        bottomBar = { ProfileSaveBar(uiState, onEvent) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (uiState.noPermission) {
                TaxNoPermission()
                return@Column
            }
            TaxBanners(isReadOnly = uiState.isReadOnly, isOnline = uiState.isOnline)
            Box(Modifier.weight(1f).fillMaxWidth()) { ProfileBody(uiState, focus, onEvent) }
        }
    }
    ProfileDialogs(uiState, onEvent)
}

/** Thanh nút đáy chỉ cho người có tax.manage; mờ khi chưa có thay đổi, có lỗi nhập, hết hạn hoặc mất mạng. */
@Composable
private fun ProfileSaveBar(uiState: TaxProfileUiState, onEvent: (TaxProfileUiEvent) -> Unit) {
    if (!uiState.canManage || uiState.draft == null || uiState.noPermission) return
    AppBottomActionBar {
        uiState.saveBlock?.let { SaveBlockChip(it) }
        AppPrimaryButton(
            text = stringResource(R.string.m11_prof_save),
            onClick = { onEvent(TaxProfileUiEvent.OnSaveClick) },
            enabled = uiState.canSave,
            loading = uiState.isSaving,
            legibleDisabled = true,
            modifier = Modifier.fillMaxWidth().testTag("tax_profile_save")
        )
    }
}

/** Chip lý do nút Lưu đang mờ (một lý do duy nhất): Neutral khi chưa có thay đổi hoặc mất mạng, Warning với các lý do còn lại. */
@Composable
private fun SaveBlockChip(block: SaveBlock) {
    val res = when (block) {
        SaveBlock.ReadOnly -> R.string.m11_prof_save_why_read_only
        SaveBlock.Offline -> R.string.m11_prof_save_why_offline
        SaveBlock.FieldError -> R.string.m11_prof_save_why_error
        SaveBlock.UnknownValue -> R.string.m11_prof_save_why_unknown
        SaveBlock.NoChange -> R.string.m11_prof_save_why_no_change
    }
    val tone = if (block == SaveBlock.NoChange || block == SaveBlock.Offline) ChipTone.Neutral else ChipTone.Warning
    AppStatusChip(stringResource(res), tone, icon = Icons.Default.Info, accessible = true)
}

/** Bốn trạng thái của phần thân: dữ liệu, rỗng (người chỉ xem), lỗi chặn, đang tải. */
@Composable
private fun ProfileBody(uiState: TaxProfileUiState, focus: ProfileFocus, onEvent: (TaxProfileUiEvent) -> Unit) {
    val profile = uiState.profile
    val draft = uiState.draft
    when {
        profile != null && draft != null && uiState.viewOnlyEmpty -> ArtEmptyState(
            art = { EmptyArt(Icons.Default.Assignment, CashflowKind.Neutral, badges = false) },
            title = stringResource(R.string.m11_prof_view_only_empty),
            modifier = Modifier.fillMaxSize().testTag("tax_profile_view_only_empty")
        )
        profile != null && draft != null -> ProfileForm(uiState, profile, draft, focus, onEvent)
        uiState.loadError != null -> TaxLoadErrorState(
            error = uiState.loadError,
            title = stringResource(R.string.m11_ov_error_title),
            onRetry = { onEvent(TaxProfileUiEvent.OnRetry) }
        )
        else -> TaxProfileSkeleton(Modifier.testTag("tax_profile_loading"))
    }
}

/** Hộp "Bỏ thay đổi?"; nút "Ở lại" là nút an toàn. */
@Composable
private fun ProfileDialogs(uiState: TaxProfileUiState, onEvent: (TaxProfileUiEvent) -> Unit) {
    if (uiState.showDiscardConfirm) {
        AppDialog(
            title = stringResource(R.string.m11_prof_discard_title),
            onDismiss = { onEvent(TaxProfileUiEvent.OnDiscardStay) },
            confirmLabel = stringResource(R.string.m11_prof_discard_confirm),
            onConfirm = { onEvent(TaxProfileUiEvent.OnDiscardConfirm) },
            dismissLabel = stringResource(R.string.m11_prof_discard_stay),
            destructive = true
        ) {
            DialogMessage(stringResource(R.string.m11_prof_discard_message))
        }
    }
}
