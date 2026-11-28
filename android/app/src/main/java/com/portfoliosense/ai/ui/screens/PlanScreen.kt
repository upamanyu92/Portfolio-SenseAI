package com.portfoliosense.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.domain.AssetClass
import com.portfoliosense.ai.domain.Format
import com.portfoliosense.ai.domain.GoalPlanner
import com.portfoliosense.ai.domain.PortfolioInsights
import com.portfoliosense.ai.domain.Rebalancer
import com.portfoliosense.ai.domain.SipCalculator
import com.portfoliosense.ai.domain.pnlOrNull
import com.portfoliosense.ai.domain.pnlPercent
import com.portfoliosense.ai.ui.AppUiState
import com.portfoliosense.ai.ui.components.AdaptiveTileGrid
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.EmptyNote
import com.portfoliosense.ai.ui.components.GrowthChart
import com.portfoliosense.ai.ui.components.Pill
import com.portfoliosense.ai.ui.components.ScreenHeader
import com.portfoliosense.ai.ui.components.StatTile
import com.portfoliosense.ai.ui.components.boldMarkup
import com.portfoliosense.ai.ui.components.money
import com.portfoliosense.ai.ui.components.moneyCompact
import com.portfoliosense.ai.ui.theme.NumericStyle
import com.portfoliosense.ai.ui.theme.PortfolioTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun PlanScreen(state: AppUiState, onTargetChange: (Rebalancer.Target) -> Unit) {
    val insights = state.dashboard.insights
    LazyVerticalStaggeredGrid(
        columns = DashboardGrid.columns,
        state = rememberLazyStaggeredGridState(),
        contentPadding = DashboardGrid.contentPadding,
        horizontalArrangement = Arrangement.spacedBy(DashboardGrid.spacing),
        verticalItemSpacing = DashboardGrid.spacing,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            ScreenHeader(
                "Plan & Tools",
                "Rebalance, project SIPs and plan goals — calculated on your device" +
                    if (state.dashboard.isIllustrative) " · using sample holdings" else "",
            )
        }
        item(key = "rebalance") { RebalanceCard(insights, state.settings.rebalanceTarget, onTargetChange) }
        item(key = "sip") { SipCard() }
        item(key = "goal") { GoalCard(currentCorpus = if (state.hasAnalysis) insights.totalValue else 0.0) }
        item(key = "harvest") { HarvestCard(insights) }
        item(key = "disclaimer", span = StaggeredGridItemSpan.FullLine) {
            Text(
                "Projections assume constant returns and are illustrative. Tax rules summarised for listed Indian equity " +
                    "(FY 2025-26). Not investment or tax advice.",
                style = MaterialTheme.typography.bodySmall,
                color = PortfolioTheme.finance.textDim,
            )
        }
    }
}

// ── Shared inputs ────────────────────────────────────────────────

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.titleSmall.merge(NumericStyle), color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = { onChange(((it / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)) },
            valueRange = range,
            colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        )
    }
}

private fun pct(w: Double) = "${(w * 100).roundToInt()}%"

private fun sliderPct(v: Float) = if (v % 1f == 0f) "${v.toInt()}%" else "$v%"

