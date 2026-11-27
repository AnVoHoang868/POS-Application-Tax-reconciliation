package com.pos.tax.reconciliation.ui.feature.overview.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.common.AppIconTile
import com.pos.tax.reconciliation.ui.common.AppSurfaceCard
import com.pos.tax.reconciliation.ui.common.MoneyText
import com.pos.tax.reconciliation.ui.feature.reports.components.money
import com.pos.tax.reconciliation.ui.theme.MoneyTextStyles
import com.pos.tax.reconciliation.ui.theme.PosSize
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/** Supplier debt card for people who have `debt.pay` but not `report.view`; "—" while the figure is unknown. */
@Composable
fun OverviewDebtCard(total: Long?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppSurfaceCard(modifier = modifier.testTag("ov_debt_card"), raised = true, onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PosSpacing.m),
            modifier = Modifier.fillMaxWidth().padding(PosSpacing.l).semantics(mergeDescendants = true) {}
        ) {
            AppIconTile(
                Icons.Default.MenuBook, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer,
                size = PosSize.iconTileM
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.ov_debt_title),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                MoneyText(
                    total?.let(::money) ?: stringResource(R.string.ov_debt_unknown),
                    MoneyTextStyles.medium(), MaterialTheme.colorScheme.onSurface, autoSize = true
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
