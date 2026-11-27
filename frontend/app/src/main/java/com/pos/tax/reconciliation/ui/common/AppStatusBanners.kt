package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.SemanticWarning

/**
 * Hai biểu ngữ cố định dưới hero: chỉ đọc (thuê bao hết hạn) rồi cần mạng. Không đóng được, không phải phần tử chạm.
 * Dùng chung cho thu chi (M9) và thuế (M11); mỗi module truyền chuỗi của mình.
 */
@Composable
fun AppStatusBanners(
    isOnline: Boolean,
    offlineText: String,
    isReadOnly: Boolean = false,
    readOnlyText: String = "",
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        if (isReadOnly) ReadOnlyBanner(readOnlyText)
        if (!isOnline) OfflineBanner(offlineText)
    }
}

@Composable
fun ReadOnlyBanner(text: String, modifier: Modifier = Modifier) {
    Surface(color = SemanticWarning.copy(alpha = 0.18f), modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = SemanticWarning, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}
