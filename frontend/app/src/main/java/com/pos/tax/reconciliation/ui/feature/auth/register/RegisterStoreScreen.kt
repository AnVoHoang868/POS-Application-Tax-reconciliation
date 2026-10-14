package com.pos.tax.reconciliation.ui.feature.auth.register

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthHeroCompact
import com.pos.tax.reconciliation.ui.feature.auth.components.AuthSheet
import com.pos.tax.reconciliation.ui.theme.AppWhite
import com.pos.tax.reconciliation.ui.theme.BrandAccent
import com.pos.tax.reconciliation.ui.theme.BrandDeep
import com.pos.tax.reconciliation.ui.theme.BrandPrimaryDark
import com.pos.tax.reconciliation.ui.theme.OnBrandMuted

private const val STEP_STORE = 1
private const val STEP_ADMIN = 2

@Composable
fun RegisterStoreScreen(
    viewModel: RegisterStoreViewModel = hiltViewModel(),
    onNavigateToLogin: () -> Unit,
    onRegistered: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                RegisterStoreUiEffect.Success -> onRegistered()
                is RegisterStoreUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                RegisterStoreUiEffect.NavigateToLogin -> onNavigateToLogin()
            }
        }
    }

    RegisterStoreContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        snackbarHostState = snackbarHostState
    )
}

