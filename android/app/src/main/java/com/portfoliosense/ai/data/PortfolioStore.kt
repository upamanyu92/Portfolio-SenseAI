package com.portfoliosense.ai.data

import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.PortfolioSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Everything the app keeps between launches. Statement files themselves are never stored. */
@Serializable
data class PersistedPortfolio(
    val version: Int = CURRENT_VERSION,
    val lastResult: AnalysisResult? = null,
    val lastAnalyzedAtMillis: Long? = null,
    val activity: List<ActivityItem> = emptyList(),
    val snapshots: List<PortfolioSnapshot> = emptyList(),
) {
    val isEmpty: Boolean get() = lastResult == null && activity.isEmpty() && snapshots.isEmpty()

    companion object {
        const val CURRENT_VERSION = 1
    }
}

interface PortfolioStore {
    /** Null when nothing is stored or the stored data can't be read. */
    fun load(): PersistedPortfolio?
    fun save(data: PersistedPortfolio)
    fun clear()
}

/**
 * JSON file in app-private storage. Writes go to a temp file that is atomically moved into
 * place, so a crash mid-write never leaves a half-written portfolio.
 */
class JsonFilePortfolioStore(
    private val file: File,
    private val json: Json = PortfolioApi.DefaultJson,
) : PortfolioStore {

    override fun load(): PersistedPortfolio? {
        if (!file.isFile) return null
        return runCatching { json.decodeFromString(PersistedPortfolio.serializer(), file.readText()) }
            .getOrNull()
            ?.takeIf { it.version <= PersistedPortfolio.CURRENT_VERSION }
    }

    override fun save(data: PersistedPortfolio) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(PersistedPortfolio.serializer(), data))
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun clear() {
        file.delete()
        File(file.parentFile, "${file.name}.tmp").delete()
    }
}
