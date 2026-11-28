package com.portfoliosense.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.domain.JobPhase
import com.portfoliosense.ai.domain.Priority
import com.portfoliosense.ai.domain.TYPE_MUTUAL_FUND
import com.portfoliosense.ai.domain.TYPE_STOCK
import com.portfoliosense.ai.domain.TradeAction
import com.portfoliosense.ai.ui.theme.PortfolioTheme

/** Small rounded label. */
@Composable
fun Pill(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        leading?.invoke()
        Text(text, style = MaterialTheme.typography.labelSmall, color = content, maxLines = 1)
    }
}

@Composable
fun TypeBadge(instrumentType: String) {
    val cs = MaterialTheme.colorScheme
    when (instrumentType) {
        TYPE_STOCK -> Pill("Stock", cs.primaryContainer, cs.onPrimaryContainer)
        TYPE_MUTUAL_FUND -> Pill("MF", cs.secondaryContainer, cs.onSecondaryContainer)
        else -> Pill(instrumentType, cs.surfaceContainerHighest, cs.onSurfaceVariant)
    }
}

@Composable
fun ActionBadge(action: TradeAction) {
    val f = PortfolioTheme.finance
    when (action) {
        TradeAction.BUY -> Pill("BUY 🔥", f.gainContainer, f.gain)
        TradeAction.SELL -> Pill("SELL ❄️", f.lossContainer, f.loss)
        TradeAction.HOLD -> Pill("HOLD ⏸", f.holdContainer, f.hold)
    }
}

@Composable
fun actionColor(action: TradeAction): Color {
    val f = PortfolioTheme.finance
    return when (action) {
        TradeAction.BUY -> f.gain
        TradeAction.SELL -> f.loss
        TradeAction.HOLD -> f.hold
    }
}

@Composable
fun PriorityBadge(priority: Priority) {
    val f = PortfolioTheme.finance
    val cs = MaterialTheme.colorScheme
    when (priority) {
        Priority.HIGH -> Pill(priority.label, f.lossContainer, f.loss)
        Priority.MEDIUM -> Pill(priority.label, f.warnContainer, f.warn)
        Priority.LOW -> Pill(priority.label, cs.surfaceContainerHighest, cs.onSurfaceVariant)
    }
}

@Composable
fun StatusBadge(phase: JobPhase) {
    val f = PortfolioTheme.finance
    val cs = MaterialTheme.colorScheme
    val (container, content) = when (phase) {
        JobPhase.QUEUED -> cs.surfaceContainerHighest to cs.onSurfaceVariant
        JobPhase.IN_PROGRESS -> cs.primaryContainer to cs.onPrimaryContainer
        JobPhase.COMPLETE -> f.gainContainer to f.gain
        JobPhase.FAILED -> f.lossContainer to f.loss
    }
    if (phase.isActive) {
        Pill(phase.label, container, content, leading = {
            CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp, color = content)
        })
    } else {
        Pill(phase.label, container, content)
    }
}

/** Renders `**bold**` spans from static learn/privacy copy. */
@Composable
fun boldMarkup(text: String): AnnotatedString {
    val strong = SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
    return buildAnnotatedString {
        val parts = text.split("**")
        parts.forEachIndexed { i, part ->
            if (i % 2 == 1) withStyle(strong) { append(part) } else append(part)
        }
    }
}
