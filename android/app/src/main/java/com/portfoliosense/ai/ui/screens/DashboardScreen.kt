package com.portfoliosense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.data.Holding
import com.portfoliosense.ai.domain.DashboardState
import com.portfoliosense.ai.domain.Format
import com.portfoliosense.ai.domain.Recommendation
import com.portfoliosense.ai.domain.RiskFlag
import com.portfoliosense.ai.domain.Severity
import com.portfoliosense.ai.ui.AppUiState
import com.portfoliosense.ai.ui.components.ActionBadge
import com.portfoliosense.ai.ui.components.ActivityRow
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.DonutWithLegend
import com.portfoliosense.ai.ui.components.EmptyNote
import com.portfoliosense.ai.ui.components.HealthGauge
import com.portfoliosense.ai.ui.components.LegendDot
import com.portfoliosense.ai.ui.components.MeterBar
import com.portfoliosense.ai.ui.components.Pill
import com.portfoliosense.ai.ui.components.PriorityBadge
import com.portfoliosense.ai.ui.components.PulseBars
import com.portfoliosense.ai.ui.components.TypeBadge
import com.portfoliosense.ai.ui.components.UploadCard
import com.portfoliosense.ai.ui.components.actionColor
import com.portfoliosense.ai.ui.components.rememberRelativeTime
import com.portfoliosense.ai.ui.theme.NumericStyle
import com.portfoliosense.ai.ui.theme.PortfolioTheme

/** Shared layout metrics so every screen's dashboard grid feels the same. */
internal object DashboardGrid {
    val columns = StaggeredGridCells.Adaptive(minSize = 340.dp)
    val contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 112.dp)
    val spacing = 16.dp
}

@Composable
fun DashboardScreen(
    state: AppUiState,
    onSelectFiles: () -> Unit,
    onAnalyze: () -> Unit,
    onViewAllHoldings: () -> Unit,
) {
    val d = state.dashboard
    LazyVerticalStaggeredGrid(
        columns = DashboardGrid.columns,
        state = rememberLazyStaggeredGridState(),
        contentPadding = DashboardGrid.contentPadding,
        horizontalArrangement = Arrangement.spacedBy(DashboardGrid.spacing),
        verticalItemSpacing = DashboardGrid.spacing,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            ReportHeader(state)
        }
        item(key = "upload") {
            UploadCard(onSelectFiles = onSelectFiles, enabled = state.progressMessage == null)
        }
        item(key = "activity") {
            DashboardCard("Recent Activity") {
                if (state.activity.isEmpty()) {
                    EmptyNote("No recent uploads")
                } else {
                    state.activity.forEach { ActivityRow(it) }
                }
            }
        }
        item(key = "health") { HealthCard(d) }
        item(key = "allocation") {
            DashboardCard("Asset Allocation") {
                DonutWithLegend(d.allocation, centerTitle = "${d.allocation.size}", centerSubtitle = "segments")
            }
        }
        item(key = "transparency") {
            DashboardCard("Asset Transparency") {
                DonutWithLegend(d.transparency, centerTitle = "${d.transparency.firstOrNull()?.percent ?: 0}%", centerSubtitle = d.transparency.firstOrNull()?.label)
            }
        }
        item(key = "pulse") { PulseCard(d) }
        item(key = "suggestions") {
            SuggestionsCard(d, canAnalyze = state.hasLastUpload && state.progressMessage == null, onAnalyze = onAnalyze)
        }
        item(key = "analysis") { AnalysisTransparencyCard(d) }
        if (d.riskFlags.isNotEmpty()) {
            item(key = "risk") { RiskFlagsCard(d.riskFlags) }
        }
        item(key = "holdings") { HoldingsMiniCard(d.holdings, onViewAllHoldings) }
        item(key = "recs") { RecommendationsCard(d.recommendations) }
    }
}

