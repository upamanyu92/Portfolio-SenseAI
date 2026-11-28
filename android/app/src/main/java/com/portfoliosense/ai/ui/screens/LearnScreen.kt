package com.portfoliosense.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.domain.LearnBlock
import com.portfoliosense.ai.domain.LearnContent
import com.portfoliosense.ai.domain.LearnTopic
import com.portfoliosense.ai.ui.AppUiState
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.ScreenHeader
import com.portfoliosense.ai.ui.components.boldMarkup
import com.portfoliosense.ai.ui.theme.PortfolioTheme
import kotlinx.coroutines.launch

@Composable
fun LearnScreen(state: AppUiState) {
    val gridState = rememberLazyStaggeredGridState()
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    var highlighted by rememberSaveable { mutableStateOf<String?>(null) }

    // Personalised only after a real analysis, as on the web.
    val holdings = if (state.hasAnalysis) state.dashboard.holdings else emptyList()
    val personalised = remember(holdings, state.lastResult) {
        if (holdings.isEmpty()) {
            emptyList()
        } else {
            LearnContent.relevantTopics(holdings, state.lastResult?.riskFlags.orEmpty(), state.dashboard.sentimentScore)
        }
    }
    val leadingItems = 1 + if (personalised.isNotEmpty()) 1 else 0

    LazyVerticalStaggeredGrid(
        columns = DashboardGrid.columns,
        state = gridState,
        contentPadding = DashboardGrid.contentPadding,
        horizontalArrangement = Arrangement.spacedBy(DashboardGrid.spacing),
        verticalItemSpacing = DashboardGrid.spacing,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            ScreenHeader("Learn Investing", "Concepts, strategies & glossary for every investor")
        }
        if (personalised.isNotEmpty()) {
            item(key = "personalised", span = StaggeredGridItemSpan.FullLine) {
                PersonalisedBanner(holdings.size, personalised) { key ->
                    if (key !in expanded) expanded = expanded + key
                    highlighted = key
                    val index = LearnContent.topics.indexOfFirst { it.key == key }
                    if (index >= 0) scope.launch { gridState.animateScrollToItem(leadingItems + index) }
                }
            }
        }
        LearnContent.topics.forEach { topic ->
            item(key = topic.key) {
                LearnCard(
                    topic = topic,
                    expanded = topic.key in expanded,
                    highlighted = topic.key == highlighted,
                    onToggle = {
                        expanded = if (topic.key in expanded) expanded - topic.key else expanded + topic.key
                    },
                )
            }
        }
    }
}

@Composable
private fun PersonalisedBanner(holdingCount: Int, topics: List<String>, onTopic: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    DashboardCard("📌 Personalized for Your Portfolio", highlighted = true) {
        Text(
            "Based on your $holdingCount holding${if (holdingCount != 1) "s" else ""}, here are the most relevant topics to grow your returns and manage risk:",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            topics.mapNotNull { LearnContent.topic(it) }.forEach { t ->
                AssistChip(
                    onClick = { onTopic(t.key) },
                    label = { Text("${t.icon} ${t.label}") },
                    colors = AssistChipDefaults.assistChipColors(containerColor = cs.primaryContainer, labelColor = cs.onPrimaryContainer),
                    border = null,
                )
            }
        }
    }
}

@Composable
private fun LearnCard(topic: LearnTopic, expanded: Boolean, highlighted: Boolean, onToggle: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    DashboardCard(title = null, highlighted = highlighted) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(44.dp).clip(MaterialTheme.shapes.medium).background(cs.primaryContainer.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) { Text(topic.icon, style = MaterialTheme.typography.titleLarge) }
            Text(topic.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        Text(topic.summary, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HorizontalDivider(color = cs.outlineVariant)
                topic.body.forEach { LearnBlockView(it) }
            }
        }
        TextButton(onClick = onToggle, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 0.dp)) {
            Text(if (expanded) "Show less" else "Learn more")
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                modifier = Modifier.padding(start = 4.dp).size(18.dp),
            )
        }
    }
}

@Composable
private fun LearnBlockView(block: LearnBlock) {
    val cs = MaterialTheme.colorScheme
    when (block) {
        is LearnBlock.Paragraph -> Text(boldMarkup(block.text), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        is LearnBlock.Bullets -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            block.items.forEach {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = cs.primary, style = MaterialTheme.typography.bodyMedium)
                    Text(boldMarkup(it), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                }
            }
        }
        is LearnBlock.Example -> Text(
            block.text,
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onPrimaryContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .background(cs.primaryContainer.copy(alpha = 0.35f))
                .padding(12.dp),
        )
        is LearnBlock.Table -> Column(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(cs.surfaceContainerHigh),
        ) {
            TableRow(block.header, header = true)
            block.rows.forEach {
                HorizontalDivider(color = PortfolioTheme.finance.cardBorder)
                TableRow(it, header = false)
            }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, header: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
        cells.forEachIndexed { i, cell ->
            Text(
                cell,
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                fontWeight = if (header || i == 0) FontWeight.SemiBold else null,
                color = if (header) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
