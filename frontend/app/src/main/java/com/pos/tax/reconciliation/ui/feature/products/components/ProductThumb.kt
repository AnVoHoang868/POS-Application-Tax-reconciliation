package com.pos.tax.reconciliation.ui.feature.products.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.pos.tax.reconciliation.R

/** Ảnh đại diện; chưa có ảnh thì hiện chữ cái đầu của tên trên nền màu thương hiệu nhạt. */
@Composable
fun ProductThumb(url: String?, name: String, modifier: Modifier = Modifier, cornerRadius: androidx.compose.ui.unit.Dp = 16.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
    ) {
        // chữ cái đầu luôn nằm dưới: ảnh lỗi, đang tải hoặc không tải được vẫn không để lại ô trống
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = stringResource(R.string.m2_image_desc),
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}
