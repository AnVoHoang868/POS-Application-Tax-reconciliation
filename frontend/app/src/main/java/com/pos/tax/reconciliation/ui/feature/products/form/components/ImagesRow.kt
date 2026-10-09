package com.pos.tax.reconciliation.ui.feature.products.form.components

import com.pos.tax.reconciliation.ui.common.AppDropdownMenu
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.pos.tax.reconciliation.R
import com.pos.tax.reconciliation.ui.feature.products.form.MAX_PRODUCT_IMAGES
import com.pos.tax.reconciliation.ui.feature.products.form.ProductFormUiEvent
import com.pos.tax.reconciliation.ui.feature.products.form.ProductFormUiState
import kotlinx.coroutines.launch

@Composable
internal fun ImagesRow(
    uiState: ProductFormUiState,
    onEvent: (ProductFormUiEvent) -> Unit,
    newCaptureUri: () -> Uri
) {
    var menuOpen by remember { mutableStateOf(false) }
    var pendingCapture by rememberSaveable { mutableStateOf<Uri?>(null) }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingCapture
        pendingCapture = null
        if (ok && uri != null) onEvent(ProductFormUiEvent.OnImagePicked(uri))
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onEvent(ProductFormUiEvent.OnImagePicked(uri))
    }
    // Manifest có khai báo CAMERA nên phải được cấp quyền trước khi mở ứng dụng camera chụp ảnh.
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = newCaptureUri()
            pendingCapture = uri
            takePicture.launch(uri)
        }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(uiState.images, key = { it.key }) { image ->
            Box(Modifier.size(96.dp)) {
                AsyncImage(
                    model = image.model,
                    contentDescription = stringResource(R.string.m2_image_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                )
                if (image.isPrimary) {
                    Text(
                        stringResource(R.string.m2_image_primary),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                }
                IconButton(
                    onClick = { onEvent(ProductFormUiEvent.OnRemoveImage(image)) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp)
                        .padding(2.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                ) {
                    Icon(Icons.Default.Close, stringResource(R.string.m2_image_delete), modifier = Modifier.size(16.dp))
                }
            }
        }
        if (uiState.images.size < MAX_PRODUCT_IMAGES) {
            item {
                Box {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .size(96.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.05f))
                            .clickable(enabled = !uiState.isUploadingImage) { menuOpen = true }
                    ) {
                        if (uiState.isUploadingImage) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.AddAPhoto, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                stringResource(R.string.m2_image_add),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                    AppDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.m2_image_take_photo)) },
                            leadingIcon = { Icon(Icons.Default.PhotoCamera, null) },
                            onClick = {
                                menuOpen = false
                                cameraPermission.launch(Manifest.permission.CAMERA)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.m2_image_pick_gallery)) },
                            leadingIcon = { Icon(Icons.Default.PhotoLibrary, null) },
                            onClick = {
                                menuOpen = false
                                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                        )
                    }
                }
            }
        }
    }
}
