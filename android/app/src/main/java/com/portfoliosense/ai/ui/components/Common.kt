package com.portfoliosense.ai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.domain.ActivityItem
import com.portfoliosense.ai.domain.Format
import com.portfoliosense.ai.ui.theme.PortfolioTheme
import kotlinx.coroutines.delay

/** Upload history row (Recent Activity / Statement History). */
@Composable
fun ActivityRow(item: ActivityItem, modifier: Modifier = Modifier, subtitle: String? = null) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.small)
                .background(cs.primaryContainer.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(item.badge, style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(item.filename, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
            }
        }
        StatusBadge(item.phase)
    }
}

/** Lays tiles out in as many equal columns as fit [minTileWidth]. */
@Composable
fun AdaptiveTileGrid(
    count: Int,
    modifier: Modifier = Modifier,
    minTileWidth: Dp = 150.dp,
    spacing: Dp = 10.dp,
    tile: @Composable (index: Int, modifier: Modifier) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val columns = ((maxWidth + spacing) / (minTileWidth + spacing)).toInt().coerceIn(1, count.coerceAtLeast(1))
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
            (0 until count).chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    row.forEach { i -> tile(i, Modifier.weight(1f)) }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** "just now" / "N mins ago", refreshed while on screen. */
@Composable
fun rememberRelativeTime(sinceMillis: Long?): String? {
    val text by produceState<String?>(initialValue = sinceMillis?.let { Format.relativeMinutes(System.currentTimeMillis() - it) }, sinceMillis) {
        if (sinceMillis == null) {
            value = null
            return@produceState
        }
        while (true) {
            value = Format.relativeMinutes(System.currentTimeMillis() - sinceMillis)
            delay(30_000)
        }
    }
    return text
}

/** Floating "Uploading… / Analyzing…" toast. */
@Composable
fun ProgressBanner(message: String?, modifier: Modifier = Modifier) {
    // Keep the last message so the exit animation still shows text.
    var lastMessage by remember { mutableStateOf(message.orEmpty()) }
    if (message != null) lastMessage = message

    AnimatedVisibility(
        visible = message != null,
        modifier = modifier,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        Card(
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 480.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
            border = BorderStroke(1.dp, PortfolioTheme.finance.cardBorderStrong),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        ) {
            Row(
                Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp)
                Text(lastMessage, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
