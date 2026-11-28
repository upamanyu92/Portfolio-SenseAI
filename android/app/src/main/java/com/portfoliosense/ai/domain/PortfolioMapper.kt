package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.AnalysisResult
import com.portfoliosense.ai.data.Holding
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Port of `analysisToState()` / `DEFAULT_STATE` from app/static/app.js. Deliberate difference:
 * when holdings carry values, allocation and the asset-class mix come from those values instead
 * of the web's equal-split placeholder and static sample mix.
 */
object PortfolioMapper {

    const val MAX_HOLDINGS = 50
    const val MAX_TICKERS = 6

    val DefaultState = DashboardState(
        sentimentScore = 78,
        allocation = listOf(Slice("IT", 25), Slice("Pharma", 18), Slice("Energy", 15), Slice("Others", 42)),
        transparency = listOf(Slice("Equity", 52), Slice("Debt", 28), Slice("Hybrid", 12), Slice("REIT", 8)),
        pulse = Pulse(bullish = 60, neutral = 30, bearish = 10),
        confidenceScore = 85,
        confidenceBasis = "Sample data — upload a statement to get an AI analysis.",
        suggestion = "Consider Rebalancing IT Weight",
        portfolioDiagnosis = null,
        logicBreakdown = "",
        dataVerifiers = emptyList(),
        riskFlags = emptyList(),
        recommendations = listOf(
            Recommendation("TCS", TradeAction.BUY, "Sector Trend", price = "₹186.70"),
            Recommendation("RELIANCE", TradeAction.SELL, "Overvalued", price = "₹169.00"),
            Recommendation("INFY", TradeAction.BUY, "Sector Trend", price = "₹123.70"),
            Recommendation("REDI", TradeAction.SELL, "Overvalued", price = "₹153.50"),
        ),
        holdings = listOf(
            Holding(name = "INFY", instrumentType = "stock", quantity = 25.0, investedValue = 2650.0, currentValue = 3100.0),
            Holding(name = "Axis Small Cap Fund", instrumentType = "mutual_fund", quantity = 81.773, investedValue = 7500.0, currentValue = 9026.1),
        ),
        isIllustrative = true,
    )

    fun toState(result: AnalysisResult): DashboardState {
        val score = result.sentimentScore.coerceIn(0, 100)
        val confidence = result.confidenceScore.coerceIn(0, 100)
        val holdings = result.holdings.take(MAX_HOLDINGS)

        val fallbackTickers = holdings
            .map { it.name.trim().split(Regex("\\s+")).firstOrNull().orEmpty() }
            .map { it.uppercase().replace(Regex("[^A-Z0-9]"), "") }
            .filter { it.isNotEmpty() }
        val tickers = result.tickers.ifEmpty { fallbackTickers }.take(MAX_TICKERS)

        val bullish = (score * 0.8).roundToInt()
        val bearish = max(0, ((100 - score) * 0.25).roundToInt())
        val neutral = max(0, 100 - bullish - bearish)

        // Prefer real LLM top_actions; fall back to ticker-based generation.
        val recommendations = if (result.topActions.isNotEmpty()) {
            result.topActions.map {
                Recommendation(
                    ticker = it.ticker,
                    action = TradeAction.from(it.action),
                    reason = it.reason,
                    priority = Priority.from(it.priority),
                )
            }
        } else {
            tickers.mapIndexed { i, t ->
                val action = if (score >= 55) {
                    if (i % 3 == 1) TradeAction.SELL else TradeAction.BUY
                } else {
                    if (i % 3 != 1) TradeAction.SELL else TradeAction.BUY
                }
                Recommendation(t, action, if (i % 2 == 0) "Sector Trend" else "Overvalued")
            }
        }

        // Real, value-weighted allocation when the statement carries values; otherwise the web
        // dashboard's placeholder (equal split across the AI tickers).
        val insights = PortfolioInsights.of(holdings)
        val allocation = if (insights.hasValues) {
            insights.byHolding.toSlices(maxSlices = 5)
        } else {
            val sectorLabels = if (tickers.isNotEmpty()) {
                tickers.take(4).map { it.take(6) }
            } else {
                DefaultState.allocation.map { it.label }
            }
            sectorLabels.zip(distributePercent(sectorLabels.size)) { l, p -> Slice(l, p) }
        }

        return DashboardState(
            sentimentScore = score,
            allocation = allocation,
            transparency = if (insights.hasValues) insights.byAssetClass.toSlices() else DefaultState.transparency,
            pulse = Pulse(bullish, neutral, bearish),
            confidenceScore = confidence,
            confidenceBasis = analysisBasis(result),
            suggestion = result.suggestedMove.ifBlank { DefaultState.suggestion },
            portfolioDiagnosis = result.portfolioDiagnosis?.takeIf { it.isNotBlank() },
            logicBreakdown = result.logicBreakdown,
            dataVerifiers = result.dataVerifier,
            riskFlags = rankRiskFlags(result.riskFlags),
            recommendations = recommendations.ifEmpty { DefaultState.recommendations },
            holdings = holdings.ifEmpty { DefaultState.holdings },
            isIllustrative = false,
            isBaseline = result.provider == PROVIDER_FALLBACK,
        )
    }

    const val PROVIDER_FALLBACK = "fallback"

    /** What the analysis was actually based on; the backend never fetches news or market data. */
    fun analysisBasis(result: AnalysisResult): String {
        if (result.provider == PROVIDER_FALLBACK) {
            return "Offline estimate from ticker symbols found in your statements. No AI model, news or market data was used."
        }
        val n = result.holdings.size
        val source = if (n > 0) "$n holding${if (n == 1) "" else "s"} parsed from your statements" else "the text of your statements"
        val model = if (result.provider == "ollama") "a local AI model (Ollama)" else "a cloud AI model"
        return "Based only on $source, analysed by $model. No live news or market prices."
    }

    /** Splits 100 into [n] near-equal integer parts; remainder goes to the first part. */
    fun distributePercent(n: Int): List<Int> {
        if (n <= 0) return emptyList()
        val base = 100 / n
        return List(n) { i -> if (i == 0) base + (100 - base * n) else base }
    }

    /** Heuristic shared with the web UI: the first flag is usually the most severe. */
    fun rankRiskFlags(flags: List<String>): List<RiskFlag> = flags.mapIndexed { i, f ->
        RiskFlag(
            f,
            when (i) {
                0 -> Severity.HIGH
                1 -> Severity.MEDIUM
                else -> Severity.LOW
            },
        )
    }
}
