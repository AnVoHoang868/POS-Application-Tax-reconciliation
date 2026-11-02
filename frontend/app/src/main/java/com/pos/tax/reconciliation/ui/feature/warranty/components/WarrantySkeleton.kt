package com.pos.tax.reconciliation.ui.feature.warranty.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.ShimmerBlock
import com.pos.tax.reconciliation.ui.common.SkeletonScope
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Khung xương đúng khuôn thẻ thiết bị mới: tên, serial, huy hiệu + số ngày, dòng hạn/khách (không ô biểu tượng). */
@Composable
fun WarrantySkeletonCards(count: Int, modifier: Modifier = Modifier, tag: String = "m6_skeleton") {
    SkeletonScope {
        Column(modifier.testTag(tag), verticalArrangement = Arrangement.spacedBy(PosSpacing.m)) {
            repeat(count) { SkeletonCard() }
        }
    }
}

@Composable
private fun SkeletonCard() {
    AppSurfaceCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(PosSpacing.l), verticalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            ShimmerBlock(Modifier.fillMaxWidth(0.6f).height(18.dp))
            ShimmerBlock(Modifier.fillMaxWidth(0.45f).height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(PosSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                ShimmerBlock(Modifier.size(width = 100.dp, height = 28.dp), CircleShape)
                ShimmerBlock(Modifier.width(70.dp).height(14.dp))
            }
            ShimmerBlock(Modifier.fillMaxWidth(0.55f).height(14.dp))
        }
    }
}
