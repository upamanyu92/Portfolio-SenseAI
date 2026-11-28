package com.portfoliosense.ai.data

class InMemoryPortfolioStore(var stored: PersistedPortfolio? = null) : PortfolioStore {
    var saves = 0
        private set

    override fun load() = stored
    override fun save(data: PersistedPortfolio) {
        stored = data
        saves++
    }
    override fun clear() {
        stored = null
    }
}

/** Scripted backend: each poll consumes the next queued response (or throws a queued exception). */
class FakeBackend : PortfolioBackend {
    var uploadError: Exception? = null
    val responses = ArrayDeque<Any>()
    var analyzeCalls = 0
        private set
    var pollCalls = 0
        private set

    override suspend fun analyze(baseUrl: String, files: List<StatementFile>): UploadResponse {
        analyzeCalls++
        uploadError?.let { throw it }
        return UploadResponse(jobId = "job-$analyzeCalls", status = "queued", fileCount = files.size)
    }

    override suspend fun jobStatus(baseUrl: String, jobId: String): JobStatusResponse {
        pollCalls++
        return when (val next = responses.removeFirstOrNull()) {
            null -> JobStatusResponse(jobId, "in_progress")
            is Exception -> throw next
            is JobStatusResponse -> next.copy(jobId = jobId)
            else -> error("Unexpected $next")
        }
    }

    override suspend fun health(baseUrl: String) = "ok"
}
