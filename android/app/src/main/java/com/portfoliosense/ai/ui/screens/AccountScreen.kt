package com.portfoliosense.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.BuildConfig
import com.portfoliosense.ai.domain.Format
import com.portfoliosense.ai.domain.PortfolioSummary
import com.portfoliosense.ai.ui.AppUiState
import com.portfoliosense.ai.ui.components.ActivityRow
import com.portfoliosense.ai.ui.components.DashboardCard
import com.portfoliosense.ai.ui.components.EmptyNote
import com.portfoliosense.ai.ui.components.ScreenHeader
import com.portfoliosense.ai.ui.components.boldMarkup
import com.portfoliosense.ai.ui.theme.NumericStyle
import com.portfoliosense.ai.ui.theme.PortfolioTheme

@Composable
fun AccountScreen(
    state: AppUiState,
    onSaveBaseUrl: (String) -> Boolean,
    onResetBaseUrl: () -> Unit,
) {
    // Like the web Account page, only real (analyzed) holdings count here — not sample data.
    val holdings = if (state.hasAnalysis) state.dashboard.holdings else emptyList()
    val summary = remember(holdings) { PortfolioSummary.of(holdings) }

    LazyVerticalStaggeredGrid(
        columns = DashboardGrid.columns,
        state = rememberLazyStaggeredGridState(),
        contentPadding = DashboardGrid.contentPadding,
        horizontalArrangement = Arrangement.spacedBy(DashboardGrid.spacing),
        verticalItemSpacing = DashboardGrid.spacing,
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header", span = StaggeredGridItemSpan.FullLine) {
            ScreenHeader("My Account", "Profile, portfolio summary & statement history")
        }
        item(key = "profile") { ProfileCard(state, summary) }
        item(key = "summary") { PortfolioSummaryCard(state, summary) }
        item(key = "history") {
            DashboardCard("Statement History") {
                if (state.activity.isEmpty()) {
                    EmptyNote("No statements uploaded yet.")
                } else {
                    state.activity.forEach { ActivityRow(it, subtitle = "Status: ${it.phase.label}") }
                }
            }
        }
        item(key = "privacy") { PrivacyCard() }
        item(key = "server") { ServerCard(state.baseUrl, onSaveBaseUrl, onResetBaseUrl) }
    }
}

@Composable
private fun ProfileCard(state: AppUiState, summary: PortfolioSummary) {
    val cs = MaterialTheme.colorScheme
    DashboardCard(title = null, highlighted = true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(PortfolioTheme.finance.accentGradient),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Person, contentDescription = null, tint = cs.onPrimary, modifier = Modifier.size(30.dp))
            }
            Column {
                Text("Investor", style = MaterialTheme.typography.titleLarge)
                Text("Retail Investor", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = cs.outlineVariant)
        KeyValue("Statements Analyzed", state.activity.size.toString())
        KeyValue("Holdings Tracked", summary.count.toString())
        KeyValue("Last Upload", state.activity.firstOrNull()?.filename ?: "–")
    }
}

@Composable
private fun PortfolioSummaryCard(state: AppUiState, s: PortfolioSummary) {
    val f = PortfolioTheme.finance
    val has = s.count > 0
    DashboardCard("Portfolio Summary") {
        KeyValue("Total Invested", if (has) Format.inr(s.invested) else "–")
        KeyValue("Current Value", if (has) Format.inr(s.current) else "–")
        KeyValue("Overall P&L", if (has) Format.inr(s.pnl) else "–", if (has) f.pnl(s.pnl) else null)
        KeyValue("Stocks", if (s.stocks > 0) s.stocks.toString() else "–")
        KeyValue("Mutual Funds", if (s.mutualFunds > 0) s.mutualFunds.toString() else "–")
        KeyValue("AI Provider", Format.providerLabel(state.lastResult?.provider))
    }
}

@Composable
private fun KeyValue(key: String, value: String, valueColor: androidx.compose.ui.graphics.Color? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.merge(NumericStyle),
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
private fun PrivacyCard() {
    val items: List<Pair<ImageVector, String>> = listOf(
        Icons.Outlined.Shield to "PAN & phone numbers are **redacted** before any AI processing.",
        Icons.Outlined.Memory to "Files are processed **in-memory** and never stored on disk.",
        Icons.Outlined.VpnLock to "Encrypted in transit; jobs expire automatically from the queue.",
        Icons.Outlined.Block to "No personal data is shared with third-party advertisers.",
    )
    DashboardCard("Data & Privacy") {
        items.forEach { (icon, text) ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                Text(boldMarkup(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ServerCard(baseUrl: String, onSave: (String) -> Boolean, onReset: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var draft by rememberSaveable(baseUrl) { mutableStateOf(baseUrl) }
    var error by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    val save = {
        error = !onSave(draft)
        saved = !error
    }
    DashboardCard(
        "Server Connection",
        trailing = { Icon(Icons.Outlined.Dns, contentDescription = null, tint = cs.onSurfaceVariant) },
    ) {
        Text(
            "PortfolioSense API base URL used for uploads and job polling.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it; error = false; saved = false },
            label = { Text("API base URL") },
            singleLine = true,
            isError = error,
            supportingText = {
                when {
                    error -> Text("Enter a valid http(s) URL")
                    saved -> Text("Saved")
                    else -> Text("Emulator → local server: ${BuildConfig.DEFAULT_API_BASE_URL}")
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = save, enabled = draft.trim() != baseUrl) { Text("Save") }
            TextButton(onClick = { onReset(); error = false; saved = false }) { Text("Reset to default") }
        }
    }
}
