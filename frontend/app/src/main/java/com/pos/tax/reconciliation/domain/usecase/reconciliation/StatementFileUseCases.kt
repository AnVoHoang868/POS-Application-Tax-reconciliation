package com.pos.tax.reconciliation.domain.usecase.reconciliation

import com.pos.tax.reconciliation.domain.model.reconciliation.PendingStatementShare
import com.pos.tax.reconciliation.domain.model.reconciliation.StageResult
import com.pos.tax.reconciliation.domain.repository.StatementFileRepository
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Sao chép tệp người dùng vừa chọn (SAF) vào bộ nhớ tạm riêng. */
class StageStatementFileUseCase @Inject constructor(private val repository: StatementFileRepository) {
    suspend operator fun invoke(source: String): StageResult = repository.stage(source)
}

/** Nhận tệp chia sẻ từ ứng dụng khác (gọi từ MainActivity). */
class ReceiveSharedStatementUseCase @Inject constructor(private val repository: StatementFileRepository) {
    suspend operator fun invoke(sources: List<String>) = repository.receiveShared(sources)
}

/** Hộp chờ tệp chia sẻ. */
class ObservePendingStatementShareUseCase @Inject constructor(private val repository: StatementFileRepository) {
    operator fun invoke(): StateFlow<PendingStatementShare?> = repository.pendingShare
}

class ConsumePendingStatementShareUseCase @Inject constructor(private val repository: StatementFileRepository) {
    operator fun invoke(): PendingStatementShare? = repository.consumePendingShare()
}

class DiscardPendingStatementShareUseCase @Inject constructor(private val repository: StatementFileRepository) {
    operator fun invoke() = repository.discardPendingShare()
}

class StatementFileExistsUseCase @Inject constructor(private val repository: StatementFileRepository) {
    operator fun invoke(path: String): Boolean = repository.exists(path)
}

/** Xóa một bản sao tạm. */
class DiscardStatementFileUseCase @Inject constructor(private val repository: StatementFileRepository) {
    operator fun invoke(path: String) = repository.delete(path)
}
