package com.portfoliosense.ai.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.domain.MarketData
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.DivergingBars
import com.portfoliosense.ai.ui.components.FlowBarsChart
import com.portfoliosense.ai.ui.components.ScreenHeader
import com.portfoliosense.ai.ui.theme.NumericStyle
import com.portfoliosense.ai.ui.theme.PortfolioTheme

@Composable
fun MarketsScreen() {
    LazyVerticalStaggeredGrid(
        columns = DashboardGrid.columns,
        state = rememberLazyStaggeredGridState(),
        contentPadding = DashboardGrid.contentPadding,
        horizontalArrangement = Arrangement.spacedBy(DashboardGrid.spacing),
        verticalItemSpacing = DashboardGrid.spacing,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            ScreenHeader("Markets Overview", "Indices, sectors & institutional flows · illustrative data")
        }
        item(key = "indices", span = StaggeredGridItemSpan.FullLine) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(MarketData.indices, key = { it.name }) { IndexTile(it) }
            }
        }
        item(key = "sectors") {
            DashboardCard("Sector Performance (YTD %)") { DivergingBars(MarketData.sectors) }
        }
        item(key = "gainers") { MoversCard("Top Gainers", MarketData.gainers, up = true) }
        item(key = "losers") { MoversCard("Top Losers", MarketData.losers, up = false) }
        item(key = "fii") {
            DashboardCard("FII / DII Activity (₹ Cr)") { FlowBarsChart(MarketData.flows) }
        }
    }
}

@Composable
private fun IndexTile(index: MarketData.Index) {
    val f = PortfolioTheme.finance
    val color = if (index.up) f.gain else f.loss
    Card(
        modifier = Modifier.width(150.dp),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, f.cardBorder),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(index.name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(index.value, style = MaterialTheme.typography.titleMedium.merge(NumericStyle))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    if (index.up) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown,
                    contentDescription = if (index.up) "Up" else "Down",
                    tint = color,
                    modifier = Modifier.size(16.dp),
                )
                Text(index.change, style = MaterialTheme.typography.labelMedium.merge(NumericStyle), color = color)
            }
        }
    }
}

@Composable
private fun MoversCard(title: String, movers: List<MarketData.Mover>, up: Boolean) {
    val f = PortfolioTheme.finance
    val cs = MaterialTheme.colorScheme
    val color = if (up) f.gain else f.loss
    DashboardCard(title) {
        movers.forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(color = cs.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(m.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(
                    m.price,
                    style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(72.dp),
                )
                Text(
                    m.change,
                    style = MaterialTheme.typography.labelLarge.merge(NumericStyle),
                    color = color,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(72.dp),
                )
            }
        }
    }
}