@Composable
private fun ReportHeader(state: AppUiState) {
    val cs = MaterialTheme.colorScheme
    val relative = rememberRelativeTime(state.lastAnalyzedAtMillis)
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Portfolio Health & Allocation Snapshot", style = MaterialTheme.typography.labelLarge, color = cs.primary)
        Text("YOUR PORTFOLIO REPORT", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.dashboard.isIllustrative) {
                Pill("Sample data · upload a statement", cs.surfaceContainerHigh, cs.onSurfaceVariant)
            } else {
                Pill("Last analyzed: ${relative ?: "–"}", cs.primaryContainer, cs.onPrimaryContainer)
                Pill("AI: ${Format.providerLabel(state.lastResult?.provider)}", cs.secondaryContainer, cs.onSecondaryContainer)
            }
        }
    }
}

@Composable
private fun HealthCard(d: DashboardState) {
    DashboardCard("Portfolio Health Score") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            HealthGauge(score = d.healthScore, status = d.healthStatus)
        }
    }
}

@Composable
private fun PulseCard(d: DashboardState) {
    val cs = MaterialTheme.colorScheme
    DashboardCard("AI Investment Pulse") {
        PulseBars(d.pulse)
        HorizontalDivider(color = cs.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("AI Confidence", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${d.confidenceScore}%", style = MaterialTheme.typography.titleMedium.merge(NumericStyle), color = cs.primary)
        }
        MeterBar(d.confidenceScore / 100f)
        Text(d.confidenceBasis, style = MaterialTheme.typography.bodySmall, color = PortfolioTheme.finance.textDim)
    }
}

@Composable
private fun SuggestionsCard(d: DashboardState, canAnalyze: Boolean, onAnalyze: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    DashboardCard("Actionable Suggestions", highlighted = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = cs.primary)
            Text(d.suggestion, style = MaterialTheme.typography.titleMedium)
        }
        d.portfolioDiagnosis?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
        Button(onClick = onAnalyze, enabled = canAnalyze, modifier = Modifier.fillMaxWidth()) {
            Text("ANALYZE & SUGGEST")
        }
        if (!canAnalyze) {
            Text(
                "Upload at least one portfolio statement to re-run the analysis.",
                style = MaterialTheme.typography.bodySmall,
                color = PortfolioTheme.finance.textDim,
            )
        }
    }
}

@Composable
private fun AnalysisTransparencyCard(d: DashboardState) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    DashboardCard("Analysis Transparency") {
        Text(
            d.logicBreakdown.ifBlank { "Upload a portfolio statement to see AI analysis." },
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
        )
        d.dataVerifiers.forEach { v ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = f.gain, modifier = Modifier.size(18.dp))
                Text(v, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun RiskFlagsCard(flags: List<RiskFlag>) {
    val f = PortfolioTheme.finance
    DashboardCard(
        "Portfolio Risk Flags",
        trailing = { Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = f.warn) },
    ) {
        flags.forEach { flag ->
            val color = when (flag.severity) {
                Severity.HIGH -> f.loss
                Severity.MEDIUM -> f.warn
                Severity.LOW -> f.hold
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 5.dp)) { LegendDot(color, 8.dp) }
                Text(flag.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun HoldingsMiniCard(holdings: List<Holding>, onViewAll: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    DashboardCard(
        "Current Holdings",
        trailing = {
            TextButton(onClick = onViewAll) {
                Text("View All")
                Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.padding(start = 4.dp).size(16.dp))
            }
        },
    ) {
        if (holdings.isEmpty()) {
            EmptyNote("No holdings parsed yet.")
        } else {
            holdings.take(8).forEachIndexed { i, h ->
                if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(h.name.ifBlank { "–" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TypeBadge(h.instrumentType)
                            Text("Qty ${Format.quantity(h.quantity)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Format.inr(h.currentValue), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                        Text(
                            "Inv. ${Format.inr(h.investedValue)}",
                            style = MaterialTheme.typography.bodySmall.merge(NumericStyle),
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationsCard(recs: List<Recommendation>) {
    val cs = MaterialTheme.colorScheme
    DashboardCard("Detailed Recommendations") {
        if (recs.isEmpty()) {
            EmptyNote("No recommendations yet.")
        } else {
            recs.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider(color = cs.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            r.ticker,
                            style = MaterialTheme.typography.titleSmall,
                            color = actionColor(r.action),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ActionBadge(r.action)
                        PriorityBadge(r.priority)
                    }
                    if (r.reason.isNotBlank()) {
                        Text(r.reason, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
