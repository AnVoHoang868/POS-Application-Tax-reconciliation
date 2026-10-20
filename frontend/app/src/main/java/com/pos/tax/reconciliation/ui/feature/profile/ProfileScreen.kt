package com.pos.tax.reconciliation.ui.feature.profile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppInfoRow
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.BrandPrimary

/** Hồ sơ cá nhân của người đang đăng nhập (chủ cửa hàng và nhân viên dùng chung). Mở từ ảnh đại diện ở đầu Dashboard. */
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onNavigateToChangePassword: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ProfileUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(effect.message)
                }
            }
        }
    }

    ProfileContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onNavigateToChangePassword = onNavigateToChangePassword,
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun ProfileContent(
    uiState: ProfileUiState,
    onEvent: (ProfileUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToChangePassword: () -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val profile = uiState.profile
    val editing = uiState.isEditing

    // Đang sửa: nút Back chỉ thoát chế độ sửa (không rời màn hình).
    BackHandler(enabled = editing && !uiState.isSaving) { onEvent(ProfileUiEvent.OnCancelEdit) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onEvent(ProfileUiEvent.OnPhotoPicked(uri))
    }

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        contentWindowInsets = if (editing) WindowInsets(0, 0, 0, 0) else WindowInsets.navigationBars,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(
                        title = stringResource(id = R.string.profile_title),
                        onBack = onNavigateBack,
                        bottomPadding = if (profile != null) 72.dp else 16.dp
                    )
                }
                if (profile != null) {
                    // Ảnh lớn đè lên mép dưới của đầu trang (một nửa trong, một nửa ngoài).
                    ProfileAvatar(
                        profile = profile,
                        uploading = uiState.isUploadingPhoto,
                        onChangePhoto = {
                            pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val pull = 56.dp.roundToPx()
                                layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                    placeable.placeRelative(0, -pull)
                                }
                            }
                    )
                }
            }
        },
        bottomBar = {
            if (editing) {
                AppBottomActionBar {
                    AppPrimaryButton(
                        text = stringResource(id = R.string.profile_save),
                        onClick = { onEvent(ProfileUiEvent.OnSave) },
                        enabled = uiState.name.isNotBlank() && uiState.email.isNotBlank(),
                        loading = uiState.isSaving
                    )
                }
            }
        }
    ) { padding ->
        when {
            uiState.isLoading && profile == null -> Box(Modifier.fillMaxSize().padding(padding)) { LoadingState() }

            profile == null -> Box(Modifier.fillMaxSize().padding(padding)) {
                ErrorState(
                    message = uiState.error.orEmpty(),
                    retryLabel = stringResource(id = R.string.m1_retry),
                    onRetry = { onEvent(ProfileUiEvent.OnRetry) }
                )
            }

            else -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
            ) {
                val displayName = profile.fullName.ifEmpty { profile.username }
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp, start = 8.dp, end = 8.dp)
                )
                RoleBadge(profile.role, Modifier.padding(top = 6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 16.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.profile_section_account).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            onEvent(if (editing) ProfileUiEvent.OnCancelEdit else ProfileUiEvent.OnEditClick)
                        },
                        enabled = !uiState.isSaving
                    ) {
                        Text(
                            text = stringResource(id = if (editing) R.string.profile_cancel else R.string.profile_edit),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 1.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (editing) {
                        EditForm(uiState = uiState, profile = profile, storeName = uiState.storeName, onEvent = onEvent)
                    } else {
                        InfoRows(profile = profile, storeName = uiState.storeName)
                    }
                }

                if (!editing) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        onClick = onNavigateToChangePassword,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp))
                            ) {
                                Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            }
                            Text(
                                text = stringResource(id = R.string.m1_cp_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f).padding(start = 14.dp)
                            )
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Box(Modifier.size(24.dp))
                }
            }
        }
    }
}

/** Chế độ xem: các dòng thông tin chỉ đọc. */
@Composable
private fun InfoRows(profile: UserProfile, storeName: String) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        val notSet = stringResource(id = R.string.profile_not_set)
        AppInfoRow(Icons.Default.Person, stringResource(id = R.string.profile_name), profile.fullName, placeholder = notSet)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AppInfoRow(Icons.Default.Phone, stringResource(id = R.string.profile_phone), profile.phoneNumber.orEmpty(), placeholder = notSet)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AppInfoRow(Icons.Default.AlternateEmail, stringResource(id = R.string.profile_email), profile.email.orEmpty(), placeholder = notSet)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AppInfoRow(Icons.Default.Badge, stringResource(id = R.string.profile_username), profile.username, placeholder = notSet)
        if (storeName.isNotBlank()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AppInfoRow(Icons.Default.Store, stringResource(id = R.string.profile_store), storeName)
        }
    }
}

