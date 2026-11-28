package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding
import kotlinx.serialization.Serializable

/** A labelled share of a 100% whole. Colors are assigned by the UI from the theme's chart palette. */
data class Slice(val label: String, val percent: Int)

data class Pulse(val bullish: Int, val neutral: Int, val bearish: Int)

enum class TradeAction {
    BUY, SELL, HOLD;

    companion object {
        fun from(raw: String?): TradeAction = when (raw?.trim()?.uppercase()) {
            "BUY" -> BUY
            "SELL" -> SELL
            else -> HOLD
        }
    }
}

enum class Priority {
    HIGH, MEDIUM, LOW;

    val label: String get() = name.lowercase()

    companion object {
        fun from(raw: String?): Priority = when (raw?.trim()?.lowercase()) {
            "high" -> HIGH
            "low" -> LOW
            else -> MEDIUM
        }
    }
}

enum class Severity { HIGH, MEDIUM, LOW }

data class RiskFlag(val text: String, val severity: Severity)

data class Recommendation(
    val ticker: String,
    val action: TradeAction,
    val reason: String,
    val priority: Priority = Priority.MEDIUM,
    val price: String? = null,
)

enum class HealthStatus(val label: String) {
    OPTIMIZED("OPTIMIZED"),
    MODERATE("MODERATE"),
    NEEDS_ATTENTION("NEEDS ATTENTION");

    companion object {
        fun fromScore(score: Int): HealthStatus = when {
            score >= 70 -> OPTIMIZED
            score >= 40 -> MODERATE
            else -> NEEDS_ATTENTION
        }
    }
}

/** Everything the dashboard renders. Derived on-device from the backend's domain payload. */
data class DashboardState(
    val healthScore: Int,
    val allocation: List<Slice>,
    val transparency: List<Slice>,
    val pulse: Pulse,
    val confidenceScore: Int,
    val confidenceBasis: String,
    val suggestion: String,
    val portfolioDiagnosis: String?,
    val logicBreakdown: String,
    val dataVerifiers: List<String>,
    val riskFlags: List<RiskFlag>,
    val recommendations: List<Recommendation>,
    val holdings: List<Holding>,
    /** True while showing sample data, before any statement has been analyzed. */
    val isIllustrative: Boolean,
) {
    val healthStatus: HealthStatus get() = HealthStatus.fromScore(healthScore)

    /** On-device analytics over [holdings]; computed once per state. */
    val insights: PortfolioInsights by lazy { PortfolioInsights.of(holdings) }
}

/** Lifecycle of an uploaded statement batch, mirroring the backend/ARQ job statuses. */
@Serializable
enum class JobPhase(val label: String) {
    QUEUED("Queued"),
    IN_PROGRESS("Parsing"),
    COMPLETE("Ready"),
    FAILED("Failed");

    val isActive: Boolean get() = this == QUEUED || this == IN_PROGRESS
}

@Serializable
data class ActivityItem(
    val id: String,
    val filename: String,
    val phase: JobPhase,
    val jobId: String? = null,
    val timestampMillis: Long = 0L,
) {
    /** Short file-type badge, e.g. "PDF", "XLSX". */
    val badge: String
        get() = filename.substringAfterLast('.', "").uppercase().take(4).ifEmpty { "FILE" }
}
