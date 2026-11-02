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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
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
import com.pos.tax.reconciliation.ui.feature.products.scanner.components.SCAN_FRAME_HEIGHT
import com.pos.tax.reconciliation.ui.feature.products.scanner.components.ScanOverlay
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.PosRadius
import com.pos.tax.reconciliation.ui.theme.PosSpacing
import com.pos.tax.reconciliation.ui.theme.SuccessContentDark
import com.pos.tax.reconciliation.ui.theme.scanOverlayColors


private const val CAMERA_PREFS = "m6_camera"
private const val KEY_SAW_RATIONALE = "saw_rationale"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun Context.cameraGranted() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

/** Kết quả hộp xin quyền: ghi nhận một lần TỪ CHỐI THẬT (hệ thống còn đề nghị giải thích); đóng hộp bằng Back không tính. */
private fun Context.accessAfterPermissionResult(granted: Boolean): CameraAccess {
    val rationale = findActivity()?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } == true
    val prefs = getSharedPreferences(CAMERA_PREFS, Context.MODE_PRIVATE)
    val result = cameraAccessAfterResult(granted, rationale, prefs.getBoolean(KEY_SAW_RATIONALE, false))
    if (!granted && rationale) prefs.edit().putBoolean(KEY_SAW_RATIONALE, true).apply()
    if (granted) prefs.edit().putBoolean(KEY_SAW_RATIONALE, false).apply()
    return result
}

/** Kích thước riêng của màn quét. */
private object ScanDims {
    val touch = 48.dp
    val manualHeight = 52.dp
    val manualMinWidth = 200.dp
    val manualBorder = 1.5.dp
    val manualIcon = 20.dp

    /** Lề ngang của gợi ý khi nằm trên cùng: chừa chỗ cho Back và đèn pin (48dp + lề). */
    val hintTopInset = 64.dp

    /** Chỗ tối thiểu dưới khung cho gợi ý + nút Nhập tay (bình thường / font lớn); thiếu thì gợi ý lên đầu màn. */
    val roomBelow = 160.dp
    val roomBelowLargeFont = 280.dp
}

/**
 * M6-W3: quét mã vạch/QR của serial. Xin quyền CAMERA lúc vào màn (không xin ở W1); từ chối thì hướng dẫn và
 * "Nhập tay". Nhận một mã rồi tạm dừng, trả mã thô cho W1 qua [onResult]; null nghĩa là "Nhập tay".
 */
@Composable
fun WarrantyScanScreen(onResult: (String?) -> Unit, onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val overlay = scanOverlayColors()
    var access by remember { mutableStateOf(if (context.cameraGranted()) CameraAccess.Granted else CameraAccess.Waiting) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        access = context.accessAfterPermissionResult(granted)
    }
    LaunchedEffect(Unit) { if (access == CameraAccess.Waiting) launcher.launch(Manifest.permission.CAMERA) }
    // Quay lại từ cài đặt: kiểm tra lại; đã cấp thì tự vào chế độ quét.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { if (context.cameraGranted()) access = CameraAccess.Granted }

    val onDark = access == CameraAccess.Granted || access == CameraAccess.Waiting
    Box(Modifier.fillMaxSize().background(if (onDark) overlay.backdrop else MaterialTheme.colorScheme.background)) {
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
        ScanBackButton(onDark, onNavigateBack, Modifier.align(Alignment.TopStart))
    }
}

@Composable
private fun ScanBackButton(onDark: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val overlay = scanOverlayColors()
    val backCd = stringResource(R.string.m1_back)
    IconButton(
        onClick = onClick,
        modifier = modifier
            .statusBarsPadding().padding(PosSpacing.s).size(ScanDims.touch)
            .background(if (onDark) overlay.scrim else Color.Transparent, CircleShape)
            .semantics { contentDescription = backCd }
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = if (onDark) overlay.content else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun WaitingPermission() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            CircularProgressIndicator(color = scanOverlayColors().content)
            Text(stringResource(R.string.m6_scan_opening), color = scanOverlayColors().content, style = MaterialTheme.typography.bodyMedium)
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
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = ScanDims.touch),
        primary = {
            Button(onClick = if (forever) onSettings else onGrant, modifier = Modifier.heightIn(min = ScanDims.touch)) {
                Text(stringResource(if (forever) R.string.m6_scan_perm_settings else R.string.m6_scan_perm_grant))
            }
        },
        secondary = {
            OutlinedButton(onClick = onManual, modifier = Modifier.heightIn(min = ScanDims.touch)) { Text(stringResource(R.string.m6_scan_manual)) }
        }
    )
}

