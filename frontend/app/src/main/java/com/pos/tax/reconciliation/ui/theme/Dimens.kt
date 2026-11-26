package com.pos.tax.reconciliation.ui.theme

import androidx.compose.ui.unit.dp

/** Khoảng cách chuẩn của M9 (lề ngang màn = l). */
object PosSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
}

/** Bo góc chuẩn của M9. */
object PosRadius {
    val tile = 12.dp
    val card = 20.dp
    val field = 16.dp
    val sheetTop = 28.dp
}

/** Độ nổi: bóng chỉ cho thẻ tổng, hero tồn cuối kỳ, biên lai, thanh đáy (không bóng từng hàng danh sách). */
object PosElevation {
    val card = 1.dp
    val raised = 4.dp
    val bar = 8.dp
}

/** Kích thước chuẩn dùng chung (vùng chạm, chip, ô icon, thanh tiến độ, vạch nhấn). */
object PosSize {
    val touch = 48.dp
    val chipHeight = 40.dp
    val rowMin = 56.dp
    val iconTileS = 32.dp
    val iconTileM = 40.dp
    val progress = 8.dp
    val accentBar = 4.dp

    /** Book table (M11 books): pinned first column and column widths by kind. */
    val bookColFirst = 120.dp
    val bookColText = 160.dp
    val bookColMoney = 128.dp
    val bookColQty = 104.dp
}