/** Chế độ sửa: họ tên, số điện thoại, email là ô nhập; tên đăng nhập và cửa hàng vẫn chỉ đọc. */
@Composable
private fun EditForm(
    uiState: ProfileUiState,
    profile: UserProfile,
    storeName: String,
    onEvent: (ProfileUiEvent) -> Unit
) {
    val busy = uiState.isSaving
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.padding(16.dp)
    ) {
        AppTextField(
            value = uiState.name,
            onValueChange = { onEvent(ProfileUiEvent.OnNameChanged(it)) },
            label = stringResource(id = R.string.profile_name),
            leadingIcon = Icons.Default.Person,
            error = uiState.nameError,
            capitalization = KeyboardCapitalization.Words,
            maxLength = 255,
            enabled = !busy
        )
        AppTextField(
            value = uiState.phone,
            onValueChange = { onEvent(ProfileUiEvent.OnPhoneChanged(it)) },
            label = stringResource(id = R.string.profile_phone),
            leadingIcon = Icons.Default.Phone,
            error = uiState.phoneError,
            keyboardType = KeyboardType.Phone,
            maxLength = 20,
            enabled = !busy
        )
        AppTextField(
            value = uiState.email,
            onValueChange = { onEvent(ProfileUiEvent.OnEmailChanged(it)) },
            label = stringResource(id = R.string.profile_email),
            leadingIcon = Icons.Default.AlternateEmail,
            error = uiState.emailError,
            helper = stringResource(id = R.string.profile_email_note),
            keyboardType = KeyboardType.Email,
            imeAction = if (uiState.emailChanged) ImeAction.Next else ImeAction.Done,
            maxLength = 255,
            enabled = !busy
        )
        if (uiState.emailChanged) {
            AppTextField(
                value = uiState.currentPassword,
                onValueChange = { onEvent(ProfileUiEvent.OnPasswordChanged(it)) },
                label = stringResource(id = R.string.profile_current_password),
                leadingIcon = Icons.Default.Key,
                error = uiState.passwordError,
                isPassword = true,
                imeAction = ImeAction.Done,
                maxLength = 100,
                enabled = !busy
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        AppInfoRow(Icons.Default.Badge, stringResource(id = R.string.profile_username), profile.username)
        if (storeName.isNotBlank()) {
            AppInfoRow(Icons.Default.Store, stringResource(id = R.string.profile_store), storeName)
        }
    }
}

/** Ảnh lớn có vòng trắng + nút máy ảnh (đang tải lên thì hiện vòng quay). */
@Composable
private fun ProfileAvatar(
    profile: UserProfile,
    uploading: Boolean,
    onChangePhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayName = profile.fullName.ifEmpty { profile.username }
    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(112.dp)
                .shadow(8.dp, CircleShape)
                .background(AppWhite, CircleShape)
        ) {
            AppAvatar(name = displayName, size = 104.dp, imageUrl = profile.avatar)
            if (uploading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(104.dp).background(AppWhite.copy(alpha = 0.6f), CircleShape)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                }
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(38.dp)
                .background(AppWhite, CircleShape)
                .padding(3.dp)
                .background(BrandPrimary, CircleShape)
                .clickable(enabled = !uploading, role = Role.Button, onClick = onChangePhoto)
        ) {
            Icon(
                imageVector = Icons.Default.CameraAlt,
                contentDescription = stringResource(id = R.string.profile_change_photo),
                tint = AppWhite,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

/** Nhãn vai trò nền nhạt (trên nền sáng). */
@Composable
private fun RoleBadge(role: UserRole, modifier: Modifier = Modifier) {
    val color = when (role) {
        UserRole.ADMIN -> MaterialTheme.colorScheme.error
        UserRole.MANAGER -> MaterialTheme.colorScheme.primary
        UserRole.STAFF -> MaterialTheme.colorScheme.secondary
    }
    Box(
        modifier = modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(
            text = stringResource(id = roleLabelRes(role)),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}
