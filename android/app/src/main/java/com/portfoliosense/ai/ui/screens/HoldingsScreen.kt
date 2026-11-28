package com.portfoliosense.ai.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.data.Holding
import com.portfoliosense.ai.domain.Format
import com.portfoliosense.ai.domain.HoldingsFilter
import com.portfoliosense.ai.domain.HoldingsQuery
import com.portfoliosense.ai.domain.HoldingsSort
import com.portfoliosense.ai.domain.PortfolioInsights
import com.portfoliosense.ai.domain.PortfolioSummary
import com.portfoliosense.ai.domain.pnlOrNull
import com.portfoliosense.ai.domain.pnlPercent
import com.portfoliosense.ai.ui.components.AdaptiveTileGrid
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.EmptyNote
import com.portfoliosense.ai.ui.components.Pill
import com.portfoliosense.ai.ui.components.ScreenHeader
import com.portfoliosense.ai.ui.components.StatTile
import com.portfoliosense.ai.ui.components.TypeBadge
import com.portfoliosense.ai.ui.components.money
import com.portfoliosense.ai.ui.components.quantity
import com.portfoliosense.ai.ui.theme.NumericStyle
import com.portfoliosense.ai.ui.theme.PortfolioTheme

@Composable
fun HoldingsScreen(
    holdings: List<Holding>,
    isIllustrative: Boolean,
    query: HoldingsQuery,
    onFilterChange: (HoldingsFilter) -> Unit,
    onSortChange: (HoldingsSort) -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectFiles: () -> Unit,
    insights: PortfolioInsights = PortfolioInsights.of(holdings),
    onExportCsv: () -> Unit = {},
    onShare: () -> Unit = {},
) {
    val summary = remember(holdings) { PortfolioSummary.of(holdings) }
    val visible = remember(holdings, query) { query.apply(holdings) }
    val fullLine: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 340.dp),
        state = rememberLazyGridState(),
        contentPadding = DashboardGrid.contentPadding,
        horizontalArrangement = Arrangement.spacedBy(DashboardGrid.spacing),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = fullLine) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ScreenHeader(
                    "Current Holdings",
                    if (isIllustrative) "Sample holdings · upload a statement to see yours" else "All holdings parsed from your statements",
                    Modifier.weight(1f),
                )
                IconButton(onClick = onShare) { Icon(Icons.Outlined.Share, contentDescription = "Share portfolio summary") }
                IconButton(onClick = onExportCsv, enabled = holdings.isNotEmpty()) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = "Export holdings as CSV")
                }
                FilledTonalButton(onClick = onSelectFiles) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Upload", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        item(key = "summary", span = fullLine) { SummaryTiles(summary) }
        item(key = "controls", span = fullLine) {
            Controls(query, onFilterChange, onSortChange, onSearchChange, shown = visible.size, total = holdings.size)
        }
        if (visible.isEmpty()) {
            item(key = "empty", span = fullLine) { EmptyNote("No holdings match your filters.") }
        } else {
            itemsIndexed(visible, key = { i, h -> "${h.isin ?: h.name}#$i" }) { i, h ->
                HoldingCard(i + 1, h, weight = if (insights.hasValues) insights.weightOf(h) else null)
            }
        }
    }
}

@Composable
private fun SummaryTiles(s: PortfolioSummary) {
    val f = PortfolioTheme.finance
    val tiles = listOf(
        Triple("Total Invested", money(s.invested), null),
        Triple("Current Value", money(s.current), null),
        Triple("Overall P&L", "${money(s.pnl)} (${Format.percent(s.pnlPercent)})", f.pnl(s.pnl)),
        Triple("Holdings", s.count.toString(), null),
        Triple("Stocks", s.stocks.toString(), null),
        Triple("Mutual Funds", s.mutualFunds.toString(), null),
    )
    AdaptiveTileGrid(count = tiles.size, minTileWidth = 150.dp) { i, mod ->
        val (label, value, color) = tiles[i]
        if (color != null) StatTile(label, value, mod, valueColor = color) else StatTile(label, value, mod)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Controls(
    query: HoldingsQuery,
    onFilterChange: (HoldingsFilter) -> Unit,
    onSortChange: (HoldingsSort) -> Unit,
    onSearchChange: (String) -> Unit,
    shown: Int,
    total: Int,
) {
    val cs = MaterialTheme.colorScheme
    var sortMenu by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = query.search,
            onValueChange = onSearchChange,
            singleLine = true,
            placeholder = { Text("Search by name, ISIN or category") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.search.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) { Icon(Icons.Outlined.Clear, contentDescription = "Clear search") }
                }
            },
            shape = MaterialTheme.shapes.extraLarge,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = cs.surfaceContainer,
                unfocusedContainerColor = cs.surfaceContainer,
                unfocusedBorderColor = PortfolioTheme.finance.cardBorderStrong,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            HoldingsFilter.entries.forEachIndexed { i, filter ->
                SegmentedButton(
                    selected = query.filter == filter,
                    onClick = { onFilterChange(filter) },
                    shape = SegmentedButtonDefaults.itemShape(index = i, count = HoldingsFilter.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = cs.primaryContainer,
                        activeContentColor = cs.onPrimaryContainer,
                        inactiveContainerColor = cs.surfaceContainer,
                    ),
                ) { Text(filter.label, maxLines = 1) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Showing $shown of $total",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Box {
                OutlinedButton(onClick = { sortMenu = true }) {
                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Sort: ${query.sort.label}", modifier = Modifier.padding(start = 6.dp), maxLines = 1)
                }
                DropdownMenu(
                    expanded = sortMenu,
                    onDismissRequest = { sortMenu = false },
                    containerColor = cs.surfaceContainerHigh,
                ) {
                    HoldingsSort.entries.forEach { sort ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    sort.label,
                                    color = if (sort == query.sort) cs.primary else cs.onSurface,
                                )
                            },
                            onClick = {
                                onSortChange(sort)
                                sortMenu = false
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingCard(index: Int, h: Holding, weight: Double?) {
    val cs = MaterialTheme.colorScheme
    val f = PortfolioTheme.finance
    DashboardCard(title = null) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$index", style = MaterialTheme.typography.labelMedium, color = f.textDim, modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(h.name.ifBlank { "–" }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TypeBadge(h.instrumentType)
                    h.category?.takeIf { it.isNotBlank() }?.let { Pill(it, cs.surfaceContainerHigh, cs.onSurfaceVariant) }
                    weight?.let { Pill("${Format.percent(it * 100).removePrefix("+")} of portfolio", cs.primaryContainer, cs.onPrimaryContainer) }
                }
            }
        }
        AdaptiveTileGrid(count = 4, minTileWidth = 120.dp, spacing = 8.dp) { i, mod ->
            when (i) {
                0 -> Metric("Quantity", quantity(h.quantity), mod)
                1 -> Metric("Invested", money(h.investedValue), mod)
                2 -> Metric("Current", money(h.currentValue), mod)
                else -> Metric(
                    "P&L",
                    money(h.pnlOrNull) + (h.pnlPercent?.let { " (${Format.percent(it)})" } ?: ""),
                    mod,
                    f.pnl(h.pnlOrNull),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("ISIN: ${h.isin ?: "–"}", style = MaterialTheme.typography.bodySmall.merge(NumericStyle), color = cs.onSurfaceVariant)
            Text(
                "Source: ${h.source ?: "–"}",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(NumericStyle), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
