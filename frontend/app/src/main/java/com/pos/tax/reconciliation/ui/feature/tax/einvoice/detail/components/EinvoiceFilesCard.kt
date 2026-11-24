package com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.domain.model.tax.EinvoiceFileKind
import com.pos.tax.reconciliation.ui.common.AppOutlinedButton
import com.pos.tax.reconciliation.ui.common.AppSectionCard
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceUiEvent
import com.pos.tax.reconciliation.ui.feature.tax.einvoice.detail.TaxEinvoiceUiState
import com.pos.tax.reconciliation.ui.theme.PosSpacing

/**
 * Thẻ "Tệp hóa đơn": nút tải PDF và XML qua máy chủ. Chỉ dựng khi máy chủ báo `files_available`; nút mờ khi mất mạng
 * hoặc đang tải một tệp.
 */
@Composable
fun EinvoiceFilesCard(uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier = Modifier) {
    if (!uiState.showFiles) return
    AppSectionCard(title = stringResource(R.string.m11_einv_files), icon = Icons.Default.Description, modifier = modifier, tonal = true) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(PosSpacing.s)) {
            FileButton(EinvoiceFileKind.PDF, uiState, onEvent, Modifier.weight(1f))
            FileButton(EinvoiceFileKind.XML, uiState, onEvent, Modifier.weight(1f))
        }
        if (!uiState.isOnline) {
            Text(stringResource(R.string.m11_einv_why_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FileButton(kind: EinvoiceFileKind, uiState: TaxEinvoiceUiState, onEvent: (TaxEinvoiceUiEvent) -> Unit, modifier: Modifier) {
    val busy = uiState.downloadingKind == kind
    val label = when (kind) {
        EinvoiceFileKind.PDF -> if (busy) R.string.m11_einv_file_busy else R.string.m11_einv_file_pdf
        EinvoiceFileKind.XML -> if (busy) R.string.m11_einv_file_busy else R.string.m11_einv_file_xml
    }
    AppOutlinedButton(
        text = stringResource(label),
        onClick = { onEvent(TaxEinvoiceUiEvent.OnDownloadFile(kind)) },
        enabled = uiState.downloadEnabled,
        leadingIcon = if (kind == EinvoiceFileKind.PDF) Icons.Default.PictureAsPdf else Icons.Default.Description,
        legibleDisabled = true,
        modifier = modifier.testTag("einv_file_${kind.code}")
    )
}
