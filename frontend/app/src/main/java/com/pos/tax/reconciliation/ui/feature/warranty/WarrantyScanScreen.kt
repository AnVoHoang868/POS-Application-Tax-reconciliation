package com.pos.tax.reconciliation.ui.feature.warranty

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.hardware.camera.SERIAL_BARCODE_FORMATS
import com.pos.tax.reconciliation.ui.common.ArtEmptyState
import com.pos.tax.reconciliation.ui.common.ArtErrorState
import com.pos.tax.reconciliation.ui.common.EmptyArt
import com.pos.tax.reconciliation.ui.common.ErrorKind
import com.pos.tax.reconciliation.ui.common.rememberCashbookHaptics
import com.pos.tax.reconciliation.ui.feature.products.scanner.components.CameraPreview
import com.pos.tax.reconciliation.ui.feature.products.scanner.components.ScanOverlay
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.SuccessContentDark


private const val CAMERA_PREFS = "m6_camera"
private const val KEY_SAW_RATIONALE = "saw_rationale"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.cameraGranted() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/**
 * M6-W3: quét mã vạch/QR của serial. Xin quyền CAMERA lúc vào màn (không xin ở W1); từ chối thì hướng dẫn và
 * "Nhập tay". Nhận một mã rồi tạm dừng, trả mã thô cho W1 qua [onResult]; null nghĩa là "Nhập tay".
 */
@Composable
fun WarrantyScanScreen(onResult: (String?) -> Unit, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    var access by remember { mutableStateOf(if (context.cameraGranted()) CameraAccess.Granted else CameraAccess.Waiting) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val rationale = context.findActivity()?.let {
            androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA)
        } == true
        val prefs = context.getSharedPreferences(CAMERA_PREFS, Context.MODE_PRIVATE)
        access = cameraAccessAfterResult(granted, rationale, prefs.getBoolean(KEY_SAW_RATIONALE, false))
        // Ghi nhận một lần TỪ CHỐI THẬT (hệ thống còn đề nghị giải thích); đóng hộp bằng Back không tính.
        if (!granted && rationale) prefs.edit().putBoolean(KEY_SAW_RATIONALE, true).apply()
        if (granted) prefs.edit().putBoolean(KEY_SAW_RATIONALE, false).apply()
    }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (access == CameraAccess.Waiting) launcher.launch(Manifest.permission.CAMERA) }
    // Quay lại từ cài đặt: kiểm tra lại; đã cấp thì tự vào chế độ quét.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (context.cameraGranted()) access = CameraAccess.Granted }

    Box(Modifier.fillMaxSize().background(if (access == CameraAccess.Granted || access == CameraAccess.Waiting) Color.Black else MaterialTheme.colorScheme.background)) {
        when (access) {
            CameraAccess.Granted -> ScanContent(onResult)
            CameraAccess.Waiting -> WaitingPermission()
            CameraAccess.Denied, CameraAccess.DeniedForever -> PermissionDenied(
                forever = access == CameraAccess.DeniedForever,
                onGrant = { launcher.launch(Manifest.permission.CAMERA) },
                onSettings = {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                },
                onManual = { onResult(null) }
            )
        }
        val onDark = access == CameraAccess.Granted || access == CameraAccess.Waiting
        val backCd = stringResource(R.string.m1_back)
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
                .align(Alignment.TopStart).statusBarsPadding().padding(8.dp).size(48.dp)
                .background(if (onDark) Color.Black.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                .semantics { contentDescription = backCd }
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = if (onDark) Color.White else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun WaitingPermission() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(color = Color.White)
            Text(stringResource(R.string.m6_scan_opening), color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun PermissionDenied(forever: Boolean, onGrant: () -> Unit, onSettings: () -> Unit, onManual: () -> Unit) {
    ArtEmptyState(
        art = { EmptyArt(Icons.Default.QrCodeScanner, CashflowKind.Neutral, badges = false) },
        title = stringResource(R.string.m6_scan_perm_title),
        message = stringResource(R.string.m6_scan_perm_message) +
            if (forever) "\n" + stringResource(R.string.m6_scan_perm_denied_forever) else "",
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 48.dp),
        primary = {
            Button(onClick = if (forever) onSettings else onGrant, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(if (forever) R.string.m6_scan_perm_settings else R.string.m6_scan_perm_grant))
            }
        },
        secondary = {
            OutlinedButton(onClick = onManual, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.m6_scan_manual)) }
        }
    )
}

@Composable
private fun ScanContent(onResult: (String?) -> Unit) {
    val haptics = rememberCashbookHaptics()
    var captured by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    if (cameraError) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            ArtErrorState(
                kind = ErrorKind.Generic,
                title = stringResource(R.string.m6_scan_camera_error),
                message = stringResource(R.string.m6_scan_hint),
                retryLabel = stringResource(R.string.m6_error_retry),
                onRetry = { cameraError = false; attempt++ },
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = { onResult(null) }, modifier = Modifier.padding(16.dp).heightIn(min = 48.dp).navigationBarsPadding()) {
                Text(stringResource(R.string.m6_scan_manual))
            }
        }
        return
    }
    androidx.compose.runtime.key(attempt) {
        CameraPreview(
            paused = captured,
            onBarcode = { code ->
                if (!captured) {
                    captured = true
                    haptics.confirm()
                    onResult(code)
                }
            },
            formats = SERIAL_BARCODE_FORMATS,
            torchOn = torchOn,
            onTorchAvailable = { hasTorch = it },
            onCameraError = { cameraError = true }
        )
    }
    val frameDescription = stringResource(R.string.m6_scan_frame_cd)
    Box(Modifier.fillMaxSize().semantics { contentDescription = frameDescription }) {
        ScanOverlay(cornerColor = if (captured) SuccessContentDark else Color.White)
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        if (hasTorch) {
            val desc = stringResource(if (torchOn) R.string.m6_scan_torch_off_cd else R.string.m6_scan_torch_on_cd)
        IconButton(
                onClick = { torchOn = !torchOn },
                modifier = Modifier
                    .align(Alignment.TopEnd).padding(8.dp).size(48.dp)
                    .background(if (torchOn) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f), CircleShape)
                    .semantics { role = Role.Switch; contentDescription = desc }
            ) {
                Icon(if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff, null, tint = Color.White)
            }
        }
        Text(
            stringResource(R.string.m6_scan_hint),
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopCenter).padding(top = 72.dp, start = 24.dp, end = 24.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(50))
                .padding(horizontal = 16.dp, vertical = 8.dp)
        )
        OutlinedButton(
            onClick = { onResult(null) },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).widthIn(min = 160.dp).heightIn(min = 48.dp)
                .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50)),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White)
        ) { Text(stringResource(R.string.m6_scan_manual), color = Color.White) }
    }
}
