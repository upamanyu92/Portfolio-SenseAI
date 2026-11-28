package com.portfoliosense.ai.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.portfoliosense.ai.ui.theme.PortfolioTheme

/** Hero card for picking holding statements (the web dashboard's drop zone). */
@Composable
fun UploadCard(onSelectFiles: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val f = PortfolioTheme.finance
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cs.surfaceContainer),
        border = BorderStroke(1.dp, f.cardBorderStrong),
    ) {
        Box(Modifier.fillMaxWidth().background(f.heroGradient)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "UPLOAD YOUR\nHOLDING STATEMENT",
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    color = cs.onSurface,
                )
                Text("Privacy First. Automatically Sanitized.", style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer)

                Box(contentAlignment = Alignment.BottomEnd) {
                    Box(
                        Modifier
                            .size(88.dp)
                            .clip(CircleShape)
                            .background(cs.primary.copy(alpha = 0.16f))
                            .border(1.dp, cs.primary.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null, tint = cs.primary, modifier = Modifier.size(40.dp))
                    }
                    Pill(
                        "Secure",
                        container = cs.surfaceContainerHighest,
                        content = cs.secondary,
                        leading = { Icon(Icons.Outlined.Lock, null, tint = cs.secondary, modifier = Modifier.size(12.dp)) },
                    )
                }

                Button(
                    onClick = onSelectFiles,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                ) {
                    Icon(Icons.Outlined.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("SELECT FILES FROM DEVICE", modifier = Modifier.padding(start = 8.dp))
                }
                Text(
                    "Supported: .PDF, .XLSX, .DOCX (bulk upload supported)",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("PDF", "XLSX", "DOCX").forEach {
                        Pill(it, container = cs.surfaceContainerHigh, content = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
