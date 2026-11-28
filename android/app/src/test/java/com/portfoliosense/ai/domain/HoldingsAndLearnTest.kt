package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding
import org.junit.Assert.assertEquals
import org.junit.Test

class HoldingsAndLearnTest {

    private val holdings = listOf(
        Holding("Zeta Corp", "stock", 10.0, isin = "INE000A01", category = "IT", investedValue = 1000.0, currentValue = 1500.0),
        Holding("Alpha Gold ETF", "stock", 2.0, isin = "INF111B02", category = "Gold", investedValue = 2000.0, currentValue = 1800.0),
        Holding("Mid Fund", "mutual_fund", 30.5, category = "Mid Cap", investedValue = 500.0, currentValue = 700.0),
    )

    @Test
    fun summary_totalsAndCounts() {
        val s = PortfolioSummary.of(holdings)
        assertEquals(3500.0, s.invested, 0.001)
        assertEquals(4000.0, s.current, 0.001)
        assertEquals(500.0, s.pnl, 0.001)
        assertEquals(500.0 / 3500.0 * 100, s.pnlPercent, 0.001)
        assertEquals(2, s.stocks)
        assertEquals(1, s.mutualFunds)
    }

    @Test
    fun query_filtersSearchesAndSorts() {
        assertEquals(listOf("Alpha Gold ETF", "Mid Fund", "Zeta Corp"), HoldingsQuery().apply(holdings).map { it.name })
        assertEquals(listOf("Mid Fund"), HoldingsQuery(filter = HoldingsFilter.MUTUAL_FUNDS).apply(holdings).map { it.name })
        assertEquals(listOf("Alpha Gold ETF"), HoldingsQuery(search = "inf111").apply(holdings).map { it.name })
        assertEquals(listOf("Mid Fund"), HoldingsQuery(search = "mid cap").apply(holdings).map { it.name })
        assertEquals(
            listOf("Zeta Corp", "Mid Fund", "Alpha Gold ETF"),
            HoldingsQuery(sort = HoldingsSort.PNL_DESC).apply(holdings).map { it.name },
        )
        assertEquals(
            listOf("Zeta Corp", "Mid Fund", "Alpha Gold ETF"),
            HoldingsQuery(sort = HoldingsSort.PNL_PCT_DESC).apply(holdings).map { it.name },
        )
        assertEquals(
            listOf("Mid Fund", "Zeta Corp", "Alpha Gold ETF"),
            HoldingsQuery(sort = HoldingsSort.QUANTITY_DESC).apply(holdings).map { it.name },
        )
    }

    @Test
    fun relevantTopics_matchWebHeuristics() {
        // MF → sip/elss/etf; loss → pnl/rebalancing; gold name → gold; <5 holdings → diversification; capped at 5.
        assertEquals(
            listOf("sip", "elss", "etf", "pnl", "rebalancing"),
            LearnContent.relevantTopics(holdings, emptyList(), 80),
        )
        val stocksOnly = listOf(Holding("NTPC Ltd", "stock", 1.0, investedValue = 10.0, currentValue = 12.0))
        assertEquals(listOf("diversification", "psu"), LearnContent.relevantTopics(stocksOnly, listOf("Sector concentration"), 80))
        assertEquals(listOf("diversification", "pnl", "rebalancing"), LearnContent.relevantTopics(emptyList(), emptyList(), 80))
        LearnContent.relevantTopics(holdings, emptyList(), 10).forEach { assert(LearnContent.topic(it) != null) }
        // Stocks with an unrealised loss get the tax-loss harvesting lesson.
        val losingStock = listOf(Holding("NTPC Ltd", "stock", 1.0, investedValue = 12.0, currentValue = 10.0))
        assertEquals(listOf("pnl", "rebalancing", "harvest", "psu", "diversification"), LearnContent.relevantTopics(losingStock, emptyList(), 80))
    }

    @Test
    fun formatting() {
        assertEquals("₹1,23,456.78", Format.inr(123456.78))
        assertEquals("-₹500", Format.inr(-500.0))
        assertEquals("₹12,34,56,789.1", Format.inr(123456789.1))
        assertEquals("₹999", Format.inr(999.0))
        assertEquals("₹0", Format.inr(0.0))
        assertEquals("₹1,000.01", Format.inr(1000.005))
        assertEquals("–", Format.inr(null))
        assertEquals("25", Format.quantity(25.0))
        assertEquals("81.773", Format.quantity(81.773))
        assertEquals("30.5", Format.quantity(30.5))
        assertEquals("+12.50%", Format.percent(12.5))
        assertEquals("-3.00%", Format.percent(-3.0))
        assertEquals("just now", Format.relativeMinutes(10_000))
        assertEquals("1 min ago", Format.relativeMinutes(61_000))
        assertEquals("5 mins ago", Format.relativeMinutes(300_000))
        assertEquals("Ollama", Format.providerLabel("ollama"))
        assertEquals("Offline (no AI)", Format.providerLabel("fallback"))
        assertEquals("₹11.62 L", Format.inrCompact(1_161_695.0))
        assertEquals("₹1.25 Cr", Format.inrCompact(12_500_000.0))
        assertEquals("₹1,000", Format.inrCompact(999.6))
        assertEquals("–", Format.inrCompact(null))
        assertEquals("–", Format.providerLabel(null))
    }
}
