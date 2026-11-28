package com.portfoliosense.ai.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One completed analysis, kept locally to show how the portfolio evolves. */
@Serializable
data class PortfolioSnapshot(
    val timestampMillis: Long,
    val invested: Double,
    val current: Double,
    /** AI sentiment at the time. Stored under its original key so existing saved data still loads. */
    @SerialName("healthScore") val sentimentScore: Int,
    val holdings: Int,
    val provider: String = "",
)

data class PortfolioTrend(
    val latest: PortfolioSnapshot,
    val previous: PortfolioSnapshot,
    /** Current values of the most recent snapshots (oldest first) for a sparkline. */
    val points: List<Double>,
) {
    val valueChange: Double get() = latest.current - previous.current
    val valueChangePercent: Double? get() = if (previous.current > 0) valueChange / previous.current * 100 else null
    val sentimentChange: Int get() = latest.sentimentScore - previous.sentimentScore

    /** Offline-fallback scores are fixed baselines, so a change involving one means nothing. */
    val sentimentComparable: Boolean
        get() = latest.provider != PortfolioMapper.PROVIDER_FALLBACK && previous.provider != PortfolioMapper.PROVIDER_FALLBACK

    companion object {
        const val MAX_SNAPSHOTS = 60
        const val SPARK_POINTS = 12

        /** Null until there are two snapshots with a known portfolio value. */
        fun of(snapshots: List<PortfolioSnapshot>): PortfolioTrend? {
            val valued = snapshots.sortedBy { it.timestampMillis }.filter { it.current > 0 }
            if (valued.size < 2) return null
            return PortfolioTrend(valued.last(), valued[valued.size - 2], valued.takeLast(SPARK_POINTS).map { it.current })
        }
    }
}
