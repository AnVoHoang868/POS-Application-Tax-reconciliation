package com.pos.tax.reconciliation.ui.feature.warranty

/** Trạng thái quyền CAMERA ở W3. */
enum class CameraAccess { Granted, Waiting, Denied, DeniedForever }

/**
 * Phân loại kết quả hộp xin quyền. "Từ chối vĩnh viễn" chỉ khi đã từng có một lần TỪ CHỐI THẬT (hệ thống từng đề
 * nghị giải thích, [sawRationaleBefore]) mà nay không còn đề nghị nữa. Đóng hộp bằng Back (Android 11+) không phải
 * từ chối vĩnh viễn: vẫn cho "Cho phép" lại, không đưa sang Cài đặt.
 */
fun cameraAccessAfterResult(granted: Boolean, shouldShowRationale: Boolean, sawRationaleBefore: Boolean): CameraAccess = when {
    granted -> CameraAccess.Granted
    shouldShowRationale -> CameraAccess.Denied
    sawRationaleBefore -> CameraAccess.DeniedForever
    else -> CameraAccess.Denied
}
