package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.Holding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class InsightsTest {

    private fun h(name: String, current: Double, invested: Double = current, category: String? = null, type: String = TYPE_STOCK) =
        Holding(name, type, 1.0, category = category, investedValue = invested, currentValue = current)

    @Test
    fun classifier_detectsGoldDebtAndEquity() {
        fun cls(name: String, category: String? = null) = AssetClassifier.classify(Holding(name, TYPE_MUTUAL_FUND, 1.0, category = category))
        assertEquals(AssetClass.GOLD, cls("Nippon India ETF Gold BeES"))
        assertEquals(AssetClass.GOLD, cls("GOLDBEES"))
        assertEquals(AssetClass.GOLD, cls("SGB Feb 2032"))
        assertEquals(AssetClass.DEBT, cls("HDFC Corporate Bond Fund"))
        assertEquals(AssetClass.DEBT, cls("ICICI Prudential Liquid Fund"))
        assertEquals(AssetClass.DEBT, cls("SBI Conservative Hybrid Fund"))
        assertEquals(AssetClass.DEBT, cls("Some Fund", category = "Debt - Short Duration"))
        assertEquals(AssetClass.EQUITY, cls("Parag Parikh Flexi Cap Fund"))
        assertEquals(AssetClass.EQUITY, cls("Goldiam International"))
        assertEquals(AssetClass.EQUITY, cls("ICICI Balanced Advantage Fund", category = "Hybrid"))
    }

    @Test
    fun percentages_alwaysSumTo100() {
        assertEquals(listOf(34, 33, 33), percentages(listOf(1.0, 1.0, 1.0)))
        assertEquals(listOf(50, 25, 25), percentages(listOf(2.0, 1.0, 1.0)))
        assertEquals(listOf(0, 0), percentages(listOf(0.0, 0.0)))
        val rnd = Random(7)
        repeat(200) {
            val values = List(rnd.nextInt(1, 12)) { rnd.nextDouble(0.01, 1000.0) }
            assertEquals(100, percentages(values).sum())
        }
    }

    @Test
    fun toSlices_groupsTailIntoOthers() {
        val entries = (1..7).map { AllocationEntry("H$it", (8 - it).toDouble(), 0.0) }
        val slices = entries.toSlices(maxSlices = 5)
        assertEquals(listOf("H1", "H2", "H3", "H4", "Others"), slices.map { it.label })
        assertEquals(100, slices.sumOf { it.percent })
        assertEquals(entries.take(3).map { it.label }, entries.take(3).toSlices().map { it.label })
    }

    @Test
    fun concentrationAndDiversification() {
        val single = PortfolioInsights.of(listOf(h("A", 100.0)))
        assertEquals(1.0, single.effectiveHoldings, 1e-9)
        assertEquals(0, single.diversificationScore)

        val tenEqual = PortfolioInsights.of((1..10).map { h("S$it", 100.0) })
        assertEquals(10.0, tenEqual.effectiveHoldings, 1e-9)
        assertEquals(100, tenEqual.diversificationScore)
        assertEquals(0.1, tenEqual.topHoldingWeight, 1e-9)
        assertEquals(0.3, tenEqual.top3Weight, 1e-9)

        val skewed = PortfolioInsights.of(listOf(h("Big", 600.0), h("Mid", 300.0), h("Small", 100.0)))
        assertEquals(1 / (0.36 + 0.09 + 0.01), skewed.effectiveHoldings, 1e-9)
        assertEquals(listOf("Big", "Mid", "Small"), skewed.byHolding.map { it.label })
        assertEquals(0.6, skewed.weightOf(skewed.byHolding.first().let { h("Big", 600.0) }), 1e-9)
    }

    @Test
    fun alerts_flagConcentrationLossesAndMissingClasses() {
        val i = PortfolioInsights.of(
            listOf(
                h("INFY", 500.0, 400.0, category = "IT"),
                h("TCS", 200.0, 300.0, category = "IT"),
                h("NTPC", 100.0, 90.0, category = "Energy"),
            ),
        )
        val titles = i.alerts.map { it.title }
        assertEquals(Severity.HIGH, i.alerts.first().severity)
        assertTrue(titles.first().startsWith("INFY is 63%"))
        assertTrue("Only 3 holdings" in titles)
        assertTrue("IT is 88% of your portfolio" in titles)
        assertTrue("1 holding is down 20% or more" in titles) // TCS −33%
        assertTrue("No gold allocation" in titles)
        assertTrue("No debt allocation" in titles)
        assertEquals(i.alerts.sortedBy { it.severity.ordinal }, i.alerts)
    }

    @Test
    fun alerts_quietForBalancedPortfolio() {
        val holdings = (1..6).map { h("Equity Fund $it", 100.0, type = TYPE_MUTUAL_FUND) } +
            h("HDFC Corporate Bond Fund", 200.0, type = TYPE_MUTUAL_FUND) +
            h("GOLDBEES", 80.0)
        val i = PortfolioInsights.of(holdings)
        assertTrue(i.alerts.toString(), i.alerts.isEmpty())
        assertEquals(listOf("Equity", "Debt", "Gold"), i.byAssetClass.map { it.label })
        assertEquals(listOf("Mutual Funds", "Stocks"), i.byType.map { it.label })
    }

    @Test
    fun winnersLaggardsAndHarvest() {
        val holdings = listOf(
            h("Up50", 150.0, 100.0),
            h("Up10", 110.0, 100.0),
            h("Down30", 70.0, 100.0),
            h("Down5", 95.0, 100.0),
            Holding("NoPrice", TYPE_STOCK, 1.0, investedValue = 100.0, currentValue = null),
        )
        val i = PortfolioInsights.of(holdings)
        assertEquals(listOf("Up50", "Up10"), i.winners.map { it.name })
        assertEquals(listOf("Down30", "Down5"), i.laggards.map { it.name })
        assertEquals(listOf("Down30", "Down5"), i.harvestCandidates.map { it.name })
        assertEquals(35.0, i.harvestableLoss, 1e-9)
        // Unknown current value: weighted by invested, never treated as a loss.
        val noPrice = holdings.last()
        assertNull(noPrice.pnlOrNull)
        assertNull(noPrice.pnlPercent)
        assertEquals(100.0, noPrice.marketValue, 0.0)
    }

    @Test
    fun trendIgnoresSentimentChangesInvolvingOfflineBaselines() {
        val cloud = PortfolioSnapshot(1, 100.0, 110.0, 60, 1, "cloud")
        val later = PortfolioSnapshot(2, 100.0, 120.0, 70, 1, "cloud")
        val offline = PortfolioSnapshot(3, 100.0, 125.0, 55, 1, "fallback")
        val ai = PortfolioTrend.of(listOf(cloud, later))!!
        assertEquals(10, ai.sentimentChange)
        assertTrue(ai.sentimentComparable)
        assertFalse(PortfolioTrend.of(listOf(cloud, later, offline))!!.sentimentComparable)
    }

    @Test
    fun emptyPortfolioHasNoInsights() {
        val i = PortfolioInsights.Empty
        assertFalse(i.hasValues)
        assertTrue(i.alerts.isEmpty())
        assertEquals(0, i.diversificationScore)
    }
}
