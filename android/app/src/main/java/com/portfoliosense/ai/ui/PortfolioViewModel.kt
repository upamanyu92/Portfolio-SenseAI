package com.portfoliosense.ai.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.portfoliosense.ai.BuildConfig
import com.portfoliosense.ai.data.AnalysisResult
import com.portfoliosense.ai.data.PortfolioApi
import com.portfoliosense.ai.data.StatementFile
import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.DashboardState
import com.portfoliosense.ai.domain.HoldingsFilter
import com.portfoliosense.ai.domain.HoldingsQuery
import com.portfoliosense.ai.domain.HoldingsSort
import com.portfoliosense.ai.domain.JobPhase
import com.portfoliosense.ai.domain.PortfolioMapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class AppUiState(
    val dashboard: DashboardState = PortfolioMapper.DefaultState,
    /** Raw payload of the most recent successful job, if any. */
    val lastResult: AnalysisResult? = null,
    /** Most recent first, capped at [PortfolioViewModel.MAX_ACTIVITY]. */
    val activity: List<ActivityItem> = emptyList(),
    /** Non-null while an upload or analysis is running; drives the progress banner. */
    val progressMessage: String? = null,
    val lastAnalyzedAtMillis: Long? = null,
    val holdingsQuery: HoldingsQuery = HoldingsQuery(),
    val baseUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val hasLastUpload: Boolean = false,
) {
    val hasAnalysis: Boolean get() = lastResult != null
}

class PortfolioViewModel(application: Application) : AndroidViewModel(application) {

