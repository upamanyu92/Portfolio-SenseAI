package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.AnalysisResult
import com.portfoliosense.ai.data.Holding
import com.portfoliosense.ai.data.TopAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PortfolioMapperTest {

    private fun result(
        score: Int = 60,
        tickers: List<String> = emptyList(),
        holdings: List<Holding> = emptyList(),
        topActions: List<TopAction> = emptyList(),
        riskFlags: List<String> = emptyList(),
        suggested: String = "Trim IT",
    ) = AnalysisResult(
        provider = "fallback",
        tickers = tickers,
        sentimentScore = score,
        confidenceScore = 72,
        logicBreakdown = "why",
        dataVerifier = listOf("checked"),
        suggestedMove = suggested,
        holdings = holdings,
        riskFlags = riskFlags,
        topActions = topActions,
    )

    @Test
    fun distributePercent_sumsTo100_withRemainderOnFirst() {
        assertEquals(emptyList<Int>(), PortfolioMapper.distributePercent(0))
        assertEquals(listOf(100), PortfolioMapper.distributePercent(1))
        assertEquals(listOf(34, 33, 33), PortfolioMapper.distributePercent(3))
        assertEquals(listOf(25, 25, 25, 25), PortfolioMapper.distributePercent(4))
        (1..9).forEach { assertEquals(100, PortfolioMapper.distributePercent(it).sum()) }
    }

    @Test
    fun pulse_isDerivedFromSentimentLikeWeb() {
        val s = PortfolioMapper.toState(result(score = 60))
        assertEquals(Pulse(bullish = 48, neutral = 42, bearish = 10), s.pulse)
        assertEquals(100, s.pulse.bullish + s.pulse.neutral + s.pulse.bearish)
    }

    @Test
    fun topActions_arePreferredOverGeneratedRecommendations() {
        val s = PortfolioMapper.toState(
            result(
                tickers = listOf("TCS", "INFY"),
                topActions = listOf(TopAction("HDFC", "sell", "Overweight", "HIGH"), TopAction("ITC", "weird", "", null)),
            ),
        )
        assertEquals(2, s.recommendations.size)
        assertEquals(Recommendation("HDFC", TradeAction.SELL, "Overweight", Priority.HIGH), s.recommendations[0])
        assertEquals(TradeAction.HOLD, s.recommendations[1].action)
        assertEquals(Priority.MEDIUM, s.recommendations[1].priority)
    }

    @Test
    fun generatedRecommendations_followScoreRule() {
        val bullish = PortfolioMapper.toState(result(score = 70, tickers = listOf("A", "B", "C", "D")))
        assertEquals(
            listOf(TradeAction.BUY, TradeAction.SELL, TradeAction.BUY, TradeAction.BUY),
            bullish.recommendations.map { it.action },
        )
        assertEquals(listOf("Sector Trend", "Overvalued", "Sector Trend", "Overvalued"), bullish.recommendations.map { it.reason })

        val bearish = PortfolioMapper.toState(result(score = 40, tickers = listOf("A", "B", "C")))
        assertEquals(listOf(TradeAction.SELL, TradeAction.BUY, TradeAction.SELL), bearish.recommendations.map { it.action })
    }

    @Test
    fun tickers_fallBackToHoldingNames_andDriveAllocation() {
        val holdings = listOf(
            Holding("Infosys Ltd", "stock", 10.0),
            Holding("axis-bank ltd", "stock", 5.0),
            Holding("  ", "stock", 1.0),
            Holding("Parag Parikh Flexi Cap", "mutual_fund", 3.0),
        )
        val s = PortfolioMapper.toState(result(holdings = holdings))
        assertEquals(listOf("INFOSY", "AXISBA", "PARAG"), s.allocation.map { it.label })
        assertEquals(100, s.allocation.sumOf { it.percent })
        assertEquals(listOf("INFOSYS", "AXISBANK", "PARAG"), s.recommendations.map { it.ticker })
        assertEquals(holdings, s.holdings)
    }

    @Test
    fun emptyResult_fallsBackToDefaults() {
        val s = PortfolioMapper.toState(result(suggested = " "))
        assertEquals(PortfolioMapper.DefaultState.allocation.map { it.label }, s.allocation.map { it.label })
        assertEquals(PortfolioMapper.DefaultState.recommendations, s.recommendations)
        assertEquals(PortfolioMapper.DefaultState.holdings, s.holdings)
        assertEquals(PortfolioMapper.DefaultState.suggestion, s.suggestion)
        assertFalse(s.isIllustrative)
        assertNull(s.portfolioDiagnosis)
    }

    @Test
    fun riskFlags_rankedBySeverityByPosition() {
        val s = PortfolioMapper.toState(result(riskFlags = listOf("a", "b", "c", "d")))
        assertEquals(listOf(Severity.HIGH, Severity.MEDIUM, Severity.LOW, Severity.LOW), s.riskFlags.map { it.severity })
    }

    @Test
    fun holdingsAreCappedAt50_andTickersAt6() {
        val many = (1..80).map { Holding("H$it", "stock", 1.0) }
        val s = PortfolioMapper.toState(result(holdings = many))
        assertEquals(50, s.holdings.size)
        assertEquals(6, s.recommendations.size)
        assertEquals(4, s.allocation.size)
    }

    @Test
    fun allocationAndAssetMix_useHoldingValuesWhenAvailable() {
        val holdings = listOf(
            Holding("Parag Parikh Flexi Cap", "mutual_fund", 10.0, investedValue = 500.0, currentValue = 600.0),
            Holding("HDFC Corporate Bond Fund", "mutual_fund", 10.0, investedValue = 300.0, currentValue = 300.0),
            Holding("GOLDBEES", "stock", 10.0, investedValue = 90.0, currentValue = 100.0),
        )
        val s = PortfolioMapper.toState(result(tickers = listOf("X", "Y"), holdings = holdings))
        assertEquals(
            listOf(Slice("Parag Parikh Flexi Cap", 60), Slice("HDFC Corporate Bond Fund", 30), Slice("GOLDBEES", 10)),
            s.allocation,
        )
        assertEquals(listOf(Slice("Equity", 60), Slice("Debt", 30), Slice("Gold", 10)), s.transparency)
        assertEquals(1000.0, s.insights.totalValue, 0.0)
    }

    @Test
    fun sentimentBands() {
        assertEquals(SentimentBand.BULLISH, SentimentBand.of(60))
        assertEquals(SentimentBand.NEUTRAL, SentimentBand.of(59))
        assertEquals(SentimentBand.NEUTRAL, SentimentBand.of(41))
        assertEquals(SentimentBand.BEARISH, SentimentBand.of(40))
        assertEquals(SentimentBand.BASELINE, SentimentBand.of(90, isBaseline = true))
        assertTrue(PortfolioMapper.DefaultState.isIllustrative)
    }

    @Test
    fun fallbackProviderIsMarkedAsBaseline() {
        val fallback = PortfolioMapper.toState(result().copy(provider = "fallback", sentimentScore = 55))
        assertTrue(fallback.isBaseline)
        assertEquals(SentimentBand.BASELINE, fallback.sentimentBand)
        assertFalse(PortfolioMapper.toState(result().copy(provider = "cloud")).isBaseline)
    }

    @Test
    fun analysisBasis_describesRealInputsAndNeverClaimsNews() {
        val withHoldings = result(holdings = listOf(Holding("INFY", "stock", 1.0), Holding("TCS", "stock", 1.0)))
        assertEquals(
            "Based only on 2 holdings parsed from your statements, analysed by a cloud AI model. No live news or market prices.",
            PortfolioMapper.toState(withHoldings.copy(provider = "cloud")).confidenceBasis,
        )
        assertEquals(
            "Based only on the text of your statements, analysed by a local AI model (Ollama). No live news or market prices.",
            PortfolioMapper.toState(result().copy(provider = "ollama")).confidenceBasis,
        )
        assertTrue(PortfolioMapper.toState(result()).confidenceBasis.startsWith("Offline estimate"))
        val all = listOf(PortfolioMapper.DefaultState.confidenceBasis, PortfolioMapper.analysisBasis(withHoldings))
        assertTrue(all.none { "250" in it || "news sources" in it })
    }
}
