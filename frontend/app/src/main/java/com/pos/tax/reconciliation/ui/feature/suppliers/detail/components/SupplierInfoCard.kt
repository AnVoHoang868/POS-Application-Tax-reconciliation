package com.pos.tax.reconciliation.ui.feature.suppliers.detail.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Phone
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.core.util.IsoDate
import com.pos.tax.reconciliation.domain.model.supplier.Supplier
import com.pos.tax.reconciliation.ui.common.AppInfoRow
import com.pos.tax.reconciliation.ui.common.AppSectionCard

@Composable
internal fun SupplierInfoCard(supplier: Supplier, modifier: Modifier = Modifier) {
    val empty = stringResource(R.string.m3_info_empty)
    AppSectionCard(
        title = stringResource(R.string.m3_supplier_section_info),
        icon = Icons.Default.Contacts,
        modifier = modifier
    ) {
        AppInfoRow(Icons.Default.Phone, stringResource(R.string.m3_supplier_info_phone), supplier.phone.orEmpty(), placeholder = empty)
        AppInfoRow(Icons.Default.Email, stringResource(R.string.m3_supplier_info_email), supplier.email.orEmpty(), placeholder = empty)
        AppInfoRow(Icons.Default.Home, stringResource(R.string.m3_supplier_info_address), supplier.address.orEmpty(), placeholder = empty)
        AppInfoRow(Icons.Default.Description, stringResource(R.string.m3_supplier_info_note), supplier.note.orEmpty(), placeholder = empty)
        AppInfoRow(
            Icons.Default.CalendarMonth,
            stringResource(R.string.m3_supplier_info_created),
            IsoDate.formatDate(supplier.createdAt),
            placeholder = empty
        )
    }
}
