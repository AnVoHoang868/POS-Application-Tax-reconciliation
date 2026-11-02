package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.compose.ui.graphics.toArgb
import com.pos.tax.reconciliation.core.share.WarrantyShareColors
import com.pos.tax.reconciliation.ui.theme.ExpiredContentLight
import com.pos.tax.reconciliation.ui.theme.InfoContainer
import com.pos.tax.reconciliation.ui.theme.InfoContentLight
import com.pos.tax.reconciliation.ui.theme.PosTaxLightColorScheme
import com.pos.tax.reconciliation.ui.theme.SuccessContainer
import com.pos.tax.reconciliation.ui.theme.SuccessContentLight
import com.pos.tax.reconciliation.ui.theme.WarningContainer
import com.pos.tax.reconciliation.ui.theme.WarningContentLight

/**
 * Màu cho ảnh chia sẻ (luôn bản sáng), lấy từ token để không có hex ngoài Color.kt: chữ + nền tonal của huy hiệu
 * từng trạng thái (cùng cặp với `warrantyTone` bản sáng), chữ chính, chữ mờ, đường kẻ, nền.
 */
fun warrantyShareColors(): WarrantyShareColors {
    val scheme = PosTaxLightColorScheme
    return WarrantyShareColors(
        active = SuccessContentLight.toArgb(),
        expiring = WarningContentLight.toArgb(),
        returned = InfoContentLight.toArgb(),
        neutral = ExpiredContentLight.toArgb(),
        activeContainer = SuccessContainer.toArgb(),
        expiringContainer = WarningContainer.toArgb(),
        returnedContainer = InfoContainer.toArgb(),
        neutralContainer = scheme.surfaceContainerHigh.toArgb(),
        ink = scheme.onSurface.toArgb(),
        muted = scheme.onSurfaceVariant.toArgb(),
        rule = scheme.outlineVariant.toArgb(),
        background = scheme.surface.toArgb()
    )
}
