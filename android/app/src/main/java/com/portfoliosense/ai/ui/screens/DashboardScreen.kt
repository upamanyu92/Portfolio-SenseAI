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
import com.portfoliosense.ai.domain.InsightAlert
import com.portfoliosense.ai.domain.PortfolioInsights
import com.portfoliosense.ai.domain.PortfolioSummary
import com.portfoliosense.ai.domain.PortfolioTrend
import com.portfoliosense.ai.domain.pnlPercent
import com.portfoliosense.ai.domain.Recommendation
import com.portfoliosense.ai.domain.RiskFlag
import com.portfoliosense.ai.domain.Severity
import com.portfoliosense.ai.ui.AppUiState
import com.portfoliosense.ai.ui.components.ActionBadge
import com.portfoliosense.ai.ui.components.ActivityRow
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.DonutWithLegend
import com.portfoliosense.ai.ui.components.EmptyNote
import com.portfoliosense.ai.ui.components.SentimentGauge
import com.portfoliosense.ai.ui.components.LegendDot
import com.portfoliosense.ai.ui.components.MeterBar
import com.portfoliosense.ai.ui.components.Pill
import com.portfoliosense.ai.ui.components.PriorityBadge
import com.portfoliosense.ai.ui.components.PulseBars
import com.portfoliosense.ai.ui.components.Sparkline
import com.portfoliosense.ai.ui.components.money
import com.portfoliosense.ai.ui.components.quantity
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
        val insights = d.insights
        // Sample state keeps the web dashboard's illustrative charts; real data gets value-based titles.
        val realAllocation = insights.hasValues && !d.isIllustrative
        // First-time users see the upload call-to-action first; returning users see their numbers.
        val uploadFirst = !state.hasAnalysis
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            ReportHeader(state)
        }
        if (uploadFirst) {
            item(key = "upload") { UploadCard(onSelectFiles = onSelectFiles, enabled = state.progressMessage == null) }
            item(key = "activity") { ActivityCard(state) }
        }
        if (insights.hasValues) {
            item(key = "value") { PortfolioValueCard(d, state.trend) }
        }
        item(key = "sentiment") { SentimentCard(d) }
        if (insights.hasValues) {
            item(key = "diversification") { DiversificationCard(insights) }
            item(key = "checks") { PortfolioChecksCard(insights.alerts) }
        }
        item(key = "allocation") {
            DashboardCard(if (realAllocation) "Holdings Allocation" else "Asset Allocation") {
                DonutWithLegend(
                    d.allocation,
                    centerTitle = if (realAllocation) "${d.holdings.size}" else "${d.allocation.size}",
                    centerSubtitle = if (realAllocation) "holdings" else "segments",
                )
            }
        }
        item(key = "transparency") {
            DashboardCard(if (realAllocation) "Asset Class Mix" else "Asset Transparency") {
                DonutWithLegend(d.transparency, centerTitle = "${d.transparency.firstOrNull()?.percent ?: 0}%", centerSubtitle = d.transparency.firstOrNull()?.label)
            }
        }
        if (insights.winners.isNotEmpty() || insights.laggards.isNotEmpty()) {
            item(key = "movers") { WinnersLaggardsCard(insights) }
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
        if (!uploadFirst) {
            item(key = "upload") { UploadCard(onSelectFiles = onSelectFiles, enabled = state.progressMessage == null) }
            item(key = "activity") { ActivityCard(state) }
        }
    }
}

@Composable
private fun ActivityCard(state: AppUiState) {
    DashboardCard("Recent Activity") {
        if (state.activity.isEmpty()) {
            EmptyNote("No recent uploads")
        } else {
            state.activity.forEach { ActivityRow(it) }
        }
    }
}