@Composable
private fun RegisterStoreContent(
    uiState: RegisterStoreUiState,
    onEvent: (RegisterStoreUiEvent) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    // Bước hiện tại chỉ là trạng thái trình bày; dữ liệu nhập vẫn nằm hết trong uiState của ViewModel.
    var step by rememberSaveable { mutableIntStateOf(STEP_STORE) }

    // Gửi đăng ký mà ViewModel báo lỗi ở ô thuộc bước 1 thì đưa người dùng về bước 1 để sửa.
    LaunchedEffect(uiState.storeNameError, uiState.phoneError) {
        if (uiState.storeNameError != null || uiState.phoneError != null) step = STEP_STORE
    }

    BackHandler(enabled = step == STEP_ADMIN) { step = STEP_STORE }

    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        containerColor = MaterialTheme.colorScheme.surface
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            AuthHeroCompact(
                title = stringResource(id = R.string.register_store_header_title),
                onBack = {
                    if (step == STEP_ADMIN) step = STEP_STORE
                    else onEvent(RegisterStoreUiEvent.OnNavigateToLogin)
                },
                backDescription = stringResource(id = R.string.m1_back_to_login),
                bottomContent = { RegisterStepper(step = step) }
            )

            // Chỉ tấm form trắng cuộn; đầu trang và thanh bước đứng yên.
            AuthSheet(modifier = Modifier.weight(1f)) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .entrance(delayMillis = 80)
                ) {
                    if (step == STEP_STORE) {
                        StoreStep(
                            uiState = uiState,
                            onEvent = onEvent,
                            onNext = { step = STEP_ADMIN }
                        )
                    } else {
                        AdminStep(uiState = uiState, onEvent = onEvent)
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(id = R.string.register_have_account),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { onEvent(RegisterStoreUiEvent.OnNavigateToLogin) },
                            enabled = !uiState.isLoading
                        ) {
                            Text(
                                text = stringResource(id = R.string.register_btn_login_link),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoreStep(
    uiState: RegisterStoreUiState,
    onEvent: (RegisterStoreUiEvent) -> Unit,
    onNext: () -> Unit
) {
    SectionTitle(text = stringResource(id = R.string.register_section_store_title))

    AppTextField(
        value = uiState.storeName,
        onValueChange = { onEvent(RegisterStoreUiEvent.OnStoreNameChanged(it)) },
        label = stringResource(id = R.string.register_store_name_label_short),
        placeholder = stringResource(id = R.string.register_store_name_placeholder),
        leadingIcon = Icons.Default.Storefront,
        error = uiState.storeNameError,
        capitalization = KeyboardCapitalization.Words,
        maxLength = 255,
        enabled = !uiState.isLoading
    )
    AppTextField(
        value = uiState.taxCode,
        onValueChange = { onEvent(RegisterStoreUiEvent.OnTaxCodeChanged(it.filter(Char::isDigit))) },
        label = stringResource(id = R.string.register_tax_code_label_optional),
        placeholder = stringResource(id = R.string.register_tax_code_placeholder),
        leadingIcon = Icons.AutoMirrored.Filled.ReceiptLong,
        keyboardType = KeyboardType.Number,
        maxLength = 14,
        enabled = !uiState.isLoading
    )
    AppTextField(
        value = uiState.phone,
        onValueChange = { onEvent(RegisterStoreUiEvent.OnPhoneChanged(it)) },
        label = stringResource(id = R.string.register_phone_label_optional),
        placeholder = stringResource(id = R.string.register_phone_placeholder),
        error = uiState.phoneError,
        leadingIcon = Icons.Default.Phone,
        keyboardType = KeyboardType.Phone,
        imeAction = ImeAction.Done,
        onImeAction = { if (uiState.storeName.isNotBlank()) onNext() },
        maxLength = 15,
        enabled = !uiState.isLoading
    )

    AppPrimaryButton(
        text = stringResource(id = R.string.register_step_next),
        onClick = onNext,
        enabled = uiState.storeName.isNotBlank()
    )
}

@Composable
private fun AdminStep(
    uiState: RegisterStoreUiState,
    onEvent: (RegisterStoreUiEvent) -> Unit
) {
    // Chỉ để hiển thị gợi ý độ mạnh mật khẩu; việc kiểm tra thật vẫn do ViewModel thực hiện khi gửi.
    val password = uiState.password
    val ruleLength = password.length >= 8
    val ruleUpper = password.any { it.isUpperCase() }
    val ruleLower = password.any { it.isLowerCase() }
    val ruleDigit = password.any { it.isDigit() }
    val metCount = listOf(ruleLength, ruleUpper, ruleLower, ruleDigit).count { it }
    val canSubmit = uiState.adminEmail.isNotBlank() && password.isNotEmpty()

    SectionTitle(text = stringResource(id = R.string.register_admin_heading))

    AppTextField(
        value = uiState.adminName,
        onValueChange = { onEvent(RegisterStoreUiEvent.OnAdminNameChanged(it)) },
        label = stringResource(id = R.string.register_admin_name_label_short),
        placeholder = stringResource(id = R.string.register_admin_name_placeholder),
        leadingIcon = Icons.Default.Person,
        capitalization = KeyboardCapitalization.Words,
        maxLength = 255,
        enabled = !uiState.isLoading
    )
    AppTextField(
        value = uiState.adminEmail,
        onValueChange = { onEvent(RegisterStoreUiEvent.OnAdminEmailChanged(it)) },
        label = stringResource(id = R.string.auth_username_label),
        placeholder = stringResource(id = R.string.register_admin_email_placeholder),
        leadingIcon = Icons.Default.AlternateEmail,
        error = uiState.adminEmailError,
        keyboardType = KeyboardType.Email,
        maxLength = 255,
        enabled = !uiState.isLoading
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppTextField(
            value = password,
            onValueChange = { onEvent(RegisterStoreUiEvent.OnPasswordChanged(it)) },
            label = stringResource(id = R.string.auth_new_password_label),
            placeholder = stringResource(id = R.string.register_password_placeholder),
            leadingIcon = Icons.Default.Lock,
            error = uiState.passwordError,
            isPassword = true,
            passwordVisible = uiState.isPasswordVisible,
            onTogglePasswordVisibility = { onEvent(RegisterStoreUiEvent.OnTogglePasswordVisibility) },
            togglePasswordDescription = stringResource(id = R.string.m1_toggle_password),
            imeAction = ImeAction.Done,
            onImeAction = { onEvent(RegisterStoreUiEvent.OnSubmitClick) },
            maxLength = 128,
            enabled = !uiState.isLoading
        )
        StrengthMeter(filled = metCount)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            RuleChip(text = stringResource(id = R.string.register_rule_length), met = ruleLength, modifier = Modifier.weight(1f))
            RuleChip(text = stringResource(id = R.string.register_rule_upper), met = ruleUpper, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            RuleChip(text = stringResource(id = R.string.register_rule_lower), met = ruleLower, modifier = Modifier.weight(1f))
            RuleChip(text = stringResource(id = R.string.register_rule_digit), met = ruleDigit, modifier = Modifier.weight(1f))
        }
    }

    AppPrimaryButton(
        text = stringResource(id = R.string.register_btn_submit),
        onClick = { onEvent(RegisterStoreUiEvent.OnSubmitClick) },
        enabled = canSubmit,
        loading = uiState.isLoading
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface
    )
}

/** Thanh 4 đoạn cho biết đã đạt bao nhiêu quy tắc mật khẩu. */
@Composable
private fun StrengthMeter(filled: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        repeat(4) { index ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .background(
                        color = if (index < filled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
            )
        }
    }
}

@Composable
private fun RuleChip(text: String, met: Boolean, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = if (met) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (met) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Icon(
                imageVector = if (met) Icons.Default.Check else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Thanh bước trong đầu trang: bước đã xong màu hổ phách, bước hiện tại nền trắng, bước chưa tới viền mờ. */
@Composable
private fun RegisterStepper(step: Int) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        StepDot(index = STEP_STORE, step = step)
        StepLabel(text = stringResource(id = R.string.register_stepper_step1), active = step == STEP_STORE)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(2.dp)
                .background(
                    color = if (step > STEP_STORE) BrandAccent else AppWhite.copy(alpha = 0.28f),
                    shape = CircleShape
                )
        )
        StepDot(index = STEP_ADMIN, step = step)
        StepLabel(text = stringResource(id = R.string.register_stepper_step2), active = step == STEP_ADMIN)
    }
}

@Composable
private fun StepDot(index: Int, step: Int) {
    val done = step > index
    val active = step == index
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(28.dp)
            .then(
                when {
                    done -> Modifier.background(BrandAccent, CircleShape)
                    active -> Modifier.background(AppWhite, CircleShape)
                    else -> Modifier.border(1.5.dp, AppWhite.copy(alpha = 0.55f), CircleShape)
                }
            )
    ) {
        if (done) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = BrandDeep,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Text(
                text = index.toString(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = if (active) BrandPrimaryDark else OnBrandMuted
            )
        }
    }
}

@Composable
private fun StepLabel(text: String, active: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        color = if (active) AppWhite else OnBrandMuted
    )
}
