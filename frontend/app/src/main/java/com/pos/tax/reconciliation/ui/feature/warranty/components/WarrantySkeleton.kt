package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope

/** Khung xương đúng khuôn thẻ thiết bị (tile 40dp + 4 dòng + huy hiệu). */
@Composable
fun WarrantySkeletonCards(count: Int, modifier: Modifier = Modifier, tag: String = "m6_skeleton") {
    SkeletonScope {
        Column(modifier.testTag(tag), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(count) { SkeletonCard() }
        }
    }
}

@Composable
private fun SkeletonCard() {
    AppSurfaceCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ShimmerBlock(Modifier.size(40.dp), RoundedCornerShape(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    ShimmerBlock(Modifier.fillMaxWidth(0.5f).height(18.dp))
                    ShimmerBlock(Modifier.size(width = 80.dp, height = 24.dp), RoundedCornerShape(50))
                }
                ShimmerBlock(Modifier.fillMaxWidth(0.6f).height(16.dp))
                ShimmerBlock(Modifier.fillMaxWidth(0.8f).height(14.dp))
                ShimmerBlock(Modifier.fillMaxWidth(0.4f).height(14.dp))
            }
        }
    }
}
