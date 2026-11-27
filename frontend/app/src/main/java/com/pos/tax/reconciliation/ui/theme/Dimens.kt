package com.pos.tax.reconciliation.ui.theme

import androidx.compose.ui.unit.dp

/** Khoảng cách chuẩn của M9 (lề ngang màn = l). */
object PosSpacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp

    /** Report rhythm: between big blocks, between cards, and inside a card. */
    val block = xl
    val card = m
    val inset = l
}

/** Bo góc chuẩn của M9. */
object PosRadius {
    val tile = 12.dp
    val card = 20.dp
    val field = 16.dp
    val sheetTop = 28.dp

    /** Small corner of a chat bubble on the speaker's side. */
    val bubbleTail = 6.dp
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

    /** Icon inside a button next to its label. */
    val iconSmall = 18.dp

    /** M10 reconciliation: height of the multi-line note box and the cap of a scrolling list inside a sheet. */
    val reconNoteMinHeight = 96.dp
    val reconInvalidListMax = 240.dp

    /** M10 reconciliation: status bar thickness, transaction row minimum height, round result icon, compact empty-state art. */
    val reconStatusBar = 14.dp
    val reconRowMin = 72.dp
    val reconRowIcon = 40.dp
    val reconEmptyArt = 72.dp

    /** M13 chat: a bubble never gets wider than this share of the list width; the input box grows to a few lines only. */
    const val chatBubbleMaxFraction = 0.86f
    val chatInputMaxHeight = 140.dp
    val typingDot = 8.dp

    /** M13 robot mascot sizes: FAB icon, avatar next to a bubble, inline status, welcome hero. */
    val robotFab = 40.dp
    val aiFabSize = 64.dp
    val robotAvatar = 28.dp
    val robotInline = 32.dp
    val robotHero = 112.dp

    /** Round Send button of the chat input; same height as the text box so both line up. */
    val chatSendButton = 56.dp

    /** Space kept free under the Overview list so the extended FAB (56dp + margins) never covers the last row. */
    val aiFabClearance = 80.dp

    /** Robot sizes from which the soft ground shadow is drawn. */
    val robotShadowMin = 64.dp

    /** Book table (M11 books): pinned first column and column widths by kind. */
    val bookColFirst = 120.dp
    val bookColText = 160.dp
    val bookColMoney = 128.dp
    val bookColQty = 104.dp

    /** M11 reports: chart plot height, grid line, legend dot, rank badge, height of the date range picker. */
    val reportChartHeight = 200.dp
    val reportGridStroke = 1.dp
    val reportLegendDot = 10.dp
    val reportRankBadge = 28.dp
    val reportRangePickerHeight = 480.dp

    /** Rank row of a report: share bar height, row minimum height, fade width at the cut edge of the period chips. */
    val reportShareBar = 6.dp
    val reportRankRowMin = 88.dp
    val reportChipFade = 28.dp

    /** Thinnest slot of a bar chart (narrower and the plot scrolls sideways) and the dash length of the average line. */
    val reportBarMinSlot = 28.dp
    val reportDash = 4.dp

    /** Overview: line of the previous period behind the columns, waterfall and top-product bar height, donut size and ring. */
    val reportLineStroke = 2.dp
    val overviewBarHeight = 14.dp
    val overviewTopBarHeight = 6.dp
    val overviewDonut = 112.dp
    val overviewDonutRing = 18.dp
}
