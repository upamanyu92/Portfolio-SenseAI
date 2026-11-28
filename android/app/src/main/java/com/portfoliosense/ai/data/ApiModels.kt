package com.portfoliosense.ai.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Mirrors app/schemas.py. Field names follow the backend's snake_case JSON.
 * Keep in sync with `AnalysisResult`, `Holding`, `TopAction`, `UploadResponse`
 * and `JobStatusResponse`.
 */

@Serializable
data class Holding(
    val name: String,
    @SerialName("instrument_type") val instrumentType: String = "stock",
    val quantity: Double = 0.0,
    val isin: String? = null,
    val category: String? = null,
    @SerialName("invested_value") val investedValue: Double? = null,
    @SerialName("current_value") val currentValue: Double? = null,
    val source: String? = null,
)

@Serializable
data class TopAction(
    val ticker: String,
    val action: String,
    val reason: String = "",
    val priority: String? = null,
)

@Serializable
data class AnalysisResult(
    val provider: String = "fallback",
    val tickers: List<String> = emptyList(),
    @SerialName("sentiment_score") val sentimentScore: Int = 50,
    @SerialName("confidence_score") val confidenceScore: Int = 70,
    @SerialName("logic_breakdown") val logicBreakdown: String = "",
    @SerialName("data_verifier") val dataVerifier: List<String> = emptyList(),
    @SerialName("suggested_move") val suggestedMove: String = "",
    val holdings: List<Holding> = emptyList(),
    @SerialName("portfolio_diagnosis") val portfolioDiagnosis: String? = null,
    @SerialName("risk_flags") val riskFlags: List<String> = emptyList(),
    @SerialName("top_actions") val topActions: List<TopAction> = emptyList(),
)

@Serializable
data class UploadResponse(
    @SerialName("job_id") val jobId: String,
    val status: String,
    @SerialName("file_count") val fileCount: Int? = null,
    val filenames: List<String> = emptyList(),
)

@Serializable
data class JobStatusResponse(
    @SerialName("job_id") val jobId: String,
    val status: String,
    val result: AnalysisResult? = null,
    val error: String? = null,
)

@Serializable
internal data class HealthResponse(val status: String = "ok")

/** Error body FastAPI returns for HTTPException. */
@Serializable
internal data class ApiErrorBody(val detail: String? = null)
