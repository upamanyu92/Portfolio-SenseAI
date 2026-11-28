package com.portfoliosense.ai.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.portfoliosense.ai.BuildConfig
import com.portfoliosense.ai.data.AnalysisCoordinator
import com.portfoliosense.ai.data.AnalysisResult
import com.portfoliosense.ai.data.JsonFilePortfolioStore
import com.portfoliosense.ai.data.PortfolioApi
import com.portfoliosense.ai.data.StatementFile
import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.DashboardState
import com.portfoliosense.ai.domain.HoldingsCsv
import com.portfoliosense.ai.domain.HoldingsFilter
import com.portfoliosense.ai.domain.HoldingsQuery
import com.portfoliosense.ai.domain.HoldingsSort
import com.portfoliosense.ai.domain.PortfolioMapper
import com.portfoliosense.ai.domain.PortfolioReport
import com.portfoliosense.ai.domain.PortfolioSnapshot
import com.portfoliosense.ai.domain.PortfolioTrend
import com.portfoliosense.ai.domain.Rebalancer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** User preferences, persisted in SharedPreferences. */
data class AppSettings(
    val baseUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val hideAmounts: Boolean = false,
    val secureScreen: Boolean = false,
    val rebalanceTarget: Rebalancer.Target = Rebalancer.Target.Default,
)

sealed interface ConnectionStatus {
    data object Unknown : ConnectionStatus
    data object Checking : ConnectionStatus
    data class Ok(val status: String) : ConnectionStatus
    data class Failed(val reason: String) : ConnectionStatus
}

data class AppUiState(
    val dashboard: DashboardState = PortfolioMapper.DefaultState,
    /** Raw payload of the most recent successful job, if any. */
    val lastResult: AnalysisResult? = null,
    /** Most recent first, capped at [AnalysisCoordinator.MAX_ACTIVITY]. */
    val activity: List<ActivityItem> = emptyList(),
    /** Oldest first. */
    val snapshots: List<PortfolioSnapshot> = emptyList(),
    /** Non-null while an upload or analysis is running; drives the progress banner. */
    val progressMessage: String? = null,
    val lastAnalyzedAtMillis: Long? = null,
    val holdingsQuery: HoldingsQuery = HoldingsQuery(),
    val settings: AppSettings = AppSettings(),
    val connection: ConnectionStatus = ConnectionStatus.Unknown,
    val hasLastUpload: Boolean = false,
) {
    val hasAnalysis: Boolean get() = lastResult != null
    val baseUrl: String get() = settings.baseUrl
    val trend: PortfolioTrend? get() = PortfolioTrend.of(snapshots)
}

private data class LocalUi(
    val holdingsQuery: HoldingsQuery = HoldingsQuery(),
    val connection: ConnectionStatus = ConnectionStatus.Unknown,
)

class PortfolioViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val settings = MutableStateFlow(loadSettings())
    private val local = MutableStateFlow(LocalUi())
    private val coordinator = AnalysisCoordinator(
        backend = PortfolioApi(),
        store = JsonFilePortfolioStore(File(application.filesDir, STORE_FILE)),
        scope = viewModelScope,
    )
    private val api = PortfolioApi()
    private val _messages = Channel<String>(Channel.BUFFERED)

    /** One-shot user-facing messages (shown as snackbars). */
    val messages: Flow<String> = merge(coordinator.messages, _messages.receiveAsFlow())

    val state: StateFlow<AppUiState> = combine(
        coordinator.data,
        coordinator.progress,
        coordinator.canReanalyze,
        settings,
        local,
    ) { data, progress, canReanalyze, settings, local ->
        AppUiState(
            dashboard = data.lastResult?.let(PortfolioMapper::toState) ?: PortfolioMapper.DefaultState,
            lastResult = data.lastResult,
            activity = data.activity,
            snapshots = data.snapshots,
            progressMessage = progress,
            lastAnalyzedAtMillis = data.lastAnalyzedAtMillis,
            holdingsQuery = local.holdingsQuery,
            settings = settings,
            connection = local.connection,
            hasLastUpload = canReanalyze,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState(settings = settings.value))

    init {
        viewModelScope.launch { coordinator.restore(settings.value.baseUrl) }
    }

    // ── Upload & analysis ───────────────────────────────────────────

    fun onFilesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val (files, rejected) = withContext(Dispatchers.IO) { readFiles(uris) }
            if (rejected.isNotEmpty()) {
                _messages.send("Skipped unsupported or unreadable file(s): ${rejected.joinToString()}")
            }
            if (files.isNotEmpty()) coordinator.upload(settings.value.baseUrl, files)
        }
    }

    fun reanalyze() = coordinator.reanalyze(settings.value.baseUrl)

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
            ok += StatementFile(name, resolver.getType(uri) ?: "application/octet-stream", bytes)
        }
        return ok to rejected
    }

    // ── Holdings controls ───────────────────────────────────────────

    fun setHoldingsFilter(filter: HoldingsFilter) =
        local.update { it.copy(holdingsQuery = it.holdingsQuery.copy(filter = filter)) }

    fun setHoldingsSort(sort: HoldingsSort) =
        local.update { it.copy(holdingsQuery = it.holdingsQuery.copy(sort = sort)) }

    fun setHoldingsSearch(query: String) =
        local.update { it.copy(holdingsQuery = it.holdingsQuery.copy(search = query)) }

    // ── Export & share ──────────────────────────────────────────────

    /** Writes the holdings as CSV to a document the user created via the system picker. */
    fun exportCsv(uri: Uri) {
        val holdings = state.value.dashboard.holdings
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use {
                        it.write(HoldingsCsv.build(holdings).toByteArray(Charsets.UTF_8))
                    } ?: error("Couldn't open file")
                }.isSuccess
            }
            _messages.send(if (ok) "Exported ${holdings.size} holdings" else "Export failed")
        }
    }

    /** Share-sheet text; amounts are omitted while "Hide amounts" is on. */
    fun shareText(): String = state.value.let {
        PortfolioReport.text(it.dashboard, System.currentTimeMillis(), includeAmounts = !it.settings.hideAmounts)
    }

    // ── Settings ────────────────────────────────────────────────────

    /** Returns false (and keeps the old value) when [url] isn't a valid http(s) URL. */
    fun setBaseUrl(url: String): Boolean {
        val cleaned = url.trim().trimEnd('/')
        val valid = (cleaned.startsWith("http://") || cleaned.startsWith("https://")) &&
            runCatching { PortfolioApi.endpoint(cleaned) }.isSuccess
        if (!valid) return false
        prefs.edit { putString(KEY_BASE_URL, cleaned) }
        settings.update { it.copy(baseUrl = cleaned) }
        local.update { it.copy(connection = ConnectionStatus.Unknown) }
        return true
    }

    fun resetBaseUrl() {
        prefs.edit { remove(KEY_BASE_URL) }
        settings.update { it.copy(baseUrl = BuildConfig.DEFAULT_API_BASE_URL) }
        local.update { it.copy(connection = ConnectionStatus.Unknown) }
    }

    fun testConnection() {
        local.update { it.copy(connection = ConnectionStatus.Checking) }
        viewModelScope.launch {
            val status = try {
                ConnectionStatus.Ok(api.health(settings.value.baseUrl))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ConnectionStatus.Failed(e.message ?: e.javaClass.simpleName)
            }
            local.update { it.copy(connection = status) }
        }
    }

    fun setHideAmounts(hide: Boolean) {
        prefs.edit { putBoolean(KEY_HIDE_AMOUNTS, hide) }
        settings.update { it.copy(hideAmounts = hide) }
    }

    fun setSecureScreen(secure: Boolean) {
        prefs.edit { putBoolean(KEY_SECURE_SCREEN, secure) }
        settings.update { it.copy(secureScreen = secure) }
    }

    fun setRebalanceTarget(target: Rebalancer.Target) {
        prefs.edit {
            putInt(KEY_TARGET_EQUITY, target.equity)
            putInt(KEY_TARGET_DEBT, target.debt)
        }
        settings.update { it.copy(rebalanceTarget = target) }
    }

    fun clearSavedData() {
        viewModelScope.launch {
            coordinator.clear()
            _messages.send("Saved portfolio data cleared from this device")
        }
    }

    private fun loadSettings(): AppSettings {
        val target = runCatching {
            Rebalancer.Target(
                prefs.getInt(KEY_TARGET_EQUITY, Rebalancer.Target.Default.equity),
                prefs.getInt(KEY_TARGET_DEBT, Rebalancer.Target.Default.debt),
            )
        }.getOrDefault(Rebalancer.Target.Default)
        return AppSettings(
            baseUrl = prefs.getString(KEY_BASE_URL, null) ?: BuildConfig.DEFAULT_API_BASE_URL,
            hideAmounts = prefs.getBoolean(KEY_HIDE_AMOUNTS, false),
            secureScreen = prefs.getBoolean(KEY_SECURE_SCREEN, false),
            rebalanceTarget = target,
        )
    }

    companion object {
        private const val MAX_FILE_BYTES = 25 * 1024 * 1024
        private const val STORE_FILE = "portfolio.json"
        private const val PREFS = "portfolio_sense_settings"
        private const val KEY_BASE_URL = "api_base_url"
        private const val KEY_HIDE_AMOUNTS = "hide_amounts"
        private const val KEY_SECURE_SCREEN = "secure_screen"
        private const val KEY_TARGET_EQUITY = "target_equity"
        private const val KEY_TARGET_DEBT = "target_debt"
    }
}
