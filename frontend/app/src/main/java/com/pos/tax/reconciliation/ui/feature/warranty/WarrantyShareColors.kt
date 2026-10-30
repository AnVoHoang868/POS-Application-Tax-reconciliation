package com.pos.tax.reconciliation.ui.feature.warranty

import androidx.compose.ui.graphics.toArgb
import com.pos.tax.reconciliation.core.share.WarrantyShareColors
import com.pos.tax.reconciliation.ui.theme.ExpiredContentLight
import com.pos.tax.reconciliation.ui.theme.InfoContentLight
import com.pos.tax.reconciliation.ui.theme.SuccessContentLight
import com.pos.tax.reconciliation.ui.theme.WarningContentLight

/** Màu chữ trạng thái cho ảnh chia sẻ (luôn bản sáng), lấy từ token để không có hex ngoài Color.kt. */
fun warrantyShareColors() = WarrantyShareColors(
    active = SuccessContentLight.toArgb(),
    expiring = WarningContentLight.toArgb(),
    returned = InfoContentLight.toArgb(),
    neutral = ExpiredContentLight.toArgb()
)
