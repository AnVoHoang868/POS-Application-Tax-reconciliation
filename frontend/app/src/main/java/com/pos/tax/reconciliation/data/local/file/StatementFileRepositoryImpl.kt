package com.pos.tax.reconciliation.data.local.file

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.pos.tax.reconciliation.domain.model.reconciliation.FileCheckError
import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import com.pos.tax.reconciliation.domain.model.reconciliation.StagedStatementFile
import com.pos.tax.reconciliation.domain.model.reconciliation.StatementFileRules
import com.pos.tax.reconciliation.domain.repository.StatementFileRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bản sao tạm của tệp sao kê nằm ở bộ nhớ đệm riêng của ứng dụng (không nằm trong đường dẫn của FileProvider nên không
 * chia sẻ ra ngoài). Không xin quyền bộ nhớ: nguồn là Uri do Storage Access Framework hoặc ứng dụng chia sẻ cấp.
 * Không ghi tên tệp hay nội dung vào log.
 */
@Singleton
class StatementFileRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : StatementFileRepository {

    private val _pending = MutableStateFlow<PendingStatementShare?>(null)
    override val pendingShare: StateFlow<PendingStatementShare?> = _pending.asStateFlow()

    private val ownAuthority: String get() = "${context.packageName}.fileprovider"

    private fun dir(): File = File(context.cacheDir, DIR_NAME).also { it.mkdirs() }

    override suspend fun stage(source: String): StageResult = withContext<StageResult>(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(source) }.getOrNull()
            ?: return@withContext StageResult.Rejected(FileCheckError.UNREADABLE, null)
        if (!StatementFileRules.isAcceptableSource(uri.scheme, uri.authority, ownAuthority)) {
            return@withContext StageResult.Rejected(FileCheckError.UNREADABLE, null)
        }
        val (queriedName, queriedSize) = queryMeta(uri)
        val name = queriedName ?: uri.lastPathSegment
        StatementFileRules.check(name, queriedSize)?.let { return@withContext StageResult.Rejected(it, name) }
        val format = StatementFileRules.formatOf(name)
            ?: return@withContext StageResult.Rejected(FileCheckError.TYPE, name)
        val target = File(dir(), "${UUID.randomUUID()}.${format.extension}")
        try {
            val copied = copyCapped(uri, target)
            when {
                copied < 0 -> { target.delete(); StageResult.Rejected(FileCheckError.UNREADABLE, name) }
                copied == 0L -> { target.delete(); StageResult.Rejected(FileCheckError.EMPTY, name) }
                copied > StatementFileRules.MAX_BYTES -> { target.delete(); StageResult.Rejected(FileCheckError.SIZE, name) }
                else -> StageResult.Staged(StagedStatementFile(target.absolutePath, name.orEmpty(), copied, format))
            }
        } catch (e: IOException) {
            target.delete()
            StageResult.Rejected(FileCheckError.UNREADABLE, name)
        } catch (e: SecurityException) {
            target.delete()
            StageResult.Rejected(FileCheckError.UNREADABLE, name)
        }
    }

    override suspend fun receiveShared(sources: List<String>) {
        val first = sources.firstOrNull() ?: return
        // Tệp chờ cũ chưa dùng bị thay bằng tệp mới.
        _pending.value?.file?.let { delete(it.path) }
        val share = when (val result = stage(first)) {
            is StageResult.Staged -> PendingStatementShare(result.file, null, result.file.displayName, sources.size > 1)
            is StageResult.Rejected -> PendingStatementShare(null, result.error, result.displayName, sources.size > 1)
        }
        _pending.value = share
    }

    override fun consumePendingShare(): PendingStatementShare? {
        val share = _pending.value
        _pending.value = null
        return share
    }

    override fun discardPendingShare() {
        val share = _pending.value
        _pending.value = null
        share?.file?.let { delete(it.path) }
    }

    override fun exists(path: String): Boolean = isOwned(path) && File(path).isFile

    override fun delete(path: String) {
        if (isOwned(path)) runCatching { File(path).delete() }
    }

    override suspend fun clearAll() {
        _pending.value = null
        withContext(Dispatchers.IO) { deleteAllFiles(File(context.cacheDir, DIR_NAME)) }
    }

    /** Chỉ thao tác trên tệp nằm trong thư mục tạm của chính ứng dụng (đường dẫn lấy từ SavedStateHandle không đáng tin tuyệt đối). */
    private fun isOwned(path: String): Boolean = runCatching {
        File(path).canonicalPath.startsWith(File(context.cacheDir, DIR_NAME).canonicalPath + File.separator)
    }.getOrDefault(false)

    private fun queryMeta(uri: Uri): Pair<String?, Long?> {
        var name: String? = null
        var size: Long? = null
        try {
            val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        } catch (e: Exception) {
            // Nguồn không hỗ trợ truy vấn: dùng tên cuối đường dẫn và kiểm dung lượng khi sao chép.
        }
        return name to size
    }

    /** Sao chép tối đa MAX_BYTES + 1 byte; trả -1 nếu không mở được nguồn, số byte đã chép nếu xong. */
    private fun copyCapped(uri: Uri, target: File): Long {
        val input = context.contentResolver.openInputStream(uri) ?: return -1L
        var total = 0L
        input.use { src ->
            target.outputStream().use { out ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = src.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > StatementFileRules.MAX_BYTES) break
                    out.write(buffer, 0, read)
                }
            }
        }
        return total
    }

    private fun deleteAllFiles(directory: File) {
        directory.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
    }

    private companion object {
        const val DIR_NAME = "recon_import"
        const val BUFFER_SIZE = 16 * 1024
    }
}
