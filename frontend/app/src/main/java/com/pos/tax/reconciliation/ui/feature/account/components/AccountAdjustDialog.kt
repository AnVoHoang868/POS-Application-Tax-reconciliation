package com.pos.tax.reconciliation.ui.feature.account.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppPrimaryButton
import com.pos.tax.reconciliation.ui.common.AppTextField
import com.pos.tax.reconciliation.ui.common.clearFocusOnTapOutside
import com.pos.tax.reconciliation.ui.feature.account.AccountUiEvent
import com.pos.tax.reconciliation.ui.feature.account.AccountUiState
import com.pos.tax.reconciliation.ui.theme.SemanticError
import com.pos.tax.reconciliation.ui.theme.SemanticSuccess

/** Kiểm kê / điều chỉnh số dư dưới dạng bảng trượt lên: số dư hệ thống, số thực tế, chênh lệch tức thời, lý do. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountAdjustDialog(
    uiState: AccountUiState,
    onEvent: (AccountUiEvent) -> Unit
) {
    if (!uiState.showAdjustDialog) return
    val account = uiState.adjustingAccount ?: return
    val busy = uiState.isSubmittingAdjust

    val actual = uiState.adjustBalanceInput.trim().toLongOrNull()
    val diff = actual?.let { it - account.currentBalance }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onEvent(AccountUiEvent.OnDismissAdjustDialog) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clearFocusOnTapOutside()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = stringResource(R.string.account_dialog_title_adjust),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .padding(14.dp)
            ) {
                Text(account.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        stringResource(R.string.acc_ui_adjust_system),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        CurrencyFormatter.formatVnd(account.currentBalance),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            AppTextField(
                value = uiState.adjustBalanceInput,
                onValueChange = { onEvent(AccountUiEvent.OnAdjustBalanceChanged(it.filter(Char::isDigit).take(15))) },
                label = stringResource(R.string.account_adjust_actual_balance_label),
                maxLength = 15,
                error = uiState.adjustBalanceError,
                enabled = !busy,
                keyboardType = KeyboardType.Number,
                thousandsSeparator = true,
                suffixText = "đ",
                modifier = Modifier.fillMaxWidth()
            )

            if (diff != null) {
                val color = when {
                    diff > 0L -> SemanticSuccess
                    diff < 0L -> SemanticError
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(color.copy(alpha = 0.12f))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(if (diff == 0L) R.string.acc_ui_adjust_match else R.string.acc_ui_adjust_diff),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (diff != 0L) {
                        Text(
                            CurrencyFormatter.formatDiffVnd(diff),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = color
                        )
                    }
                }
            }

            AppTextField(
                value = uiState.adjustReasonInput,
                onValueChange = { onEvent(AccountUiEvent.OnAdjustReasonChanged(it)) },
                label = stringResource(R.string.account_adjust_reason_label),
                maxLength = 500,
                placeholder = stringResource(R.string.account_adjust_reason_placeholder),
                error = uiState.adjustReasonError,
                enabled = !busy,
                imeAction = ImeAction.Done,
                modifier = Modifier.fillMaxWidth()
            )

            AppPrimaryButton(
                text = stringResource(R.string.account_btn_confirm_adjust),
                onClick = { onEvent(AccountUiEvent.OnSubmitAdjust) },
                enabled = !busy && uiState.adjustBalanceInput.isNotBlank() && uiState.adjustReasonInput.isNotBlank(),
                loading = busy,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
