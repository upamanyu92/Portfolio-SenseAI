package com.portfoliosense.ai.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.portfoliosense.ai.data.AnalysisResult
import com.portfoliosense.ai.data.Holding
import com.portfoliosense.ai.data.TopAction
import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.JobPhase
import com.portfoliosense.ai.domain.PortfolioMapper
import com.portfoliosense.ai.domain.PortfolioSnapshot
import com.portfoliosense.ai.ui.components.LocalHideAmounts
import com.portfoliosense.ai.ui.screens.PlanScreen
import com.portfoliosense.ai.ui.screens.AccountScreen
import com.portfoliosense.ai.ui.screens.DashboardScreen
import com.portfoliosense.ai.ui.screens.HoldingsScreen
import com.portfoliosense.ai.ui.screens.LearnScreen
import com.portfoliosense.ai.ui.screens.MarketsScreen
import com.portfoliosense.ai.ui.theme.PortfolioSenseTheme
import org.junit.Rule
import org.junit.Test

class ScreensSnapshot {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6.copy(screenHeight = 5200), maxPercentDifference = 0.0)

    private val result = AnalysisResult(
        provider = "ollama",
        tickers = listOf("INFY", "NTPC", "HDFCBANK", "GOLDBEES"),
        sentimentScore = 66, confidenceScore = 82,
        logicBreakdown = "Portfolio is tilted toward IT and PSU energy; mutual fund exposure adds mid-cap growth.",
        dataVerifier = listOf("PAN redacted before analysis", "4 holdings parsed from XLSX"),
        suggestedMove = "Trim IT overweight, add to debt allocation",
        portfolioDiagnosis = "Moderately concentrated: top two positions are 58% of value.",
        riskFlags = listOf("Sector concentration in IT above 35%", "Single-stock exposure in NTPC", "No debt allocation"),
        topActions = listOf(
            TopAction("INFY", "SELL", "Overweight vs target allocation", "high"),
            TopAction("NTPC", "HOLD", "Dividend yield supportive", "medium"),
            TopAction("GOLDBEES", "BUY", "Hedge against equity volatility", "low"),
        ),
        holdings = listOf(
            Holding("INFY", "stock", 25.0, "INE009A01021", "IT", 32000.0, 38750.0, "demat.xlsx"),
            Holding("NTPC", "stock", 120.0, "INE733E01010", "Energy", 21000.0, 19800.0, "demat.xlsx"),
            Holding("Axis Small Cap Fund", "mutual_fund", 81.773, "INF846K01K35", "Small Cap", 7500.0, 9026.1, "cams.xlsx"),
            Holding("GOLDBEES", "stock", 40.0, "INF204KB17I5", "Gold", 2400.0, 2610.0, "demat.xlsx"),
        ),
    )
    private val state = AppUiState(
        dashboard = PortfolioMapper.toState(result),
        lastResult = result,
        activity = listOf(
            ActivityItem("1", "cams_statement.xlsx", JobPhase.IN_PROGRESS),
            ActivityItem("2", "demat_holdings.xlsx", JobPhase.COMPLETE),
            ActivityItem("3", "old_report.pdf", JobPhase.FAILED),
        ),
        lastAnalyzedAtMillis = System.currentTimeMillis(),
        hasLastUpload = true,
        snapshots = listOf(
            PortfolioSnapshot(1L, 60_000.0, 61_200.0, 58, 4),
            PortfolioSnapshot(2L, 61_000.0, 64_900.0, 61, 4),
            PortfolioSnapshot(3L, 62_000.0, 63_400.0, 60, 4),
            PortfolioSnapshot(4L, 62_900.0, 70_186.1, 66, 4),
        ),
    )

    private fun shot(hideAmounts: Boolean = false, content: @Composable () -> Unit) = paparazzi.snapshot {
        CompositionLocalProvider(LocalInspectionMode provides true, LocalHideAmounts provides hideAmounts) {
            PortfolioSenseTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box { content() } }
            }
        }
    }

    @Test fun dashboard() = shot { DashboardScreen(state, {}, {}, {}) }
    @Test fun holdings() = shot {
        HoldingsScreen(state.dashboard.holdings, false, state.holdingsQuery, {}, {}, {}, {})
    }
    @Test fun holdingsPrivacyMode() = shot(hideAmounts = true) {
        HoldingsScreen(state.dashboard.holdings, false, state.holdingsQuery, {}, {}, {}, {})
    }
    @Test fun plan() = shot { PlanScreen(state) {} }
    @Test fun dashboardFirstRun() = shot { DashboardScreen(AppUiState(), {}, {}, {}) }
    @Test fun dashboardOfflineBaseline() = shot {
        val offline = result.copy(provider = "fallback", sentimentScore = 55, confidenceScore = 52)
        val snapshots = state.snapshots.dropLast(1) + state.snapshots.last().copy(provider = "fallback", sentimentScore = 55)
        DashboardScreen(state.copy(dashboard = PortfolioMapper.toState(offline), lastResult = offline, snapshots = snapshots), {}, {}, {})
    }
    @Test fun markets() = shot { MarketsScreen() }
    @Test fun account() = shot { AccountScreen(state, { true }, {}) }
    @Test fun learn() = shot { LearnScreen(state) }
}
