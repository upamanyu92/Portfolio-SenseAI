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

/**
 * How to read the AI's `sentiment_score` (its outlook on the holdings, 0–100). This is not a
 * portfolio-health metric. [BASELINE] marks the offline fallback, where the score is a fixed
 * default rather than an assessment.
 */
enum class SentimentBand(val label: String) {
    BULLISH("BULLISH"),
    NEUTRAL("NEUTRAL"),
    BEARISH("BEARISH"),
    BASELINE("BASELINE");

    companion object {
        fun of(score: Int, isBaseline: Boolean = false): SentimentBand = when {
            isBaseline -> BASELINE
            score >= 60 -> BULLISH
            score > 40 -> NEUTRAL
            else -> BEARISH
        }
    }
}

/** Everything the dashboard renders. Derived on-device from the backend's domain payload. */
data class DashboardState(
    /** The AI's sentiment_score (0–100), shown on the dial. */
    val sentimentScore: Int,
    val allocation: List<Slice>,
    val transparency: List<Slice>,
    val pulse: Pulse,
    val confidenceScore: Int,
    /** Plain statement of what the analysis was based on (never news or market data). */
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
    /** True when the backend's offline fallback answered: the score is a fixed baseline. */
    val isBaseline: Boolean = false,
) {
    val sentimentBand: SentimentBand get() = SentimentBand.of(sentimentScore, isBaseline)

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
