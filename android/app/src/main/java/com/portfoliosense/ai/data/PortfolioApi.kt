package com.portfoliosense.ai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** A statement the user picked, held in memory (never written to disk). */
class StatementFile(
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
) {
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
}

class ApiException(message: String, val httpCode: Int? = null) : IOException(message)

/** Backend operations the app depends on; [PortfolioApi] is the HTTP implementation. */
interface PortfolioBackend {
    suspend fun analyze(baseUrl: String, files: List<StatementFile>): UploadResponse
    suspend fun jobStatus(baseUrl: String, jobId: String): JobStatusResponse

    /** Returns the backend's reported status (e.g. "ok"); throws on network or HTTP errors. */
    suspend fun health(baseUrl: String): String
}

/**
 * Thin client for the FastAPI backend:
 *  - POST /analyze      multipart field "files" (one or more)
 *  - GET  /jobs/{jobId} ARQ status or final analysis payload
 */
class PortfolioApi(
    private val client: OkHttpClient = defaultClient(),
    private val json: Json = DefaultJson,
) : PortfolioBackend {

    override suspend fun analyze(baseUrl: String, files: List<StatementFile>): UploadResponse =
        withContext(Dispatchers.IO) {
            require(files.isNotEmpty()) { "No files selected" }
            val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                files.forEach { f ->
                    addFormDataPart(
                        "files",
                        f.name,
                        f.bytes.toRequestBody(f.mimeType.toMediaTypeOrNull()),
                    )
                }
            }.build()
            val request = Request.Builder().url(endpoint(baseUrl, "analyze")).post(body).build()
            execute(request) { json.decodeFromString(UploadResponse.serializer(), it) }
        }

    override suspend fun jobStatus(baseUrl: String, jobId: String): JobStatusResponse =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(endpoint(baseUrl, "jobs", jobId)).get().build()
            execute(request) { json.decodeFromString(JobStatusResponse.serializer(), it) }
        }

    override suspend fun health(baseUrl: String): String =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(endpoint(baseUrl, "health")).get().build()
            execute(request) { body ->
                runCatching { json.decodeFromString(HealthResponse.serializer(), body).status }.getOrNull() ?: "ok"
            }
        }

    private fun <T> execute(request: Request, decode: (String) -> T): T =
        client.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    json.decodeFromString(ApiErrorBody.serializer(), text).detail
                }.getOrNull()
                throw ApiException(detail ?: response.message.ifBlank { "HTTP ${response.code}" }, response.code)
            }
            decode(text)
        }

    companion object {
        /** Extensions accepted by the backend (ALLOWED_EXTENSIONS in app/main.py). */
        val ALLOWED_EXTENSIONS = setOf("pdf", "xlsx", "docx")

        val PICKER_MIME_TYPES = arrayOf(
            "application/pdf",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        )

        val DefaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            // Generous: a sleeping free Render instance takes about a minute to wake up.
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .build()

        /** Builds `{base}/{segments}` with proper encoding; rejects malformed base URLs. */
        fun endpoint(baseUrl: String, vararg segments: String): okhttp3.HttpUrl {
            val base = baseUrl.trim().trimEnd('/').toHttpUrlOrNull()
                ?: throw ApiException("Invalid server URL: $baseUrl")
            return base.newBuilder().apply { segments.forEach { addPathSegment(it) } }.build()
        }
    }
}