/** Lỗi camera: khối lỗi có "Thử lại" và nút "Nhập tay" (không đổi hành vi). */
@Composable
private fun CameraErrorContent(onRetry: () -> Unit, onManual: () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ArtErrorState(
            kind = ErrorKind.Generic,
            title = stringResource(R.string.m6_scan_camera_error),
            message = stringResource(R.string.m6_scan_hint),
            retryLabel = stringResource(R.string.m6_error_retry),
            onRetry = onRetry,
            modifier = Modifier.weight(1f)
        )
        OutlinedButton(onClick = onManual, modifier = Modifier.padding(PosSpacing.l).heightIn(min = ScanDims.touch).navigationBarsPadding()) {
            Text(stringResource(R.string.m6_scan_manual))
        }
    }
}

@Composable
private fun ScanContent(onResult: (String?) -> Unit) {
    val haptics = rememberCashbookHaptics()
    val overlay = scanOverlayColors()
    var captured by remember { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    if (cameraError) {
        CameraErrorContent(onRetry = { cameraError = false; attempt++ }, onManual = { onResult(null) })
        return
    }
    key(attempt) {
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
        ScanOverlay(cornerColor = if (captured) SuccessContentDark else overlay.content)
    }
    ScanHint()
    Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        if (hasTorch) TorchToggle(torchOn, { torchOn = !torchOn }, Modifier.align(Alignment.TopEnd))
        ManualEntryButton({ onResult(null) }, Modifier.align(Alignment.BottomCenter))
    }
}

/**
 * Gợi ý ngay dưới khung quét (khung cao [SCAN_FRAME_HEIGHT] ở giữa màn). Màn ngang hoặc font lớn không đủ chỗ dưới
 * khung cho gợi ý + Nhập tay thì gợi ý lên đầu màn (giữa Back và đèn pin) để hai thành phần không chồng nhau.
 */
@Composable
private fun ScanHint() {
    val overlay = scanOverlayColors()
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val frameBottom = maxHeight / 2 + SCAN_FRAME_HEIGHT / 2
        val needed = if (largeFont) ScanDims.roomBelowLargeFont else ScanDims.roomBelow
        val placement = if (maxHeight - frameBottom >= needed) {
            Modifier.align(Alignment.TopCenter).padding(top = frameBottom + PosSpacing.l, start = PosSpacing.xl, end = PosSpacing.xl)
        } else {
            Modifier.align(Alignment.TopCenter).statusBarsPadding()
                .padding(top = PosSpacing.s, start = ScanDims.hintTopInset, end = ScanDims.hintTopInset)
        }
        Text(
            stringResource(R.string.m6_scan_hint),
            color = overlay.content,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = placement
                .background(overlay.scrim, RoundedCornerShape(PosRadius.field))
                .padding(horizontal = PosSpacing.l, vertical = PosSpacing.s)
        )
    }
}

/** Đèn pin: nền scrim chung, bật thì nền primary (giữ). */
@Composable
private fun TorchToggle(torchOn: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    val overlay = scanOverlayColors()
    val desc = stringResource(if (torchOn) R.string.m6_scan_torch_off_cd else R.string.m6_scan_torch_on_cd)
    IconButton(
        onClick = onToggle,
        modifier = modifier
            .padding(PosSpacing.s).size(ScanDims.touch)
            .background(if (torchOn) MaterialTheme.colorScheme.primary else overlay.scrim, CircleShape)
            .semantics { role = Role.Switch; contentDescription = desc }
    ) {
        Icon(if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff, null, tint = overlay.content)
    }
}

/**
 * Nút Nhập tay (viền trắng, scrim chung, 52dp). contentDescription giữ như bản cũ (đọc theo chữ "Nhập tay"); khóa
 * m6_scan_manual_cd ("Nhập tay mã serial") còn trong strings nhưng chưa dùng (L-6, thiết kế để tùy chọn).
 */
@Composable
private fun ManualEntryButton(onClick: () -> Unit, modifier: Modifier) {
    val overlay = scanOverlayColors()
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        modifier = modifier
            .padding(bottom = PosSpacing.l).widthIn(min = ScanDims.manualMinWidth).heightIn(min = ScanDims.manualHeight)
            .background(overlay.scrim, RoundedCornerShape(50)),
        border = BorderStroke(ScanDims.manualBorder, overlay.content)
    ) {
        Icon(Icons.Default.Keyboard, contentDescription = null, tint = overlay.content, modifier = Modifier.size(ScanDims.manualIcon))
        Text(stringResource(R.string.m6_scan_manual), color = overlay.content, modifier = Modifier.padding(start = PosSpacing.s))
    }
}
