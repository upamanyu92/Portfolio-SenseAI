package com.portfoliosense.ai.data

import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.JobPhase
import com.portfoliosense.ai.domain.PortfolioSnapshot
import com.portfoliosense.ai.domain.PortfolioSummary
import com.portfoliosense.ai.domain.PortfolioTrend
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/** The durable part of the app state. */
data class PortfolioData(
    val lastResult: AnalysisResult? = null,
    val lastAnalyzedAtMillis: Long? = null,
    /** Most recent first. */
    val activity: List<ActivityItem> = emptyList(),
    /** Oldest first. */
    val snapshots: List<PortfolioSnapshot> = emptyList(),
) {
    fun toPersisted() = PersistedPortfolio(
        lastResult = lastResult,
        lastAnalyzedAtMillis = lastAnalyzedAtMillis,
        activity = activity,
        snapshots = snapshots,
    )
}

/**
 * Owns the upload → poll → persist lifecycle, independent of Android so it can be unit-tested
 * with virtual time. State survives process death through [PortfolioStore]; jobs that were
 * mid-analysis when the app died resume polling on [restore].
 */
class AnalysisCoordinator(
    private val backend: PortfolioBackend,
    private val store: PortfolioStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
    private val maxPollAttempts: Int = MAX_POLL_ATTEMPTS,
) {
    private val _data = MutableStateFlow(PortfolioData())
    val data: StateFlow<PortfolioData> = _data.asStateFlow()

    private val _progress = MutableStateFlow<String?>(null)
    /** Non-null while any upload or analysis is running. */
    val progress: StateFlow<String?> = _progress.asStateFlow()

    private val _canReanalyze = MutableStateFlow(false)
    /** True once statements are held in memory for "Analyze & Suggest". */
    val canReanalyze: StateFlow<Boolean> = _canReanalyze.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private val ready = CompletableDeferred<Unit>()
    private val activeJobs = AtomicInteger(0)
    private var tracking = SupervisorJob(scope.coroutineContext[Job])
    private var lastFiles: List<StatementFile> = emptyList()

    /** Loads saved state, starts persisting changes and resumes interrupted jobs. Call once. */
    suspend fun restore(baseUrl: String) {
        val saved = runCatching { withContext(ioDispatcher) { store.load() } }.getOrNull() ?: PersistedPortfolio()
        _data.value = PortfolioData(
            lastResult = saved.lastResult,
            lastAnalyzedAtMillis = saved.lastAnalyzedAtMillis,
            // An upload that never got a job id can't be resumed.
            activity = saved.activity.map { if (it.phase.isActive && it.jobId == null) it.copy(phase = JobPhase.FAILED) else it },
            snapshots = saved.snapshots,
        )
        scope.launch {
            data.drop(1).collect { d ->
                runCatching {
                    withContext(ioDispatcher) {
                        val p = d.toPersisted()
                        if (p.isEmpty) store.clear() else store.save(p)
                    }
                }
            }
        }
        ready.complete(Unit)
        _data.value.activity.filter { it.phase.isActive && it.jobId != null }.forEach { item ->
            scope.launch(tracking) { withProgress("Resuming analysis…") { poll(baseUrl, item.jobId!!, item.id, item.filename) } }
        }
    }

    fun upload(baseUrl: String, files: List<StatementFile>) {
        if (files.isEmpty()) return
        lastFiles = files
        _canReanalyze.value = true
        val label = if (files.size == 1) files.first().name else "Batch (${files.size} files): ${files.joinToString { it.name }}"
        scope.launch(tracking) {
            ready.await()
            val id = newId()
            _data.update {
                it.copy(activity = (listOf(ActivityItem(id, label, JobPhase.QUEUED, timestampMillis = clock())) + it.activity).take(MAX_ACTIVITY))
            }
            withProgress("Uploading…") {
                val upload = try {
                    backend.analyze(baseUrl, files)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    setPhase(id, JobPhase.FAILED)
                    _messages.send("Upload failed: ${e.message ?: "check your connection and server URL."}")
                    return@withProgress
                }
                setPhase(id, JobPhase.IN_PROGRESS, upload.jobId)
                _progress.value = "Analyzing your portfolio…"
                poll(baseUrl, upload.jobId, id, label)
            }
        }
    }

    fun reanalyze(baseUrl: String) {
        if (lastFiles.isEmpty()) {
            _messages.trySend("Upload at least one portfolio statement first.")
        } else {
            upload(baseUrl, lastFiles)
        }
    }

    /** Stops tracking jobs, forgets in-memory statements and deletes everything stored. */
    suspend fun clear() {
        tracking.cancelChildren()
        tracking = SupervisorJob(scope.coroutineContext[Job])
        activeJobs.set(0)
        _progress.value = null
        lastFiles = emptyList()
        _canReanalyze.value = false
        _data.value = PortfolioData()
        runCatching { withContext(ioDispatcher) { store.clear() } }
    }

    private suspend fun withProgress(message: String, block: suspend () -> Unit) {
        activeJobs.incrementAndGet()
        _progress.value = message
        try {
            block()
        } finally {
            if (activeJobs.decrementAndGet() <= 0) {
                activeJobs.set(0)
                _progress.value = null
            }
        }
    }

    private suspend fun poll(baseUrl: String, jobId: String, activityId: String, label: String) {
        var networkErrors = 0
        repeat(maxPollAttempts) {
            delay(pollIntervalMs)
            val status = try {
                backend.jobStatus(baseUrl, jobId).also { networkErrors = 0 }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Tolerate brief connectivity drops; give up after a few in a row.
                if (++networkErrors >= MAX_CONSECUTIVE_ERRORS) {
                    setPhase(activityId, JobPhase.FAILED)
                    _messages.send("Lost connection while analyzing $label.")
                    return
                }
                null
            } ?: return@repeat

            val result = status.result
            when {
                status.status == "complete" && result != null -> {
                    complete(activityId, result)
                    return
                }
                status.status in TERMINAL_FAILURES -> {
                    setPhase(activityId, JobPhase.FAILED)
                    val reason = status.error ?: if (status.status == "not_found") "the job expired or is unknown" else null
                    _messages.send("Analysis failed${reason?.let { ": $it" } ?: "."}")
                    return
                }
                // queued / deferred / in_progress → keep polling
            }
        }
        setPhase(activityId, JobPhase.FAILED)
        _messages.send("Analysis timed out. Please try again.")
    }

    private fun complete(activityId: String, result: AnalysisResult) {
        val now = clock()
        val summary = PortfolioSummary.of(result.holdings)
        val snapshot = PortfolioSnapshot(now, summary.invested, summary.current, result.sentimentScore, summary.count, result.provider)
        _data.update { d ->
            d.copy(
                lastResult = result,
                lastAnalyzedAtMillis = now,
                activity = d.activity.map { if (it.id == activityId) it.copy(phase = JobPhase.COMPLETE) else it },
                snapshots = (d.snapshots + snapshot).takeLast(PortfolioTrend.MAX_SNAPSHOTS),
            )
        }
    }

    private fun setPhase(id: String, phase: JobPhase, jobId: String? = null) = _data.update { d ->
        d.copy(activity = d.activity.map { if (it.id == id) it.copy(phase = phase, jobId = jobId ?: it.jobId) else it })
    }

    companion object {
        const val POLL_INTERVAL_MS = 2_000L
        const val MAX_POLL_ATTEMPTS = 60
        const val MAX_ACTIVITY = 8
        const val MAX_CONSECUTIVE_ERRORS = 3
        private val TERMINAL_FAILURES = setOf("failed", "error", "not_found")
    }
}
