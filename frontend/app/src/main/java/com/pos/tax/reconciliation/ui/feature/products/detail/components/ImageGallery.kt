package com.pos.tax.reconciliation.ui.feature.products.detail.components

import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.pos.tax.reconciliation.R

/** Ảnh sản phẩm dạng trượt ngang, có chấm báo vị trí khi có nhiều ảnh. */
@Composable
internal fun ImageGallery(urls: List<String>, modifier: Modifier = Modifier, onImageClick: (Int) -> Unit = {}) {
    val pager = rememberPagerState(pageCount = { urls.size })
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp)
            .shadow(6.dp, RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        HorizontalPager(state = pager, modifier = Modifier.matchParentSize()) { page ->
            AsyncImage(
                model = urls[page],
                contentDescription = stringResource(R.string.m2_image_desc),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clickable { onImageClick(page) }
            )
        }
        if (urls.size > 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                androidx.compose.material3.Text(
                    "${pager.currentPage + 1}/${urls.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
            ) {
                repeat(urls.size) { index ->
                    Box(
                        Modifier
                            .size(if (index == pager.currentPage) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (index == pager.currentPage) Color.White else Color.White.copy(alpha = 0.55f))
                    )
                }
            }
        }
    }
}
