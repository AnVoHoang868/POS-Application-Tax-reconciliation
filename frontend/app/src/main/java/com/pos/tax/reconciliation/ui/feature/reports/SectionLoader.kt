package com.pos.tax.reconciliation.ui.feature.reports

import com.pos.tax.reconciliation.core.result.AppResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Loads [ReportSection]s of one ViewModel's state. A load marks the section as loading (keeping old data), then stores
 * the result; a failure with data on screen only calls [onReloadFailed] (a snackbar), a failure without data becomes the
 * section's blocking error. A new load of the same [key] cancels the previous one.
 */
class SectionLoader<S>(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<S>,
    private val onReloadFailed: () -> Unit
) {
    private val jobs = mutableMapOf<Any, Job>()

    fun <T : Any> load(
        key: Any,
        get: (S) -> ReportSection<T>,
        set: (S, ReportSection<T>) -> S,
        fetch: suspend (S) -> AppResult<T>
    ) {
        jobs[key]?.cancel()
        val request = state.value
        state.update { s -> set(s, get(s).copy(isLoading = true, error = null)) }
        jobs[key] = scope.launch {
            when (val result = fetch(request)) {
                is AppResult.Success -> state.update { s -> set(s, ReportSection(result.data)) }
                is AppResult.Failure -> {
                    val hadData = get(state.value).data != null
                    state.update { s -> set(s, get(s).copy(isLoading = false, error = if (hadData) null else result.error.toReportError())) }
                    if (hadData) onReloadFailed()
                }
                AppResult.Loading -> Unit
            }
        }
    }

    fun cancel(vararg keys: Any) = keys.forEach { jobs.remove(it)?.cancel() }
}
