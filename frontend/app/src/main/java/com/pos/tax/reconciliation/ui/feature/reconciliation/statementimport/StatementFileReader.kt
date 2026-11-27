package com.pos.tax.reconciliation.ui.feature.reconciliation.statementimport

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementLimits
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A statement file read into memory (never written to disk). [bytes] is null when it is too large or unreadable. */
class PickedStatement(val name: String, val size: Long, val bytes: ByteArray?)

/** Reads the file chosen with the system file picker. A file over the 5 MB limit is reported by size without being read. */
object StatementFileReader {

    suspend fun read(context: Context, uri: Uri): PickedStatement = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name = ""
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0).orEmpty()
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        if (name.isEmpty()) name = uri.lastPathSegment.orEmpty()
        if (size > StatementLimits.MAX_FILE_BYTES) return@withContext PickedStatement(name, size, null)
        val bytes = runCatching { resolver.openInputStream(uri)?.use { readLimited(it, StatementLimits.MAX_FILE_BYTES) } }.getOrNull()
        when {
            bytes == null -> PickedStatement(name, size, null)
            bytes.size > StatementLimits.MAX_FILE_BYTES -> PickedStatement(name, bytes.size.toLong(), null)
            else -> PickedStatement(name, bytes.size.toLong(), bytes)
        }
    }

    /** Reads at most [max] + 1 bytes, so the caller can tell "too large" without loading a huge file. */
    fun readLimited(input: InputStream, max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        var total = 0L
        while (total <= max) {
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), max + 1 - total).toInt())
            if (n < 0) break
            out.write(buffer, 0, n)
            total += n
        }
        return out.toByteArray()
    }

    private const val BUFFER_SIZE = 8 * 1024
}