// ── Rebalancing ──────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RebalanceCard(insights: PortfolioInsights, target: Rebalancer.Target, onTargetChange: (Rebalancer.Target) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    var mode by rememberSaveable { mutableStateOf(Rebalancer.Mode.FULL) }
    DashboardCard("Rebalancing Planner", highlighted = true) {
        if (!insights.hasValues) {
            EmptyNote("Upload a statement with holding values to plan a rebalance.")
            return@DashboardCard
        }
        val plan = remember(insights, target, mode) { Rebalancer.plan(insights, target, mode) }

        Text("Target mix", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
        LabeledSlider("Equity", "${target.equity}%", target.equity.toFloat(), 0f..100f, 5f) {
            val e = it.roundToInt()
            onTargetChange(Rebalancer.Target(e, target.debt.coerceAtMost(100 - e)))
        }
        LabeledSlider("Debt", "${target.debt}%", target.debt.toFloat(), 0f..100f, 5f) {
            val d = it.roundToInt()
            onTargetChange(Rebalancer.Target(target.equity.coerceAtMost(100 - d), d))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Gold (remainder)", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("${target.gold}%", style = MaterialTheme.typography.titleSmall.merge(NumericStyle), color = cs.primary)
        }

        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Rebalancer.Mode.entries.forEachIndexed { i, m ->
                SegmentedButton(
                    selected = mode == m,
                    onClick = { mode = m },
                    shape = SegmentedButtonDefaults.itemShape(i, Rebalancer.Mode.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = cs.primaryContainer,
                        activeContentColor = cs.onPrimaryContainer,
                        inactiveContainerColor = cs.surfaceContainer,
                    ),
                ) { Text(m.label, maxLines = 1) }
            }
        }

        if (plan.needsRebalance) {
            Pill("Drift ${pct(plan.maxDrift)} — outside the 5% band", f.warnContainer, f.warn)
        } else {
            Pill("Within the 5% band — no rebalance needed", f.gainContainer, f.gain)
        }

        plan.lines.forEach { line -> RebalanceLine(line, feasible = plan.feasible) }

        HorizontalDivider(color = cs.outlineVariant)
        when {
            !plan.feasible -> Text(
                "Top-up only can't reach this mix: you hold ${plan.blockingClass?.label} but its target is 0%. " +
                    "Raise its target or use Buy & sell.",
                style = MaterialTheme.typography.bodySmall,
                color = f.warn,
            )
            mode == Rebalancer.Mode.TOP_UP -> Text(
                boldMarkup("Invest **${money(kotlin.math.ceil(plan.freshInvestment))}** of new money as shown to reach the target without selling — no capital gains tax."),
                style = MaterialTheme.typography.bodyMedium,
            )
            else -> Text(
                "Selling may trigger capital gains tax (20% STCG within 12 months, 12.5% LTCG above ₹1.25 lakh a year). " +
                    "Try Top-up only to avoid it.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RebalanceLine(line: Rebalancer.Line, feasible: Boolean) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    val color = when (line.assetClass) {
        AssetClass.EQUITY -> f.chartColor(0)
        AssetClass.DEBT -> f.chartColor(1)
        AssetClass.GOLD -> f.warn
    }
    val rupees = line.delta.roundToInt().toDouble()
    val action = when {
        !feasible -> "–"
        abs(rupees) < 1.0 -> "On target"
        rupees > 0 -> "Buy ${money(rupees)}"
        else -> "Sell ${money(-rupees)}"
    }
    val actionColor = when {
        !feasible || abs(rupees) < 1.0 -> cs.onSurfaceVariant
        rupees > 0 -> f.gain
        else -> f.loss
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(line.assetClass.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                "${pct(line.currentWeight)} → ${pct(line.targetWeight)}",
                style = MaterialTheme.typography.bodySmall.merge(NumericStyle),
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(action, style = MaterialTheme.typography.labelLarge.merge(NumericStyle), color = actionColor, maxLines = 1)
        }
        TargetBar(line.currentWeight.toFloat(), line.targetWeight.toFloat(), color)
    }
}

/** Current share as a filled bar with a tick at the target share. */
@Composable
private fun TargetBar(current: Float, target: Float, color: Color) {
    val cs = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(cs.surfaceContainerHighest),
    ) {
        Box(Modifier.fillMaxWidth(current.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(color))
        Box(
            Modifier
                .offset(x = (maxWidth * target.coerceIn(0f, 1f)) - 1.dp)
                .width(2.dp)
                .fillMaxHeight()
                .background(cs.onSurface),
        )
    }
}

// ── SIP calculator ───────────────────────────────────────────────

@Composable
private fun SipCard() {
    var monthly by rememberSaveable { mutableFloatStateOf(10_000f) }
    var rate by rememberSaveable { mutableFloatStateOf(12f) }
    var years by rememberSaveable { mutableIntStateOf(15) }
    var stepUp by rememberSaveable { mutableFloatStateOf(0f) }
    val projection = remember(monthly, rate, years, stepUp) {
        SipCalculator.project(monthly.toDouble(), rate.toDouble(), years, stepUp.toDouble())
    }
    DashboardCard("SIP Calculator") {
        LabeledSlider("Monthly SIP", Format.inr(monthly.toDouble()), monthly, 500f..100_000f, 500f) { monthly = it }
        LabeledSlider("Expected return (p.a.)", sliderPct(rate), rate, 1f..20f, 0.5f) { rate = it }
        LabeledSlider("Duration", "$years years", years.toFloat(), 1f..40f, 1f) { years = it.roundToInt() }
        LabeledSlider("Annual step-up", sliderPct(stepUp), stepUp, 0f..20f, 1f) { stepUp = it }
        AdaptiveTileGrid(count = 3, minTileWidth = 96.dp, spacing = 8.dp) { i, mod ->
            when (i) {
                0 -> StatTile("Invested", Format.inrCompact(projection.invested), mod)
                1 -> StatTile("Est. returns", Format.inrCompact(projection.gains), mod, valueColor = PortfolioTheme.finance.gain)
                else -> StatTile("Future value", Format.inrCompact(projection.futureValue), mod, valueColor = MaterialTheme.colorScheme.primary)
            }
        }
        GrowthChart(projection.yearly)
    }
}

// ── Goal planner ─────────────────────────────────────────────────

@Composable
private fun GoalCard(currentCorpus: Double) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    var targetText by rememberSaveable { mutableStateOf("5000000") }
    var years by rememberSaveable { mutableIntStateOf(15) }
    var rate by rememberSaveable { mutableFloatStateOf(12f) }
    var inflation by rememberSaveable { mutableFloatStateOf(6f) }
    var useCorpus by rememberSaveable { mutableStateOf(false) }
    val target = targetText.filter(Char::isDigit).take(12).toDoubleOrNull() ?: 0.0
    val plan = remember(target, years, rate, inflation, useCorpus, currentCorpus) {
        GoalPlanner.plan(
            targetToday = target,
            years = years,
            annualReturnPct = rate.toDouble(),
            inflationPct = inflation.toDouble(),
            existingCorpus = if (useCorpus) currentCorpus else 0.0,
        )
    }
    DashboardCard("Goal Planner") {
        OutlinedTextField(
            value = targetText,
            onValueChange = { v -> targetText = v.filter(Char::isDigit).take(12) },
            label = { Text("Goal amount in today's ₹") },
            supportingText = { Text(Format.inrCompact(target) + " today") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        LabeledSlider("Years to goal", "$years years", years.toFloat(), 1f..40f, 1f) { years = it.roundToInt() }
        LabeledSlider("Expected return (p.a.)", sliderPct(rate), rate, 1f..20f, 0.5f) { rate = it }
        LabeledSlider("Inflation (p.a.)", sliderPct(inflation), inflation, 0f..12f, 0.5f) { inflation = it }
        if (currentCorpus > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Count my current portfolio", style = MaterialTheme.typography.bodyMedium)
                    Text(money(currentCorpus), style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = cs.onSurfaceVariant)
                }
                Switch(checked = useCorpus, onCheckedChange = { useCorpus = it })
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
        ResultRow("Goal cost in $years years", Format.inrCompact(plan.targetFuture))
        if (plan.alreadyCovered) {
            Text(
                "Your current portfolio is projected to cover this goal at ${sliderPct(rate)} a year. 🎉",
                style = MaterialTheme.typography.bodyMedium,
                color = f.gain,
            )
        } else {
            ResultRow("Monthly SIP needed", Format.inrCompact(plan.monthlySip), highlight = true)
            ResultRow("Or lump sum today", Format.inrCompact(plan.lumpSumToday))
            if (useCorpus) ResultRow("Current portfolio grows to", moneyCompact(plan.existingFuture))
        }
    }
}

@Composable
private fun ResultRow(label: String, value: String, highlight: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = (if (highlight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge).merge(NumericStyle),
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

// ── Tax-loss harvesting ──────────────────────────────────────────

@Composable
private fun HarvestCard(insights: PortfolioInsights) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    DashboardCard("Tax-Loss Harvesting") {
        if (insights.harvestCandidates.isEmpty()) {
            EmptyNote("No holdings are below cost right now — nothing to harvest.")
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Unrealised losses", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(money(insights.harvestableLoss), style = MaterialTheme.typography.titleMedium.merge(NumericStyle), color = f.loss)
            }
            insights.harvestCandidates.take(6).forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(h.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(money(h.pnlOrNull), style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = f.loss)
                    Text(
                        Format.percent(h.pnlPercent),
                        style = MaterialTheme.typography.labelMedium.merge(NumericStyle),
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.width(64.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
        Text(
            boldMarkup(
                "Booking losses offsets gains: **short-term losses** reduce short- or long-term gains, **long-term losses** only " +
                    "long-term gains, and unused losses carry forward 8 years. Check holding periods with your tax advisor.",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
    }
}
