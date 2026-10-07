package com.pos.tax.reconciliation.ui.feature.products.form

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject

/**
 * Chuẩn bị ảnh sản phẩm trước khi tải lên: giảm kích thước (cạnh dài tối đa 1600 px), xoay đúng chiều
 * theo EXIF, nén JPEG. Máy chủ giới hạn dung lượng ảnh nên không gửi ảnh gốc từ camera.
 */
class ProductImageProcessor @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File get() = File(context.cacheDir, "images").apply { mkdirs() }

    /** Tạo tệp trống trong cache và Uri cấp cho ứng dụng camera ghi ảnh vào. */
    fun newCaptureUri(): Uri {
        val file = File(dir, "capture_${UUID.randomUUID()}.jpg")
        return FileProvider.getUriForFile(context, authority(), file)
    }

    suspend fun prepare(uri: Uri): File? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE * 2) sample *= 2
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return@runCatching null

            val rotation = resolver.openInputStream(uri)?.use { exifRotation(it) } ?: 0
            val scale = MAX_EDGE.toFloat() / maxOf(decoded.width, decoded.height)
            val matrix = Matrix().apply {
                if (scale < 1f) postScale(scale, scale)
                if (rotation != 0) postRotate(rotation.toFloat())
            }
            val finalBitmap = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)

            val out = File(dir, "upload_${UUID.randomUUID()}.jpg")
            FileOutputStream(out).use { finalBitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            if (finalBitmap !== decoded) decoded.recycle()
            finalBitmap.recycle()
            out
        }.getOrNull()
    }

    private fun exifRotation(stream: java.io.InputStream): Int =
        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private fun authority() = "${context.packageName}.fileprovider"

    private companion object {
        const val MAX_EDGE = 1600
    }
}
