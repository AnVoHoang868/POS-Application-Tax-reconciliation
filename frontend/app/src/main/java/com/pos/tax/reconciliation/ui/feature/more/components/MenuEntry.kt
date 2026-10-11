package com.pos.tax.reconciliation.ui.feature.more.components

import androidx.compose.ui.graphics.vector.ImageVector

/** Một dòng chức năng trong menu mở rộng. [destructive] tô đỏ (đăng xuất). */
data class MenuEntry(
    val icon: ImageVector,
    val title: String,
    val description: String,
    val onClick: () -> Unit,
    val destructive: Boolean = false
)
