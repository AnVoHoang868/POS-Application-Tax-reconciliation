package com.pos.tax.reconciliation.ui.feature.customers

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import com.pos.tax.reconciliation.ui.common.AppHeroTopBar
import com.pos.tax.reconciliation.ui.common.AppHero
import androidx.compose.ui.layout.layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.customer.CustomerDetail
import com.pos.tax.reconciliation.domain.model.customer.CustomerInvoice
import com.pos.tax.reconciliation.ui.common.AppAvatar
import com.pos.tax.reconciliation.ui.common.AppDialog
import com.pos.tax.reconciliation.ui.common.AppInfoRow
import com.pos.tax.reconciliation.ui.common.AppScreenScaffold
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.common.AppStatusChip
import com.pos.tax.reconciliation.ui.common.ChipTone
import com.pos.tax.reconciliation.ui.common.DialogMessage
import com.pos.tax.reconciliation.ui.common.boldArgText
import com.pos.tax.reconciliation.ui.common.ErrorState
import com.pos.tax.reconciliation.ui.common.LoadingState
import com.pos.tax.reconciliation.ui.common.entrance
import com.pos.tax.reconciliation.ui.feature.account.components.CurrencyFormatter
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import kotlinx.coroutines.launch

@Composable
fun CustomerDetailScreen(
    viewModel: CustomerDetailViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(CustomerDetailUiEvent.OnScreenResumed) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is CustomerDetailUiEffect.ShowToast -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    launch { snackbarHostState.showSnackbar(effect.message) }
                }
                CustomerDetailUiEffect.Deleted -> onNavigateBack()
            }
        }
    }

    CustomerDetailContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onEdit = onEdit,
        onShowMessage = { message ->
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(message)
            }
        },
        snackbarHostState = snackbarHostState
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerDetailContent(
    uiState: CustomerDetailUiState,
    onEvent: (CustomerDetailUiEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onEdit: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    snackbarHostState: SnackbarHostState
) {
    val detail = uiState.detail
    AppScreenScaffold(
        snackbarHostState = snackbarHostState,
        drawBehindStatusBar = true,
        topBar = {
            Column {
                AppHero {
                    AppHeroTopBar(
                        title = stringResource(R.string.m4_customer_detail_title),
                        onBack = onNavigateBack,
                        bottomPadding = if (detail != null) 72.dp else 16.dp
                    )
                }
                if (detail != null) {
                    // Ảnh lớn đè lên mép dưới của đầu trang (một nửa trong, một nửa ngoài).
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .layout { measurable, constraints ->
                                val placeable = measurable.measure(constraints)
                                val pull = 52.dp.roundToPx()
                                layout(placeable.width, (placeable.height - pull).coerceAtLeast(0)) {
                                    placeable.placeRelative(0, -pull)
                                }
                            }
                    ) {
                        AppAvatar(
                            name = detail.customer.name,
                            size = 100.dp,
                            muted = !detail.customer.isActive,
                            modifier = Modifier.padding(4.dp)
                        )
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                uiState.isLoading && detail == null -> LoadingState()
                uiState.loadError != null && detail == null -> ErrorState(
                    message = uiState.loadError,
                    retryLabel = stringResource(R.string.m1_retry),
                    onRetry = { onEvent(CustomerDetailUiEvent.OnRetry) }
                )
                detail != null -> DetailBody(uiState, detail, onEvent, onEdit, onShowMessage)
            }
        }
    }

    if (uiState.confirmDelete && detail != null) {
        AppDialog(
            title = stringResource(R.string.m4_customer_delete_title),
            icon = Icons.Default.Delete,
            destructive = true,
            centered = true,
            onDismiss = { onEvent(CustomerDetailUiEvent.OnDismissDialog) },
            confirmLabel = stringResource(R.string.m1_btn_delete),
            dismissLabel = stringResource(R.string.m1_btn_cancel),
            onConfirm = { onEvent(CustomerDetailUiEvent.OnConfirmDelete) },
            loading = uiState.isDeleting
        ) {
            DialogMessage(boldArgText(R.string.ui_customer_delete_message, detail.customer.name), centered = true)
        }
    }
}

@Composable
private fun DetailBody(
    uiState: CustomerDetailUiState,
    detail: CustomerDetail,
    onEvent: (CustomerDetailUiEvent) -> Unit,
    onEdit: (String) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val customer = detail.customer
    val showPoints = uiState.loyalty.isEnabled
    val context = LocalContext.current
    val unavailable = stringResource(R.string.m4_action_unavailable)
    val open: (Intent) -> Unit = { intent -> context.startSafely(intent, onFailure = { onShowMessage(unavailable) }) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "hero") {
            HeroCard(
                detail = detail,
                canEdit = uiState.canEdit,
                onCall = { customer.phone?.let { open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", it, null))) } },
                onEmail = { customer.email?.let { open(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", it, null))) } },
                onEdit = { onEdit(customer.id) },
                modifier = Modifier.entrance()
            )
        }
        item(key = "stats") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth().entrance(delayMillis = 60)
            ) {
                StatTile(
                    icon = Icons.Default.Receipt,
                    label = stringResource(R.string.m4_customer_stat_orders),
                    value = detail.orderCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    icon = Icons.Default.Payments,
                    label = stringResource(R.string.m4_customer_stat_spent),
                    value = CurrencyFormatter.formatVnd(detail.totalSpent),
                    modifier = Modifier.weight(1.5f)
                )
                if (showPoints) {
                    StatTile(
                        icon = Icons.Default.Star,
                        label = stringResource(R.string.m4_customer_stat_points),
                        value = customer.loyaltyPoints.toString(),
                        accent = SemanticWarning,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (showPoints) {
            item(key = "loyalty_rule") {
                val earn = (uiState.loyalty.earnPerAmount ?: 0).toLong()
                val redeem = (uiState.loyalty.redeemValue ?: 0).toLong()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SemanticWarning.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth().entrance(delayMillis = 100)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Star, null, tint = SemanticWarning, modifier = Modifier.size(18.dp))
                        Text(
                            stringResource(
                                R.string.m4_customer_loyalty_rule,
                                CurrencyFormatter.formatVnd(earn).removeSuffix(" đ"),
                                CurrencyFormatter.formatVnd(redeem).removeSuffix(" đ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        item(key = "info") { InfoCard(detail, Modifier.entrance(delayMillis = 140)) }

        item(key = "history_title") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 6.dp, start = 4.dp)) {
                Text(
                    stringResource(R.string.m4_customer_history_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.m4_customer_history_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (uiState.invoicesLoaded && uiState.invoices.isEmpty()) {
            item(key = "history_empty") { HistoryEmpty() }
        }
        items(uiState.invoices, key = { it.id }) { InvoiceRow(it) }
        if (uiState.invoicesNextCursor != null) {
            item(key = "history_more") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (uiState.isLoadingMoreInvoices) {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        OutlinedButton(onClick = { onEvent(CustomerDetailUiEvent.OnLoadMoreInvoices) }) {
                            Text(stringResource(R.string.m4_load_more))
                        }
                    }
                }
            }
        }
        if (uiState.canDelete) {
            item(key = "delete") {
                OutlinedButton(
                    onClick = { onEvent(CustomerDetailUiEvent.OnDeleteClick) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        stringResource(R.string.m4_customer_delete),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

private inline fun Context.startSafely(intent: Intent, onFailure: () -> Unit) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        onFailure()
    }
}

@Composable
private fun HeroCard(
    detail: CustomerDetail,
    canEdit: Boolean,
    onCall: () -> Unit,
    onEmail: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val customer = detail.customer
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth()) {
        Text(
            text = customer.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)
        ) {
            if (customer.isActive) {
                AppStatusChip(stringResource(R.string.m4_customer_status_active), ChipTone.Success)
            } else {
                AppStatusChip(stringResource(R.string.m4_customer_badge_inactive), ChipTone.Neutral)
            }
            IsoDate.formatDate(detail.createdAt).takeIf { it.isNotEmpty() }?.let {
                Text(
                    stringResource(R.string.m4_customer_since, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, start = 8.dp, end = 8.dp)
        ) {
            QuickAction(Icons.Default.Call, stringResource(R.string.m4_action_call), customer.phone != null, onCall)
            QuickAction(Icons.Default.Email, stringResource(R.string.m4_action_email), customer.email != null, onEmail)
            if (canEdit) QuickAction(Icons.Default.Edit, stringResource(R.string.m4_action_edit), true, onEdit)
        }
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), CircleShape)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun StatTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = MaterialTheme.colorScheme.primary
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = modifier
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(32.dp).background(accent.copy(alpha = 0.14f), CircleShape)
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp))
            }
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InfoCard(detail: CustomerDetail, modifier: Modifier = Modifier) {
    val c = detail.customer
    val empty = stringResource(R.string.m4_customer_info_empty)
    AppSectionCard(
        title = stringResource(R.string.m4_customer_section_info),
        icon = Icons.Default.Contacts,
        modifier = modifier
    ) {
        AppInfoRow(Icons.Default.Phone, stringResource(R.string.m4_customer_info_phone), c.phone.orEmpty(), placeholder = empty)
        AppInfoRow(Icons.Default.Email, stringResource(R.string.m4_customer_info_email), c.email.orEmpty(), placeholder = empty)
        AppInfoRow(Icons.Default.Home, stringResource(R.string.m4_customer_info_address), c.address.orEmpty(), placeholder = empty)
        AppInfoRow(Icons.Default.Description, stringResource(R.string.m4_customer_info_note), c.note.orEmpty(), placeholder = empty)
        AppInfoRow(
            Icons.Default.CalendarMonth,
            stringResource(R.string.m4_customer_info_created),
            IsoDate.formatDate(detail.createdAt),
            placeholder = empty
        )
    }
}

@Composable
private fun HistoryEmpty() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(24.dp)
        ) {
            Icon(Icons.Default.Receipt, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
            Text(
                stringResource(R.string.m4_customer_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun InvoiceRow(invoice: CustomerInvoice) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), CircleShape)
            ) {
                Icon(Icons.Default.Receipt, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(invoice.code, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    IsoDate.formatDateTime(invoice.completedAt ?: invoice.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    CurrencyFormatter.formatVnd(invoice.totalAmount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                AppStatusChip(stringResource(invoiceStatusRes(invoice.status)), invoiceTone(invoice.status))
            }
        }
    }
}

private fun invoiceStatusRes(status: String): Int = when (status.uppercase()) {
    "COMPLETED" -> R.string.m4_invoice_status_completed
    "PENDING", "PENDING_PAYMENT" -> R.string.m4_invoice_status_pending
    "CANCELLED" -> R.string.m4_invoice_status_cancelled
    "REFUNDED" -> R.string.m4_invoice_status_refunded
    else -> R.string.m4_invoice_status_other
}

private fun invoiceTone(status: String): ChipTone = when (status.uppercase()) {
    "COMPLETED" -> ChipTone.Success
    "PENDING", "PENDING_PAYMENT" -> ChipTone.Warning
    "CANCELLED" -> ChipTone.Error
    "REFUNDED" -> ChipTone.Info
    else -> ChipTone.Neutral
}