    private val api = PortfolioApi()
    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        AppUiState(baseUrl = prefs.getString(KEY_BASE_URL, null) ?: BuildConfig.DEFAULT_API_BASE_URL),
    )
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    /** One-shot user-facing messages (shown as snackbars). */
    val messages = _messages.receiveAsFlow()

    /** Kept in memory only so "Analyze & Suggest" can re-run the last batch. */
    private var lastUploaded: List<StatementFile> = emptyList()
    private var activeJobs = 0

    // ── Upload & analysis ───────────────────────────────────────────

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val (files, rejected) = withContext(Dispatchers.IO) { readFiles(uris) }
            if (rejected.isNotEmpty()) {
                _messages.send("Skipped unsupported or unreadable file(s): ${rejected.joinToString()}")
            }
            if (files.isNotEmpty()) upload(files)
        }
    }

    fun reanalyze() {
        if (lastUploaded.isEmpty()) {
            viewModelScope.launch { _messages.send("Upload at least one portfolio statement first.") }
            return
        }
        upload(lastUploaded)
    }

    private fun upload(files: List<StatementFile>) {
        lastUploaded = files
        _state.update { it.copy(hasLastUpload = true) }
        val label = if (files.size == 1) {
            files.first().name
        } else {
            "Batch (${files.size} files): ${files.joinToString { it.name }}"
        }
        val activityId = addActivity(label)
        val baseUrl = _state.value.baseUrl

        viewModelScope.launch {
            beginWork("Uploading…")
            try {
                val upload = api.analyze(baseUrl, files)
                updateActivity(activityId, JobPhase.IN_PROGRESS, upload.jobId)
                setProgress("Analyzing your portfolio…")
                poll(baseUrl, upload.jobId, activityId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateActivity(activityId, JobPhase.FAILED)
                _messages.send("Upload failed: ${e.message ?: "please check your connection and server URL."}")
            } finally {
                endWork()
            }
        }
    }

    private suspend fun poll(baseUrl: String, jobId: String, activityId: String) {
        repeat(MAX_POLL_ATTEMPTS) {
            delay(POLL_INTERVAL_MS)
            val status = api.jobStatus(baseUrl, jobId)
            val result = status.result
            when {
                status.status == "complete" && result != null -> {
                    updateActivity(activityId, JobPhase.COMPLETE)
                    _state.update {
                        it.copy(
                            lastResult = result,
                            dashboard = PortfolioMapper.toState(result),
                            lastAnalyzedAtMillis = System.currentTimeMillis(),
                        )
                    }
                    return
                }
                status.status == "failed" || status.status == "error" -> {
                    updateActivity(activityId, JobPhase.FAILED)
                    _messages.send("Analysis failed${status.error?.let { ": $it" } ?: "."}")
                    return
                }
                // queued / deferred / in_progress / not_found → keep polling
            }
        }
        updateActivity(activityId, JobPhase.FAILED)
        _messages.send("Analysis timed out. Please try again.")
    }

    private fun readFiles(uris: List<Uri>): Pair<List<StatementFile>, List<String>> {
        val resolver = getApplication<Application>().contentResolver
        val ok = mutableListOf<StatementFile>()
        val rejected = mutableListOf<String>()
        for (uri in uris) {
            val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment ?: "statement"
            val ext = name.substringAfterLast('.', "").lowercase()
            if (ext !in PortfolioApi.ALLOWED_EXTENSIONS) {
                rejected += name
                continue
            }
            val bytes = runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    val data = input.readBytes()
                    if (data.size > MAX_FILE_BYTES) null else data
                }
            }.getOrNull()
            if (bytes == null) {
                rejected += name
                continue
            }
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            ok += StatementFile(name, mime, bytes)
        }
        return ok to rejected
    }

    // ── Holdings controls ───────────────────────────────────────────

    fun setHoldingsFilter(filter: HoldingsFilter) =
        _state.update { it.copy(holdingsQuery = it.holdingsQuery.copy(filter = filter)) }

    fun setHoldingsSort(sort: HoldingsSort) =
        _state.update { it.copy(holdingsQuery = it.holdingsQuery.copy(sort = sort)) }

    fun setHoldingsSearch(query: String) =
        _state.update { it.copy(holdingsQuery = it.holdingsQuery.copy(search = query)) }

    // ── Settings ────────────────────────────────────────────────────

    /** Returns false (and keeps the old value) when [url] isn't a valid http(s) URL. */
    fun setBaseUrl(url: String): Boolean {
        val cleaned = url.trim().trimEnd('/')
        val valid = runCatching { PortfolioApi.endpoint(cleaned) }.isSuccess &&
            (cleaned.startsWith("http://") || cleaned.startsWith("https://"))
        if (!valid) return false
        prefs.edit { putString(KEY_BASE_URL, cleaned) }
        _state.update { it.copy(baseUrl = cleaned) }
        return true
    }

    fun resetBaseUrl() {
        prefs.edit { remove(KEY_BASE_URL) }
        _state.update { it.copy(baseUrl = BuildConfig.DEFAULT_API_BASE_URL) }
    }

    // ── Internal state helpers ──────────────────────────────────────

    private fun addActivity(filename: String): String {
        val id = UUID.randomUUID().toString()
        _state.update {
            it.copy(activity = (listOf(ActivityItem(id, filename, JobPhase.QUEUED)) + it.activity).take(MAX_ACTIVITY))
        }
        return id
    }

    private fun updateActivity(id: String, phase: JobPhase, jobId: String? = null) = _state.update { s ->
        s.copy(activity = s.activity.map { if (it.id == id) it.copy(phase = phase, jobId = jobId ?: it.jobId) else it })
    }

    private fun beginWork(message: String) {
        activeJobs++
        setProgress(message)
    }

    private fun setProgress(message: String) = _state.update { it.copy(progressMessage = message) }

    private fun endWork() {
        activeJobs = (activeJobs - 1).coerceAtLeast(0)
        if (activeJobs == 0) _state.update { it.copy(progressMessage = null) }
    }

    companion object {
        const val POLL_INTERVAL_MS = 2_000L
        const val MAX_POLL_ATTEMPTS = 60
        const val MAX_ACTIVITY = 8
        private const val MAX_FILE_BYTES = 25 * 1024 * 1024
        private const val PREFS = "portfolio_sense_settings"
        private const val KEY_BASE_URL = "api_base_url"
    }
}
