package com.pos.tax.reconciliation.ui.feature.staff.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.ui.common.AppBottomActionBar
import com.pos.tax.reconciliation.ui.common.AppHero
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.feature.staff.StaffDialog
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiEvent
import com.pos.tax.reconciliation.ui.feature.staff.StaffListUiState
import com.pos.tax.reconciliation.ui.feature.staff.roleLabelRes

/**
 * Màn thêm / sửa nhân viên toàn màn hình (thay cho hộp thoại cũ). Dùng lại đúng trạng thái và sự kiện của
 * `StaffListViewModel`: cùng các ô nhập, cùng kiểm tra dữ liệu, cùng thao tác gửi. Nút Lưu chỉ sáng khi đã điền
 * các ô bắt buộc (không thay thế kiểm tra chi tiết của ViewModel).
 */
@Composable
internal fun StaffFormScreen(
    form: StaffDialog.Form,
    uiState: StaffListUiState,
    onEvent: (StaffListUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val creating = form.editing == null
    val busy = uiState.isSubmitting
    val canSubmit = form.fullName.isNotBlank() && form.email.isNotBlank() &&
        (!creating || (form.username.isNotBlank() && form.password.isNotBlank()))

    AppScreenScaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppHero {
                AppHeroTopBar(
                    title = stringResource(
                        id = if (creating) R.string.m1_staff_form_title_create else R.string.m1_staff_form_title_edit
                    ),
                    onBack = { onEvent(StaffListUiEvent.OnDismissDialog) }
                )
            }
        },
        bottomBar = {
            AppBottomActionBar {
                AppPrimaryButton(
                    text = stringResource(
                        id = if (creating) R.string.m1_staff_btn_create else R.string.m1_staff_btn_save
                    ),
                    onClick = { onEvent(StaffListUiEvent.OnSubmitForm) },
                    enabled = canSubmit,
                    loading = busy
                )
            }
        }
    ) { padding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            AppSectionCard(
                title = stringResource(id = R.string.staff_form_section_info),
                icon = Icons.Default.Person
            ) {
                AppTextField(
                    value = form.fullName,
                    onValueChange = { onEvent(StaffListUiEvent.OnFullNameChanged(it)) },
                    label = stringResource(id = R.string.m1_staff_form_full_name),
                    leadingIcon = Icons.Default.Person,
                    error = form.errors.fullName,
                    capitalization = KeyboardCapitalization.Words,
                    maxLength = 255,
                    enabled = !busy
                )
                AppTextField(
                    value = form.email,
                    onValueChange = { onEvent(StaffListUiEvent.OnEmailChanged(it)) },
                    label = stringResource(id = R.string.m1_staff_form_email),
                    leadingIcon = Icons.Default.AlternateEmail,
                    error = form.errors.email,
                    keyboardType = KeyboardType.Email,
                    maxLength = 255,
                    enabled = !busy
                )
                if (creating) {
                    AppTextField(
                        value = form.username,
                        onValueChange = { onEvent(StaffListUiEvent.OnUsernameChanged(it)) },
                        label = stringResource(id = R.string.m1_staff_form_username),
                        leadingIcon = Icons.Default.Badge,
                        error = form.errors.username,
                        maxLength = 100,
                        enabled = !busy
                    )
                }
                AppTextField(
                    value = form.phone,
                    onValueChange = { onEvent(StaffListUiEvent.OnPhoneChanged(it)) },
                    label = stringResource(id = R.string.m1_staff_form_phone),
                    leadingIcon = Icons.Default.Phone,
                    error = form.errors.phone,
                    keyboardType = KeyboardType.Phone,
                    imeAction = if (creating) ImeAction.Next else ImeAction.Done,
                    maxLength = 20,
                    enabled = !busy
                )
            }

            AppSectionCard(
                title = stringResource(id = R.string.staff_form_section_role),
                icon = Icons.Default.Security
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(UserRole.STAFF, UserRole.MANAGER).forEach { role ->
                        val chosen = form.role == role
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (chosen) 2.dp else 1.dp,
                                if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .selectable(selected = chosen, enabled = !busy, role = Role.RadioButton) {
                                    onEvent(StaffListUiEvent.OnRoleChanged(role))
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp)
                            ) {
                                Text(
                                    text = stringResource(id = roleLabelRes(role)),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                if (chosen) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (creating) {
                AppSectionCard(
                    title = stringResource(id = R.string.staff_form_section_password),
                    icon = Icons.Default.Key
                ) {
                    AppTextField(
                        value = form.password,
                        onValueChange = { onEvent(StaffListUiEvent.OnPasswordChanged(it)) },
                        label = stringResource(id = R.string.m1_staff_form_password),
                        leadingIcon = Icons.Default.Key,
                        error = form.errors.password,
                        helper = stringResource(id = R.string.m1_staff_password_note),
                        imeAction = ImeAction.Done,
                        onImeAction = { if (canSubmit && !busy) onEvent(StaffListUiEvent.OnSubmitForm) },
                        maxLength = 100,
                        enabled = !busy
                    )
                    GenerateButton(enabled = !busy) { onEvent(StaffListUiEvent.OnGeneratePassword) }
                }
            }

            val catalog = uiState.catalog
            if (catalog != null) {
                PermissionSection(
                    flags = catalog.delegableFlags,
                    selected = form.permissions,
                    enabled = !busy,
                    onToggle = { onEvent(StaffListUiEvent.OnPermissionToggled(it)) }
                )
            }
        }
    }
}
