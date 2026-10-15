package com.pos.tax.reconciliation.ui.feature.products.scanner

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.ErrorOutline
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.EmptyState
import com.pos.tax.reconciliation.ui.theme.SemanticWarning
import com.pos.tax.reconciliation.ui.feature.products.scanner.components.CameraPreview
import com.pos.tax.reconciliation.ui.feature.products.scanner.components.ScanOverlay

/**
 * Màn quét mã vạch bằng CameraX + ML Kit.
 *  - [pickMode] = false (từ danh sách): tra mã trên máy chủ; có thì mở chi tiết, chưa có thì gợi ý thêm mới.
 *  - [pickMode] = true (từ form): chỉ trả mã quét được về form.
 */
@Composable
fun ScannerScreen(
    pickMode: Boolean,
    viewModel: ScannerViewModel = hiltViewModel(),
    onNavigateBack: () -> Unit,
    onPicked: (String) -> Unit,
    onOpenProduct: (String) -> Unit,
    onAddProduct: (String) -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }
    LaunchedEffect(Unit) { if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA) }

    LaunchedEffect(Unit) {
        viewModel.uiEffect.collect { effect ->
            when (effect) {
                is ScannerUiEffect.OpenProduct -> onOpenProduct(effect.productId)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(if (hasPermission) Color.Black else MaterialTheme.colorScheme.background)) {
        if (!hasPermission) {
            EmptyState(
                icon = Icons.Default.QrCodeScanner,
                title = stringResource(R.string.m2_scan_permission_title),
                message = stringResource(R.string.m2_scan_permission_message),
                actionLabel = stringResource(R.string.m2_scan_permission_grant),
                onAction = { permissionLauncher.launch(Manifest.permission.CAMERA) }
            )
        } else {
            val paused = uiState.isSearching || uiState.notFoundBarcode != null || uiState.errorMessage != null
            CameraPreview(
                paused = paused,
                onBarcode = { code -> if (pickMode) onPicked(code) else viewModel.lookup(code) }
            )
            ScanOverlay(Modifier.fillMaxSize())
            Text(
                text = stringResource(R.string.m2_scan_hint),
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            if (uiState.isSearching) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(24.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    Text(stringResource(R.string.m2_scan_searching), color = Color.White)
                }
            }
            val notFound = uiState.notFoundBarcode
            val error = uiState.errorMessage
            if (notFound != null || error != null) {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val tone = if (notFound != null) SemanticWarning else MaterialTheme.colorScheme.error
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tone.copy(alpha = 0.16f))
                            ) {
                                Icon(
                                    if (notFound != null) Icons.Default.SearchOff else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = tone,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Text(
                                text = notFound?.let { stringResource(R.string.m2_scan_not_found, it) } ?: error.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = viewModel::resetScan, modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.m2_btn_scan))
                            }
                            if (notFound != null && uiState.canWrite) {
                                Button(onClick = { onAddProduct(notFound) }, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.m2_btn_add_product), maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(8.dp)
                .background(if (hasPermission) Color.Black.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.m1_back), tint = if (hasPermission) Color.White else MaterialTheme.colorScheme.onSurface)
        }
    }
}