@Composable
private fun PortfolioValueCard(d: DashboardState, trend: PortfolioTrend?) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    val s = PortfolioSummary.of(d.holdings)
    DashboardCard("Portfolio Value", highlighted = true) {
        Text(money(s.current), style = MaterialTheme.typography.headlineMedium.merge(NumericStyle))
        if (s.hasPnl) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(money(s.pnl), style = MaterialTheme.typography.titleMedium.merge(NumericStyle), color = f.pnl(s.pnl))
                Pill(
                    Format.percent(s.pnlPercent),
                    container = if (s.pnl >= 0) f.gainContainer else f.lossContainer,
                    content = f.pnl(s.pnl),
                )
                Text("overall", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        Text("Invested ${money(s.invested)} · ${s.count} holdings", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        if (trend != null) {
            HorizontalDivider(color = cs.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Since last analysis", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(
                    money(trend.valueChange) + (trend.valueChangePercent?.let { " (${Format.percent(it)})" } ?: ""),
                    style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
                    color = f.pnl(trend.valueChange),
                )
            }
            Sparkline(trend.points, color = if (trend.valueChange >= 0) f.gain else f.loss)
            if (trend.sentimentComparable && trend.sentimentChange != 0) {
                Text(
                    "AI sentiment ${if (trend.sentimentChange > 0) "up" else "down"} ${kotlin.math.abs(trend.sentimentChange)} points",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DiversificationCard(i: PortfolioInsights) {
    val cs = MaterialTheme.colorScheme
    val top = i.byHolding.firstOrNull()
    DashboardCard("Diversification") {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${i.diversificationScore}", style = MaterialTheme.typography.displaySmall.merge(NumericStyle))
            Text("/ 100", style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
        }
        MeterBar(i.diversificationScore / 100f)
        Text(
            "Behaves like ${"%.1f".format(i.effectiveHoldings)} equally weighted holdings · 100 = 10 or more.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        HorizontalDivider(color = cs.outlineVariant)
        if (top != null) MetricRow("Largest: ${top.label}", pct(top.weight))
        MetricRow("Top 3 holdings", pct(i.top3Weight))
        i.byType.forEach { MetricRow(it.label, pct(it.weight)) }
    }
}

private fun pct(w: Double) = Format.percent(w * 100).removePrefix("+")

@Composable
private fun MetricRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun PortfolioChecksCard(alerts: List<InsightAlert>) {
    val f = PortfolioTheme.finance
    val cs = MaterialTheme.colorScheme
    DashboardCard(
        "Portfolio Checks",
        trailing = { Pill("On-device", cs.surfaceContainerHigh, cs.onSurfaceVariant) },
    ) {
        if (alerts.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = f.gain, modifier = Modifier.size(18.dp))
                Text("No concentration or allocation issues found.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        alerts.forEach { a ->
            val color = when (a.severity) {
                Severity.HIGH -> f.loss
                Severity.MEDIUM -> f.warn
                Severity.LOW -> f.hold
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.padding(top = 6.dp)) { LegendDot(color, 8.dp) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(a.title, style = MaterialTheme.typography.bodyMedium)
                    Text(a.detail, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
        Text("Rule-based checks, not investment advice.", style = MaterialTheme.typography.labelSmall, color = f.textDim)
    }
}

@Composable
private fun WinnersLaggardsCard(i: PortfolioInsights) {
    val cs = MaterialTheme.colorScheme
    DashboardCard("Winners & Laggards") {
        MoverSection("Top performers", i.winners)
        if (i.winners.isNotEmpty() && i.laggards.isNotEmpty()) HorizontalDivider(color = cs.outlineVariant)
        MoverSection("Laggards", i.laggards)
    }
}

@Composable
private fun MoverSection(title: String, holdings: List<Holding>) {
    if (holdings.isEmpty()) return
    val f = PortfolioTheme.finance
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        holdings.forEach { h ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    Format.percent(h.pnlPercent),
                    style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
                    color = f.pnl(h.pnlPercent),
                )
            }
        }
    }
}

@Composable
private fun ReportHeader(state: AppUiState) {
    val cs = MaterialTheme.colorScheme
    val relative = rememberRelativeTime(state.lastAnalyzedAtMillis)
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Portfolio Snapshot & Allocation", style = MaterialTheme.typography.labelLarge, color = cs.primary)
        Text("YOUR PORTFOLIO REPORT", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.dashboard.isIllustrative) {
                Pill("Sample data · upload a statement", cs.surfaceContainerHigh, cs.onSurfaceVariant)
            } else {
                Pill("Last analyzed: ${relative ?: "–"}", cs.primaryContainer, cs.onPrimaryContainer)
                if (state.dashboard.isBaseline) {
                    Pill("Offline · no AI model", cs.surfaceContainerHigh, cs.onSurfaceVariant)
                } else {
                    Pill("AI: ${Format.providerLabel(state.lastResult?.provider)}", cs.secondaryContainer, cs.onSecondaryContainer)
                }
            }
        }
    }
}

@Composable
private fun SentimentCard(d: DashboardState) {
    DashboardCard("AI Sentiment Score") {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            SentimentGauge(score = d.sentimentScore, band = d.sentimentBand)
        }
        Text(
            when {
                d.isIllustrative -> "Sample data — upload a statement for an AI outlook on your holdings."
                d.isBaseline -> "Offline mode: a fixed baseline, not an assessment. Configure an AI provider for a real outlook."
                else -> "The AI's outlook on your holdings, based only on the statements you uploaded."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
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
                            Text("Qty ${quantity(h.quantity)}", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(h.currentValue), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle))
                        Text(
                            "Inv. ${money(h.investedValue)}",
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
