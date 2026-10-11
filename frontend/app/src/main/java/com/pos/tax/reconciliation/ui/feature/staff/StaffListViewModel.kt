package com.pos.tax.reconciliation.ui.feature.staff

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.result.AppError
import com.pos.tax.reconciliation.core.result.AppResult
import com.pos.tax.reconciliation.core.security.Permissions
import com.pos.tax.reconciliation.core.validation.Validators
import com.pos.tax.reconciliation.domain.model.UserRole
import com.pos.tax.reconciliation.domain.model.auth.UserProfile
import com.pos.tax.reconciliation.domain.model.staff.CreateStaffParams
import com.pos.tax.reconciliation.domain.model.staff.UpdateStaffParams
import com.pos.tax.reconciliation.domain.usecase.auth.GetCurrentUserUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.CreateStaffUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.DeleteStaffUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.GetPermissionCatalogUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.GetStaffUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.ResetStaffPasswordUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.SetStaffLockedUseCase
import com.pos.tax.reconciliation.domain.usecase.staff.UpdateStaffUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StaffListViewModel @Inject constructor(
    private val getCurrentUser: GetCurrentUserUseCase,
    private val getStaff: GetStaffUseCase,
    private val getCatalog: GetPermissionCatalogUseCase,
    private val createStaff: CreateStaffUseCase,
    private val updateStaff: UpdateStaffUseCase,
    private val setLocked: SetStaffLockedUseCase,
    private val resetPassword: ResetStaffPasswordUseCase,
    private val deleteStaff: DeleteStaffUseCase,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(StaffListUiState())
    val uiState: StateFlow<StaffListUiState> = _uiState.asStateFlow()

    private val _uiEffect = Channel<StaffListUiEffect>()
    val uiEffect = _uiEffect.receiveAsFlow()

    private val staffOrder = compareBy<UserProfile>({ it.role.ordinal }, { it.fullName.lowercase() })

    init {
        loadData()
    }

    fun onEvent(event: StaffListUiEvent) {
        when (event) {
            StaffListUiEvent.OnRefresh -> loadData()
            StaffListUiEvent.OnAddClick -> openCreateForm()
            is StaffListUiEvent.OnEditClick -> openEditForm(event.user)
            is StaffListUiEvent.OnLockClick -> setDialog(StaffDialog.ConfirmLock(event.user))
            is StaffListUiEvent.OnResetPasswordClick -> setDialog(StaffDialog.ResetPassword(event.user))
            is StaffListUiEvent.OnDeleteClick -> setDialog(StaffDialog.ConfirmDelete(event.user))
            StaffListUiEvent.OnDismissDialog -> if (!_uiState.value.isSubmitting) setDialog(null)

            is StaffListUiEvent.OnFullNameChanged -> updateForm { it.copy(fullName = event.value, errors = it.errors.copy(fullName = null)) }
            is StaffListUiEvent.OnEmailChanged -> updateForm {
                val username = if (it.usernameEdited || it.editing != null) it.username else Validators.usernameFromEmail(event.value)
                it.copy(email = event.value, username = username, errors = it.errors.copy(email = null, username = null))
            }
            is StaffListUiEvent.OnUsernameChanged -> updateForm {
                it.copy(username = event.value, usernameEdited = true, errors = it.errors.copy(username = null))
            }
            is StaffListUiEvent.OnPhoneChanged -> updateForm { it.copy(phone = event.value, errors = it.errors.copy(phone = null)) }
            is StaffListUiEvent.OnPasswordChanged -> updateForm { it.copy(password = event.value, errors = it.errors.copy(password = null)) }
            is StaffListUiEvent.OnRoleChanged -> changeRole(event.role)
            is StaffListUiEvent.OnPermissionToggled -> updateForm {
                it.copy(permissions = if (event.flag in it.permissions) it.permissions - event.flag else it.permissions + event.flag)
            }
            StaffListUiEvent.OnGeneratePassword -> updateForm {
                it.copy(password = Validators.generatePassword(), errors = it.errors.copy(password = null))
            }
            StaffListUiEvent.OnSubmitForm -> submitForm()

            is StaffListUiEvent.OnResetPasswordChanged -> updateReset { it.copy(password = event.value, error = null) }
            StaffListUiEvent.OnGenerateResetPassword -> updateReset { it.copy(password = Validators.generatePassword(), error = null) }
            StaffListUiEvent.OnConfirmResetPassword -> confirmReset()
            StaffListUiEvent.OnConfirmLock -> confirmLock()
            StaffListUiEvent.OnConfirmDelete -> confirmDelete()
        }
    }

    // ---------------------------------------------------------------- loading

    private fun loadData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, loadError = null) }
            when (val me = getCurrentUser()) {
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isLoading = false, loadError = me.error.message) }
                    return@launch
                }
                is AppResult.Success -> {
                    val canManage = Permissions.USER_MANAGE in me.data.permissions
                    _uiState.update { it.copy(canManage = canManage, currentUserId = me.data.id) }
                    if (!canManage) {
                        _uiState.update { it.copy(isLoading = false, staffList = emptyList()) }
                        return@launch
                    }
                }
                is AppResult.Loading -> return@launch
            }

            if (_uiState.value.catalog == null) {
                (getCatalog() as? AppResult.Success)?.let { c -> _uiState.update { it.copy(catalog = c.data) } }
            }
            when (val list = getStaff()) {
                is AppResult.Success -> _uiState.update {
                    it.copy(isLoading = false, staffList = list.data.sortedWith(staffOrder))
                }
                is AppResult.Failure -> _uiState.update { it.copy(isLoading = false, loadError = list.error.message) }
                is AppResult.Loading -> Unit
            }
        }
    }

    // ---------------------------------------------------------------- form

    private fun setDialog(dialog: StaffDialog?) = _uiState.update { it.copy(dialog = dialog) }

    private fun updateForm(transform: (StaffDialog.Form) -> StaffDialog.Form) = _uiState.update { s ->
        (s.dialog as? StaffDialog.Form)?.let { s.copy(dialog = transform(it)) } ?: s
    }

    private fun updateReset(transform: (StaffDialog.ResetPassword) -> StaffDialog.ResetPassword) = _uiState.update { s ->
        (s.dialog as? StaffDialog.ResetPassword)?.let { s.copy(dialog = transform(it)) } ?: s
    }

    private fun openCreateForm() {
        val catalog = _uiState.value.catalog
        setDialog(StaffDialog.Form(role = UserRole.STAFF, permissions = catalog?.defaultsFor(UserRole.STAFF).orEmpty()))
    }

    private fun openEditForm(user: UserProfile) {
        setDialog(
            StaffDialog.Form(
                editing = user,
                fullName = user.fullName,
                email = user.email.orEmpty(),
                username = user.username,
                phone = user.phoneNumber.orEmpty(),
                role = user.role,
                permissions = user.permissions
            )
        )
    }

    /** Đổi vai trò thì đặt lại cờ quyền về mặc định của vai trò mới. */
    private fun changeRole(role: UserRole) {
        val catalog = _uiState.value.catalog
        updateForm { it.copy(role = role, permissions = catalog?.defaultsFor(role) ?: it.permissions) }
    }

    private fun validateForm(form: StaffDialog.Form): StaffFormErrors {
        val creating = form.editing == null
        return StaffFormErrors(
            fullName = if (form.fullName.trim().length < 2) context.getString(R.string.m1_staff_error_name) else null,
            email = when {
                form.email.isBlank() -> context.getString(R.string.m1_register_error_email_required)
                !Validators.isValidEmail(form.email) -> context.getString(R.string.m1_login_error_email_invalid)
                else -> null
            },
            username = if (creating && form.username.trim().length < 2) context.getString(R.string.m1_staff_error_username) else null,
            phone = if (form.phone.isNotBlank() && !Validators.isValidPhone(form.phone)) context.getString(R.string.m1_error_phone_invalid) else null,
            password = if (creating && !Validators.isStrongPassword(form.password)) context.getString(R.string.m1_password_rule_hint) else null
        )
    }

    private fun StaffFormErrors.hasError() = listOf(fullName, email, username, phone, password).any { it != null }

    private fun submitForm() {
        val state = _uiState.value
        val form = state.dialog as? StaffDialog.Form ?: return
        if (state.isSubmitting) return

        val errors = validateForm(form)
        if (errors.hasError()) {
            updateForm { it.copy(errors = errors) }
            return
        }
        val editing = form.editing
        val catalog = state.catalog
        _uiState.update { it.copy(isSubmitting = true) }

        viewModelScope.launch {
            val result: AppResult<UserProfile> = if (editing == null) {
                val overrides = catalog?.overridesFor(form.role, form.permissions)
                    ?.takeIf { it.grant.isNotEmpty() || it.revoke.isNotEmpty() }
                createStaff(
                    CreateStaffParams(
                        fullName = form.fullName,
                        email = form.email,
                        username = form.username,
                        role = form.role,
                        password = form.password,
                        phone = form.phone.ifBlank { null },
                        permissions = overrides
                    )
                )
            } else {
                updateStaff(editing.id, buildUpdate(editing, form, catalog))
            }
            handleFormResult(result, editing == null, form.fullName.trim())
        }
    }

    private fun buildUpdate(
        original: UserProfile,
        form: StaffDialog.Form,
        catalog: com.pos.tax.reconciliation.domain.model.staff.PermissionCatalog?
    ): UpdateStaffParams {
        val roleChanged = form.role != original.role
        val permissionsChanged = form.permissions != original.permissions
        return UpdateStaffParams(
            fullName = form.fullName.trim().takeIf { it != original.fullName },
            email = form.email.trim().lowercase().takeIf { it != original.email?.lowercase() },
            phone = form.phone.trim().takeIf { it != original.phoneNumber.orEmpty() },
            role = form.role.takeIf { roleChanged },
            permissions = if (roleChanged || permissionsChanged) catalog?.overridesFor(form.role, form.permissions) else null
        )
    }

    private suspend fun handleFormResult(result: AppResult<UserProfile>, created: Boolean, name: String) {
        when (result) {
            is AppResult.Success -> {
                _uiState.update { it.copy(isSubmitting = false, dialog = null) }
                val message = if (created) context.getString(R.string.m1_staff_created, name)
                else context.getString(R.string.m1_staff_updated)
                _uiEffect.send(StaffListUiEffect.ShowToast(message))
                refreshList()
            }
            is AppResult.Failure -> {
                val error = result.error
                val code = (error as? AppError.Api)?.code
                _uiState.update { it.copy(isSubmitting = false) }
                when (code) {
                    "EMAIL_ALREADY_USED" -> updateForm { it.copy(errors = it.errors.copy(email = error.message)) }
                    "USERNAME_ALREADY_USED" -> updateForm { it.copy(errors = it.errors.copy(username = error.message)) }
                    "PASSWORD_WEAK" -> updateForm { it.copy(errors = it.errors.copy(password = error.message)) }
                    else -> _uiEffect.send(StaffListUiEffect.ShowToast(error.message))
                }
            }
            is AppResult.Loading -> Unit
        }
    }

    // ---------------------------------------------------------------- actions

    private fun confirmReset() {
        val state = _uiState.value
        val dialog = state.dialog as? StaffDialog.ResetPassword ?: return
        if (state.isSubmitting) return
        if (!Validators.isStrongPassword(dialog.password)) {
            updateReset { it.copy(error = context.getString(R.string.m1_password_rule_hint)) }
            return
        }
        runAction(R.string.m1_staff_password_reset) { resetPassword(dialog.user.id, dialog.password) }
    }

    private fun confirmLock() {
        val state = _uiState.value
        val dialog = state.dialog as? StaffDialog.ConfirmLock ?: return
        if (state.isSubmitting) return
        val lock = dialog.user.status.equals("ACTIVE", ignoreCase = true)
        runAction(if (lock) R.string.m1_staff_locked else R.string.m1_staff_unlocked) {
            setLocked(dialog.user.id, lock)
        }
    }

    private fun confirmDelete() {
        val state = _uiState.value
        val dialog = state.dialog as? StaffDialog.ConfirmDelete ?: return
        if (state.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            when (val result = deleteStaff(dialog.user.id)) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false, dialog = null) }
                    _uiEffect.send(StaffListUiEffect.ShowToast(context.getString(R.string.m1_staff_deleted)))
                    refreshList()
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSubmitting = false, dialog = null) }
                    _uiEffect.send(StaffListUiEffect.ShowToast(result.error.message))
                }
                is AppResult.Loading -> Unit
            }
        }
    }

    private fun runAction(successMessageRes: Int, call: suspend () -> AppResult<UserProfile>) {
        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            when (val result = call()) {
                is AppResult.Success -> {
                    _uiState.update { it.copy(isSubmitting = false, dialog = null) }
                    _uiEffect.send(StaffListUiEffect.ShowToast(context.getString(successMessageRes)))
                    refreshList()
                }
                is AppResult.Failure -> {
                    _uiState.update { it.copy(isSubmitting = false, dialog = null) }
                    _uiEffect.send(StaffListUiEffect.ShowToast(result.error.message))
                }
                is AppResult.Loading -> Unit
            }
        }
    }

    private suspend fun refreshList() {
        (getStaff() as? AppResult.Success)?.let { list ->
            _uiState.update { it.copy(staffList = list.data.sortedWith(staffOrder)) }
        }
    }
}
