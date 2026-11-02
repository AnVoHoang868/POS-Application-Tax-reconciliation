package com.pos.tax.reconciliation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.theme.CashflowKind
import com.pos.tax.reconciliation.ui.theme.cashflowTone

/**
 * Minh họa trạng thái rỗng vẽ bằng hình cơ bản: vòng ngoài 128dp, vòng giữa 96dp, biểu tượng 44dp,
 * hai ô nhỏ Chi và Thu lệch ở hai góc. Chỉ trang trí, bỏ khỏi cây ngữ nghĩa.
 */
@Composable
fun EmptyArt(icon: ImageVector, kind: CashflowKind = CashflowKind.Neutral, modifier: Modifier = Modifier, badges: Boolean = true) {
    val tone = cashflowTone(kind)
    Box(modifier.size(128.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Box(Modifier.size(128.dp).clip(CircleShape).background(tone.container.copy(alpha = 0.35f)))
        Box(Modifier.size(96.dp).clip(CircleShape).background(tone.container), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tone.onContainer, modifier = Modifier.size(44.dp))
        }
        if (badges) CashflowIconTile(CashflowKind.Expense, Modifier.align(Alignment.TopEnd), size = 28.dp)
        if (badges) CashflowIconTile(CashflowKind.Income, Modifier.align(Alignment.BottomStart), size = 28.dp)
    }
}

/** Trạng thái rỗng: minh họa, tiêu đề, câu hướng dẫn tối đa 3 dòng, rồi nút. */
@Composable
fun ArtEmptyState(
    art: @Composable () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    primary: (@Composable () -> Unit)? = null,
    secondary: (@Composable () -> Unit)? = null
) {
    // Trong LazyColumn (chiều cao không giới hạn) không được fillMaxSize/verticalScroll: co theo nội dung.
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val bounded = constraints.hasBoundedHeight
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = (if (bounded) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth())
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        art()
        Spacer(Modifier.height(20.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3
            )
        }
        if (primary != null || secondary != null) Spacer(Modifier.height(24.dp))
        primary?.invoke()
        if (primary != null && secondary != null) Spacer(Modifier.height(8.dp))
        secondary?.invoke()
    }
    }
}

enum class ErrorKind { Network, Server, Generic }

/**
 * Trạng thái lỗi: ô biểu tượng errorContainer 72dp (mất mạng: WifiOff), tiêu đề, thông báo lỗi hiện có
 * và nút "Thử lại" 48dp. Giữ nguyên các bộ lọc ở trên (do màn quyết định).
 */
@Composable
fun ArtErrorState(
    kind: ErrorKind,
    title: String,
    message: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp)
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (kind == ErrorKind.Network) Icons.Default.WifiOff else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(6.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        FilledTonalButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(retryLabel, modifier = Modifier.padding(start = 8.dp))
        }
    }
}
