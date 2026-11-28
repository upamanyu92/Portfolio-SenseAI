package com.portfoliosense.ai.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.domain.SentimentBand
import com.portfoliosense.ai.domain.MarketData
import com.portfoliosense.ai.domain.Pulse
import com.portfoliosense.ai.domain.Slice
import com.portfoliosense.ai.ui.theme.Cyan400
import com.portfoliosense.ai.ui.theme.NumericStyle
import com.portfoliosense.ai.ui.theme.PortfolioTheme
import com.portfoliosense.ai.ui.theme.Violet400
import com.portfoliosense.ai.ui.theme.Violet700
import kotlin.math.abs
import kotlin.math.max

/** Animates from 0 → 1 the first time a chart enters composition. */
@Composable
private fun rememberEntryProgress(key: Any?, durationMs: Int = 700): Float {
    // Previews and screenshot tests capture a single frame: show the final state.
    if (LocalInspectionMode.current) return 1f
    var started by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { started = true }
    val p by animateFloatAsState(if (started) 1f else 0f, tween(durationMs), label = "chartEntry")
    return p
}

@Composable
fun sentimentColor(band: SentimentBand): Color {
    val f = PortfolioTheme.finance
    return when (band) {
        SentimentBand.BULLISH -> f.gain
        SentimentBand.NEUTRAL -> f.hold
        SentimentBand.BEARISH -> f.loss
        SentimentBand.BASELINE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** 270° dial for the AI sentiment score, matching the web dashboard's gauge. */
@Composable
fun SentimentGauge(score: Int, band: SentimentBand, modifier: Modifier = Modifier, diameter: Dp = 184.dp) {
    val target = score.coerceIn(0, 100) / 100f
    val entry = rememberEntryProgress(score)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val statusColor = sentimentColor(band)
    // The offline baseline isn't an assessment, so it's drawn muted rather than in the accent gradient.
    val arcBrush = if (band == SentimentBand.BASELINE) {
        androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
    } else {
        Brush.linearGradient(listOf(Violet700, Violet400, Cyan400))
    }
    val description = if (band == SentimentBand.BASELINE) {
        "AI sentiment not assessed, offline baseline $score"
    } else {
        "AI sentiment $score out of 100, ${band.label.lowercase()}"
    }

    Box(
        modifier = modifier
            .size(diameter)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 16.dp.toPx()
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 135f, 270f, false, Offset(inset, inset), arc, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(
                brush = arcBrush,
                startAngle = 135f,
                sweepAngle = 270f * target * entry,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arc,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "$score",
                style = MaterialTheme.typography.displaySmall.merge(NumericStyle),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text("$score / 100", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Pill(band.label, container = statusColor.copy(alpha = 0.16f), content = statusColor)
        }
    }
}

/** Donut chart with an optional caption in the hole. */
@Composable
fun DonutChart(
    slices: List<Slice>,
    modifier: Modifier = Modifier,
    diameter: Dp = 148.dp,
    centerTitle: String? = null,
    centerSubtitle: String? = null,
) {
    val finance = PortfolioTheme.finance
    val entry = rememberEntryProgress(slices)
    val total = slices.sumOf { it.percent }.coerceAtLeast(1)
    val description = slices.joinToString { "${it.label} ${it.percent}%" }

    Box(modifier.size(diameter).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.16f
            val inset = stroke / 2
            val arc = Size(size.width - stroke, size.height - stroke)
            val gap = if (slices.size > 1) 3f else 0f
            var start = -90f
            slices.forEachIndexed { i, s ->
                val sweep = 360f * s.percent / total
                drawArc(
                    color = finance.chartColor(i),
                    startAngle = start + gap / 2,
                    sweepAngle = ((sweep - gap) * entry).coerceAtLeast(0f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arc,
                    style = Stroke(stroke, cap = StrokeCap.Butt),
                )
                start += sweep
            }
        }
        if (centerTitle != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerTitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                if (centerSubtitle != null) {
                    Text(centerSubtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun LegendDot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun ChartLegend(slices: List<Slice>, modifier: Modifier = Modifier) {
    val finance = PortfolioTheme.finance
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        slices.forEachIndexed { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LegendDot(finance.chartColor(i))
                Text(
                    s.label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    "${s.percent}%",
                    style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Donut + legend side by side; the standard allocation widget. */
@Composable
fun DonutWithLegend(slices: List<Slice>, modifier: Modifier = Modifier, centerTitle: String? = null, centerSubtitle: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        DonutChart(slices, centerTitle = centerTitle, centerSubtitle = centerSubtitle)
        ChartLegend(slices, Modifier.weight(1f))
    }
}

/** Bullish / Neutral / Bearish vertical bars. */
@Composable
fun PulseBars(pulse: Pulse, modifier: Modifier = Modifier, height: Dp = 120.dp) {
    val f = PortfolioTheme.finance
    val entry = rememberEntryProgress(pulse)
    val bars = listOf(
        Triple("Bullish", pulse.bullish, Violet400),
        Triple("Neutral", pulse.neutral, MaterialTheme.colorScheme.outline),
        Triple("Bearish", pulse.bearish, f.loss),
    )
    Row(
        modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Bullish ${pulse.bullish}%, neutral ${pulse.neutral}%, bearish ${pulse.bearish}%" },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        bars.forEach { (label, value, color) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "$value%",
                    style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Box(Modifier.height(height).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.62f)
                            .fillMaxHeight((value.coerceIn(0, 100) / 100f) * entry)
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(color),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Diverging horizontal bars around a zero axis (sector YTD %). */
@Composable
fun DivergingBars(sectors: List<MarketData.Sector>, modifier: Modifier = Modifier) {
    val f = PortfolioTheme.finance
    val entry = rememberEntryProgress(sectors)
    val maxAbs = sectors.maxOfOrNull { abs(it.ytdPercent) }?.takeIf { it > 0 } ?: 1.0
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        sectors.forEach { s ->
            val frac = (abs(s.ytdPercent) / maxAbs).toFloat() * entry
            val positive = s.ytdPercent >= 0
            val color = if (positive) f.gain else f.loss
            val valueText = (if (positive) "+" else "") + s.ytdPercent + "%"
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = "${s.label} $valueText" },
            ) {
                Text(s.label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                Row(Modifier.weight(1f).height(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
                        if (!positive) Bar(frac, color, alignEnd = true)
                    }
                    Box(Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outline))
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (positive) Bar(frac, color, alignEnd = false)
                    }
                }
                Text(
                    valueText,
                    style = MaterialTheme.typography.labelMedium.merge(NumericStyle),
                    color = color,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(56.dp),
                )
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color, alignEnd: Boolean) {
    val shape = if (alignEnd) RoundedCornerShape(topStart = 4.dp, bottomStart = 4.dp) else RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)
    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(shape).background(color))
}

/** Grouped vertical bars with a zero baseline (FII vs DII net flows). */
@Composable
fun FlowBarsChart(flows: List<MarketData.Flow>, modifier: Modifier = Modifier, height: Dp = 180.dp) {
    val f = PortfolioTheme.finance
    val entry = rememberEntryProgress(flows)
    val fiiColor = f.loss.copy(alpha = 0.85f)
    val diiColor = Violet400
    val grid = MaterialTheme.colorScheme.outlineVariant
    val axis = MaterialTheme.colorScheme.outline

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendDot(fiiColor); Text("FII", style = MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendDot(diiColor); Text("DII", style = MaterialTheme.typography.labelMedium)
            }
        }
        val description = flows.joinToString { "${it.month}: FII ₹${it.fii} Cr, DII ₹${it.dii} Cr" }
        Canvas(Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
            val maxPos = max(1, flows.maxOf { max(it.fii, it.dii) }.coerceAtLeast(0)).toFloat()
            val maxNeg = flows.minOf { minOf(it.fii, it.dii) }.coerceAtMost(0).let { abs(it) }.toFloat()
            val range = maxPos + maxNeg
            val zeroY = size.height * (maxPos / range)
            val groupW = size.width / flows.size
            val barW = groupW * 0.28f
            val radius = CornerRadius(4.dp.toPx())

            listOf(0.25f, 0.5f, 0.75f).forEach { r ->
                drawLine(grid, Offset(0f, size.height * r), Offset(size.width, size.height * r), strokeWidth = 1f)
            }
            flows.forEachIndexed { i, flow ->
                val cx = groupW * i + groupW / 2
                listOf(flow.fii to fiiColor, flow.dii to diiColor).forEachIndexed { j, (v, c) ->
                    val h = (abs(v) / range) * size.height * entry
                    val left = if (j == 0) cx - barW - 2f else cx + 2f
                    val top = if (v >= 0) zeroY - h else zeroY
                    drawRoundRect(c, Offset(left, top), Size(barW, h), radius)
                }
            }
            drawLine(axis, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = 1.5f)
        }
        Row(Modifier.fillMaxWidth()) {
            flows.forEach {
                Text(
                    it.month,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Thin labelled progress bar (e.g. AI confidence). */
@Composable
fun MeterBar(fraction: Float, modifier: Modifier = Modifier, brush: Brush = PortfolioTheme.finance.accentGradient) {
    val entry = rememberEntryProgress(fraction)
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f) * entry).fillMaxHeight().clip(CircleShape).background(brush))
    }
}

/** Minimal trend line (e.g. portfolio value across analyses). */
@Composable
fun Sparkline(values: List<Double>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    if (values.size < 2) return
    val description = "Trend over ${values.size} analyses"
    Canvas(modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = description }) {
        val min = values.min()
        val max = values.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val stepX = size.width / (values.size - 1)
        val pad = 4.dp.toPx()
        fun y(v: Double) = (pad + (size.height - 2 * pad) * (1 - (v - min) / span)).toFloat()
        val line = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, y(values.first()))
            values.forEachIndexed { i, v -> if (i > 0) lineTo(stepX * i, y(v)) }
        }
        val fill = androidx.compose.ui.graphics.Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, radius = 3.5.dp.toPx(), center = Offset(size.width, y(values.last())))
    }
}

/** Year-by-year bars: invested (base) vs projected value (full height). */
@Composable
fun GrowthChart(points: List<com.portfoliosense.ai.domain.SipCalculator.YearPoint>, modifier: Modifier = Modifier, height: Dp = 140.dp) {
    if (points.isEmpty()) return
    val gainColor = Violet400
    val investedColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.85f)
    val last = points.last()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(height).semantics {
                contentDescription = "Projected growth over ${points.size} years"
            },
        ) {
            val maxV = points.maxOf { it.value }.takeIf { it > 0 } ?: 1.0
            val slot = size.width / points.size
            val barW = (slot * 0.66f).coerceAtLeast(1f)
            val r = CornerRadius(minOf(3.dp.toPx(), barW / 2))
            points.forEachIndexed { i, p ->
                val left = slot * i + (slot - barW) / 2
                val total = (p.value / maxV * size.height).toFloat()
                val inv = (p.invested.coerceAtMost(p.value) / maxV * size.height).toFloat()
                drawRoundRect(gainColor, Offset(left, size.height - total), Size(barW, total), r)
                drawRoundRect(investedColor, Offset(left, size.height - inv), Size(barW, inv), r)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Text("Year 1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("Year ${last.year}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendDot(investedColor); Text("Invested", style = MaterialTheme.typography.labelMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LegendDot(gainColor); Text("Returns", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
