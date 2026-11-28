package com.portfoliosense.ai.domain

import com.portfoliosense.ai.data.AnalysisResult
import com.portfoliosense.ai.data.Holding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class ExportTest {

    @Test
    fun csv_escapesAndNeutralisesFormulas() {
        assertEquals("plain", HoldingsCsv.text("plain"))
        assertEquals("\"a,b\"", HoldingsCsv.text("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", HoldingsCsv.text("say \"hi\""))
        assertEquals("'=1+1", HoldingsCsv.text("=1+1"))
        assertEquals("\"'=HYPERLINK(\"\"x\"\",\"\"y\"\")\"", HoldingsCsv.text("=HYPERLINK(\"x\",\"y\")"))
        assertEquals("'@SUM(A1)", HoldingsCsv.text("@SUM(A1)"))
        assertEquals("", HoldingsCsv.text(null))
        assertEquals("-1200", HoldingsCsv.number(-1200.0))
        assertEquals("81.773", HoldingsCsv.number(81.773, 4))
        assertEquals("", HoldingsCsv.number(Double.NaN))
    }

    @Test
    fun csv_buildsHeaderAndRows() {
        val csv = HoldingsCsv.build(
            listOf(
                Holding("Axis Small Cap, Direct", "mutual_fund", 81.773, "INF846K01K35", "Small Cap", 7500.0, 9026.1, "cams.xlsx"),
                Holding("NTPC", "stock", 120.0, investedValue = 21000.0, currentValue = 19800.0),
            ),
        )
        val lines = csv.split("\r\n")
        assertEquals("Name,Type,Category,ISIN,Quantity,Invested,Current,P&L,P&L %,Weight %,Source", lines[0])
        assertEquals("\"Axis Small Cap, Direct\",mutual_fund,Small Cap,INF846K01K35,81.773,7500,9026.1,1526.1,20.35,31.31,cams.xlsx", lines[1])
        assertEquals("NTPC,stock,,,120,21000,19800,-1200,-5.71,68.69,", lines[2])
        assertEquals("", lines.last())
    }

    private val result = AnalysisResult(
        provider = "cloud",
        sentimentScore = 66,
        confidenceScore = 80,
        suggestedMove = "Trim IT overweight",
        holdings = listOf(
            Holding("INFY", "stock", 25.0, investedValue = 32000.0, currentValue = 38750.0),
            Holding("NTPC", "stock", 120.0, investedValue = 21000.0, currentValue = 19800.0),
        ),
        tickers = listOf("INFY", "NTPC"),
    )

    @Test
    fun report_includesKeyFiguresAndRespectsPrivacy() {
        val state = PortfolioMapper.toState(result)
        val at = 1_795_867_200_000L // 28 Nov 2026 (UTC)
        val full = PortfolioReport.text(state, at, ZoneOffset.UTC, includeAmounts = true)
        assertTrue(full, full.startsWith("PortfolioSense AI — portfolio summary (28 Nov 2026)"))
        assertTrue(full.contains("AI sentiment: 66/100 (bullish)"))
        assertTrue(full.contains("Value: ₹58,550 · Invested: ₹53,000 · P&L: ₹5,550 (+10.47%)"))
        assertTrue(full.contains("Holdings: 2 (2 stocks, 0 mutual funds)"))
        assertTrue(full.contains("Asset mix: Equity 100%"))
        assertTrue(full.contains("AI suggestion: Trim IT overweight"))
        assertTrue(full.trimEnd().endsWith("not investment advice."))

        val offline = PortfolioReport.text(PortfolioMapper.toState(result.copy(provider = "fallback")), at, ZoneOffset.UTC)
        assertTrue(offline.contains("AI sentiment: not assessed (offline mode)"))

        val hidden = PortfolioReport.text(state, at, ZoneOffset.UTC, includeAmounts = false)
        assertFalse(hidden, hidden.contains("₹"))
        assertTrue(hidden.contains("P&L: +10.47%"))
    }
}
